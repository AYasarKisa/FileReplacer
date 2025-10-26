package com.myapp.filereplacer;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList; // YENİ IMPORT
import java.util.Comparator; // YENİ IMPORT
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

public class MainController {

    // FXML Alanları
    @FXML private VBox rootPane;
    @FXML private TextField directoryField;
    @FXML private TextField findField;
    @FXML private TextField replaceField;
    @FXML private CheckBox searchContentCheck;
    @FXML private Slider similaritySlider;
    @FXML private Button startButton;
    @FXML private Button indexButton;
    @FXML private Button updateSelectedButton; // YENİ BUTON
    @FXML private TableView<SearchResult> resultsTable;
    @FXML private TableColumn<SearchResult, String> pathColumn;
    @FXML private TableColumn<SearchResult, String> statusColumn;
    @FXML private ProgressBar progressBar;
    @FXML private Label statusLabel;

    private ObservableList<SearchResult> resultsList = FXCollections.observableArrayList();
    private Path indexPath;

    @FXML
    public void initialize() {
        // İndeks veritabanının konumu
        this.indexPath = Paths.get(System.getProperty("user.dir"), ".index");

        // 1. TABLO: Çoklu seçime izin ver
        resultsTable.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);

        // 2. TABLO: Sütunları ayarla
        pathColumn.setCellValueFactory(cellData -> cellData.getValue().pathProperty());
        resultsTable.setItems(resultsList);

        // 3. TABLO: Durum Sütunu için İKON (✓ ✗ !) Fabrikası
        statusColumn.setCellValueFactory(cellData -> cellData.getValue().statusProperty());
        statusColumn.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    setStyle("");
                } else {
                    Label icon = new Label();
                    if (item.contains("✓")) {
                        icon.setText("✓");
                        icon.setTextFill(Color.GREEN);
                    } else if (item.contains("✗")) {
                        icon.setText("✗");
                        icon.setTextFill(Color.RED);
                    } else if (item.contains("!")) {
                        icon.setText("!");
                        icon.setTextFill(Color.ORANGE);
                    } else {
                        icon.setText("•");
                        icon.setTextFill(Color.BLUE);
                    }
                    icon.setStyle("-fx-font-weight: bold; -fx-font-size: 14px; -fx-padding: 0 5 0 0;");

                    // Metni ayarla ve kaydırma (wrap) özelliğini aç
                    Label textLabel = new Label(item);
                    textLabel.setWrapText(true);
                    textLabel.prefWidthProperty().bind(column.widthProperty().subtract(icon.widthProperty()).subtract(15)); // Genişliği ayarla

                    HBox box = new HBox(icon, textLabel);
                    box.setSpacing(2);
                    setGraphic(box);
                }
            }
        });

        // 4. BUTON: "Seçilenleri Güncelle" butonunu sadece seçim varsa aktif et
        resultsTable.getSelectionModel().getSelectedItems().addListener((ListChangeListener<SearchResult>) c -> {
            updateSelectedButton.setDisable(c.getList().isEmpty());
        });
    }

    @FXML
    private void handleBrowse() {
        DirectoryChooser directoryChooser = new DirectoryChooser();
        Window ownerWindow = rootPane.getScene().getWindow();
        File selectedDirectory = directoryChooser.showDialog(ownerWindow);
        if (selectedDirectory != null) {
            directoryField.setText(selectedDirectory.getAbsolutePath());
        }
    }

    @FXML
    private void handleIndex() {
        String rootDir = directoryField.getText();
        if (rootDir.isEmpty()) {
            showAlert("Eksik Bilgi", "Lütfen indekslenecek kök dizini seçin.");
            return;
        }

        setControlsDisabled(true);
        resultsList.clear();
        statusLabel.textProperty().unbind();
        progressBar.progressProperty().unbind();

        IndexingService indexingService = new IndexingService(rootDir, this.indexPath);
        progressBar.progressProperty().bind(indexingService.progressProperty());
        statusLabel.textProperty().bind(indexingService.messageProperty());

        indexingService.setOnSucceeded(e -> {
            setControlsDisabled(false);
            statusLabel.textProperty().unbind();
            statusLabel.setText("İndeksleme Tamamlandı. " + indexingService.getValue() + " öğe indekslendi.");
        });
        indexingService.setOnFailed(e -> handleTaskError(indexingService, "İndeksleme Hatası"));

        new Thread(indexingService).start();
    }

    @FXML
    private void handleStart() {
        String findText = findField.getText();
        if (findText.isEmpty()) {
            showAlert("Eksik Bilgi", "Lütfen 'Aranacak Metin' girin.");
            return;
        }
        if (!Files.exists(indexPath)) {
            showAlert("İndeks Eksik", "Lütfen önce 'İndeks Oluştur / Güncelle' butonuna basın.");
            return;
        }

        setControlsDisabled(true);
        resultsList.clear();
        statusLabel.textProperty().unbind();
        progressBar.progressProperty().unbind();

        int threshold = (int) similaritySlider.getValue();
        boolean searchContent = searchContentCheck.isSelected();

        SearchAndReplaceService searchService = new SearchAndReplaceService(
                this.indexPath, findText, threshold, searchContent
        );

        progressBar.progressProperty().bind(searchService.progressProperty());
        statusLabel.textProperty().bind(searchService.messageProperty());

        searchService.valueProperty().addListener((obs, oldResult, newResult) -> {
            if (newResult != null) {
                resultsList.add(newResult);
            }
        });

        searchService.setOnSucceeded(e -> setControlsDisabled(false));
        searchService.setOnFailed(e -> handleTaskError(searchService, "Arama Hatası"));

        new Thread(searchService).start();
    }

    /**
     * GÜNCELLENDİ: "Seçilenleri Güncelle" butonu için
     */
    @FXML
    private void handleUpdateSelected() {
        String findText = findField.getText();
        String replaceText = replaceField.getText();

        if (replaceText.isEmpty()) {
            showAlert("Eksik Bilgi", "'Yeni Metin' alanı boş bırakılamaz.");
            return;
        }

        // Seçili satırların DEĞİŞTİRİLEBİLİR bir kopyasını al
        List<SearchResult> itemsToUpdate = new ArrayList<>(
                resultsTable.getSelectionModel().getSelectedItems()
        );

        if (itemsToUpdate.isEmpty()) return;

        // *** YENİ: KRİTİK HATA DÜZELTMESİ ***
        // Listeyi, en derin yoldan (child) en sığ yola (parent) doğru sırala.
        // Bu, "Dizin/Rapor.txt" dosyasının "Dizin" klasöründen önce işlenmesini garantiler.
        itemsToUpdate.sort(Comparator.comparing((SearchResult item) -> Paths.get(item.getPath()).getNameCount()).reversed());
        // *************************************

        setControlsDisabled(true);

        // Arka planda çalışacak YENİ GÜNCELLEME GÖREVİ
        Task<Void> updateTask = new Task<>() {
            @Override
            protected Void call() throws Exception {
                long total = itemsToUpdate.size();
                AtomicLong processed = new AtomicLong(0);

                for (SearchResult item : itemsToUpdate) {
                    if (isCancelled()) break;

                    Path path = Paths.get(item.getPath());
                    updateMessage("Güncelleniyor: " + path.getFileName());

                    FileUpdater.UpdateResult result;
                    if (Files.exists(path)) {
                        result = FileUpdater.performUpdate(path, findText, replaceText);
                    } else {
                        result = new FileUpdater.UpdateResult("✗ Hata: Dosya bulunamadı (belki adı çoktan değişti?)", false, path);
                    }

                    // Görev bittikten sonra GUI thread'inde tabloyu güncelle
                    Platform.runLater(() -> {
                        item.setStatus(result.status);
                        // Eğer adı değiştiyse, tablodaki yolu da güncelle
                        if (!path.equals(result.newPath)) {
                            item.pathProperty().set(result.newPath.toString());
                        }
                        // Tabloyu, ikonlu hücrenin yeniden çizilmesi için yenile
                        resultsTable.refresh();
                    });

                    updateProgress(processed.incrementAndGet(), total);
                }
                updateMessage("Güncelleme tamamlandı.");
                return null;
            }
        };

        progressBar.progressProperty().bind(updateTask.progressProperty());
        statusLabel.textProperty().bind(updateTask.messageProperty());

        updateTask.setOnSucceeded(e -> setControlsDisabled(false));
        updateTask.setOnFailed(e -> handleTaskError(updateTask, "Güncelleme Hatası"));

        new Thread(updateTask).start();
    }

    // --- Yardımcı Metodlar ---

    private void setControlsDisabled(boolean disabled) {
        // Arayüzü kilitlemek için tek tek kontrolleri devre dışı bırak
        indexButton.setDisable(disabled);
        startButton.setDisable(disabled);
        updateSelectedButton.setDisable(disabled || resultsTable.getSelectionModel().isEmpty());
        directoryField.setDisable(disabled);
        findField.setDisable(disabled);
        replaceField.setDisable(disabled);
        searchContentCheck.setDisable(disabled);
        similaritySlider.setDisable(disabled);
        resultsTable.setDisable(disabled);
    }

    private void handleTaskError(Task<?> task, String title) {
        setControlsDisabled(false);
        statusLabel.textProperty().unbind();
        progressBar.progressProperty().unbind();
        progressBar.setProgress(0);

        Throwable e = task.getException();
        if (e != null) {
            e.printStackTrace();
            showAlert(title, "Bir hata oluştu: " + e.getMessage());
        } else {
            showAlert(title, "Bilinmeyen bir hata oluştu.");
        }
    }

    private void showAlert(String title, String content) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(content);
        alert.showAndWait();
    }
}