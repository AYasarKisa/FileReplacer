package com.myapp.filereplacer;

import javafx.concurrent.Task;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.document.*;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.apache.tika.Tika;
import org.apache.tika.metadata.Metadata;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

public class IndexingService extends Task<Long> {

    private final String rootDir;
    private final Path indexPath;
    private final Tika tika;

    public IndexingService(String rootDir, Path indexPath) {
        this.rootDir = rootDir;
        this.indexPath = indexPath;
        this.tika = new Tika();
    }

    @Override
    protected Long call() throws Exception {
        updateMessage("İndeks hazırlanıyor...");

        try (Directory indexDirectory = FSDirectory.open(indexPath);
             StandardAnalyzer analyzer = new StandardAnalyzer()) {

            IndexWriterConfig config = new IndexWriterConfig(analyzer);
            config.setOpenMode(IndexWriterConfig.OpenMode.CREATE);

            try (IndexWriter writer = new IndexWriter(indexDirectory, config)) {

                updateMessage("Dosyalar ve dizinler taranıyor...");
                List<Path> allPaths;
                try (var stream = Files.walk(Paths.get(rootDir))) {
                    allPaths = stream
                            .filter(p -> !p.startsWith(indexPath) && !p.getFileName().toString().startsWith("."))
                            .collect(Collectors.toList());
                }

                long totalPaths = allPaths.size();
                AtomicLong processedCount = new AtomicLong(0);
                updateMessage(totalPaths + " öğe bulundu. İndeksleniyor...");

                allPaths.parallelStream().forEach(path -> {
                    if (isCancelled()) return;
                    try {
                        Document doc = createDocument(path);
                        writer.addDocument(doc);
                    } catch (Exception e) {
                        // Hata
                    }
                    long count = processedCount.incrementAndGet();
                    updateProgress(count, totalPaths);
                });

                updateMessage("İndeks optimize ediliyor...");
                return (long) writer.getDocStats().numDocs;
            }
        }
    }

    private Document createDocument(Path path) throws Exception {
        Document doc = new Document();
        doc.add(new StoredField("path", path.toAbsolutePath().toString()));
        doc.add(new StringField("type", Files.isDirectory(path) ? "directory" : "file", Field.Store.YES));

        String filename = path.getFileName().toString();
        doc.add(new TextField("filename", filename, Field.Store.YES));

        if (Files.isRegularFile(path)) {
            String content;
            try (InputStream stream = Files.newInputStream(path)) {
                content = tika.parseToString(stream, new Metadata());
            } catch (Exception e) {
                content = "";
            }
            doc.add(new TextField("content", content, Field.Store.NO));
        }
        return doc;
    }
}