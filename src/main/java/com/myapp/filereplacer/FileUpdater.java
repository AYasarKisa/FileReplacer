package com.myapp.filereplacer;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dosya ve dizinleri GÜNCELLEYEN mantığı içeren yardımcı sınıf.
 */
public class FileUpdater {

    /**
     * Ana güncelleme metodu. Dosya veya dizin olduğunu kontrol eder ve ilgili metodu çağırır.
     */
    public static UpdateResult performUpdate(Path path, String findText, String replaceText) {
        // Güvenli Regex desenleri oluştur
        String caseInsensitivePattern = "(?i)" + Pattern.quote(findText);
        String safeReplacementText = Matcher.quoteReplacement(replaceText);

        StringBuilder statusBuilder = new StringBuilder();
        boolean success = true;

        try {
            if (Files.isDirectory(path)) {
                // Sadece dizin adını değiştirmeyi dene
                UpdateResult nameResult = performNameReplace(path, caseInsensitivePattern, safeReplacementText);
                statusBuilder.append(nameResult.status);
                success = nameResult.success;
            } else if (Files.isRegularFile(path)) {
                // 1. Dosya Adını Değiştirmeyi Dene
                UpdateResult nameResult = performNameReplace(path, caseInsensitivePattern, safeReplacementText);
                statusBuilder.append(nameResult.status);
                success = nameResult.success;

                // Adı değişse bile, yeni yolu kullanarak içeriğini de kontrol et
                Path newPath = nameResult.newPath;
                String extension = getExtension(newPath);

                // 2. İçeriği Değiştirmeyi Dene
                UpdateResult contentResult = switch (extension) {
                    case "txt" -> performTxtReplace(newPath, caseInsensitivePattern, safeReplacementText);
                    case "docx" -> performDocxReplace(newPath, caseInsensitivePattern, safeReplacementText); // GÜNCELLENDİ
                    case "xlsx" -> performXlsxReplace(newPath, caseInsensitivePattern, safeReplacementText);
                    default -> new UpdateResult("! İçerik (desteklenmiyor: " + extension + ")", true, newPath);
                };

                statusBuilder.append(" | ").append(contentResult.status);
                success = success && contentResult.success; // İkisi de başarılı olmalı
            }
        } catch (Exception e) {
            statusBuilder.append("✗ Kritik Hata: ").append(e.getMessage());
            success = false;
        }

        return new UpdateResult(statusBuilder.toString(), success, path);
    }

    /**
     * Dosya veya Dizin adını (case-insensitive) değiştirir.
     */
    private static UpdateResult performNameReplace(Path path, String pattern, String replacement) {
        String filename = path.getFileName().toString();
        String newName = filename.replaceAll(pattern, replacement);

        if (!newName.equals(filename)) {
            Path newPath = path.resolveSibling(newName);
            try {
                Files.move(path, newPath);
                return new UpdateResult("✓ Adı Değişti -> " + newName, true, newPath);
            } catch (IOException e) {
                return new UpdateResult("✗ Ad Değiştirme Hatası: " + e.getMessage(), false, path);
            }
        }
        return new UpdateResult("✓ Adı (değişiklik gerekmedi)", true, path);
    }

    /**
     * .txt içeriğini (case-insensitive) değiştirir.
     */
    private static UpdateResult performTxtReplace(Path path, String pattern, String replacement) {
        try {
            String content = Files.readString(path);
            String newContent = content.replaceAll(pattern, replacement);
            if (!content.equals(newContent)) {
                Files.writeString(path, newContent, StandardOpenOption.TRUNCATE_EXISTING);
                return new UpdateResult("✓ İçerik (TXT)", true, path);
            }
            return new UpdateResult("✓ İçerik (TXT - değişiklik gerekmedi)", true, path);
        } catch (Exception e) {
            return new UpdateResult("✗ İçerik (TXT) Hatası: " + e.getMessage(), false, path);
        }
    }

    /**
     * GÜNCELLENDİ: .docx içeriğini (case-insensitive) değiştirir.
     * Bu metod artık paragraf bazında çalışır. Metni güvenilir şekilde değiştirir
     * ancak paragrafın formatını (kalın, italik vb.) sıfırlayabilir.
     */
    private static UpdateResult performDocxReplace(Path path, String pattern, String replacement) {
        boolean changed = false;
        Pattern p = Pattern.compile(pattern); // Case-insensitive deseni derle

        try (FileInputStream fis = new FileInputStream(path.toFile());
             XWPFDocument document = new XWPFDocument(fis)) {

            for (XWPFParagraph para : document.getParagraphs()) {
                String text = para.getText(); // Paragrafın tüm metnini al
                if (text != null) {
                    Matcher m = p.matcher(text);
                    if (m.find()) { // Eğer desen metinde bulunuyorsa

                        // "Nuke and Pave" Yöntemi:
                        // Paragraftaki tüm formatlamayı (run) siler ve değiştirilmiş metni
                        // tek bir run olarak, formatlamadan ekler.

                        String newText = m.replaceAll(replacement);

                        // 1. Paragraftaki tüm mevcut run'ları (parçaları) sil
                        while (para.getRuns().size() > 0) {
                            para.removeRun(0);
                        }
                        // 2. Güncellenmiş metinle yeni bir run oluştur
                        para.createRun().setText(newText);
                        changed = true;
                    }
                }
            }

            if (changed) {
                try (FileOutputStream fos = new FileOutputStream(path.toFile())) {
                    document.write(fos);
                }
                // Kullanıcıyı format kaybı olabileceği konusunda uyar
                return new UpdateResult("✓ İçerik (DOCX - Format sıfırlanmış olabilir)", true, path);
            }
            return new UpdateResult("✓ İçerik (DOCX - değişiklik gerekmedi)", true, path);
        } catch (Exception e) {
            return new UpdateResult("✗ İçerik (DOCX) Hatası: " + e.getMessage(), false, path);
        }
    }

    /**
     * .xlsx içeriğini (case-insensitive) değiştirir.
     */
    private static UpdateResult performXlsxReplace(Path path, String pattern, String replacement) {
        boolean changed = false;
        try (FileInputStream fis = new FileInputStream(path.toFile());
             Workbook workbook = new XSSFWorkbook(fis)) {

            for (Sheet sheet : workbook) {
                for (Row row : sheet) {
                    for (Cell cell : row) {
                        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING) {
                            String text = cell.getStringCellValue();
                            String newText = text.replaceAll(pattern, replacement);
                            if (!newText.equals(text)) {
                                cell.setCellValue(newText);
                                changed = true;
                            }
                        }
                    }
                }
            }

            if (changed) {
                try (FileOutputStream fos = new FileOutputStream(path.toFile())) {
                    workbook.write(fos);
                }
                return new UpdateResult("✓ İçerik (XLSX)", true, path);
            }
            return new UpdateResult("✓ İçerik (XLSX - değişiklik gerekmedi)", true, path);
        } catch (Exception e) {
            return new UpdateResult("✗ İçerik (XLSX) Hatası: " + e.getMessage(), false, path);
        }
    }

    private static String getExtension(Path path) {
        String name = path.getFileName().toString();
        int lastDot = name.lastIndexOf('.');
        return (lastDot == -1) ? "" : name.substring(lastDot + 1).toLowerCase();
    }

    // Geri dönüş tipi için küçük bir yardımcı sınıf
    public static class UpdateResult {
        public final String status;
        public final boolean success;
        public final Path newPath;
        public UpdateResult(String status, boolean success, Path newPath) {
            this.status = status;
            this.success = success;
            this.newPath = newPath;
        }
    }
}