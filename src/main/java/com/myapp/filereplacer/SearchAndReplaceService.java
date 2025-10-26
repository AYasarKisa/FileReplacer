package com.myapp.filereplacer;

import javafx.concurrent.Task;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.queryparser.classic.MultiFieldQueryParser;
import org.apache.lucene.queryparser.classic.QueryParser;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.TopDocs;
import org.apache.lucene.store.FSDirectory;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * SADECE Lucene indeksinde arama yapan görev. Değiştirme yapmaz.
 * Task<SearchResult> -> Her sonuç bulduğunda 'updateValue' ile GUI'yi günceller.
 */
public class SearchAndReplaceService extends Task<SearchResult> {

    private final Path indexPath;
    private final String findText;
    private final int threshold;
    private final boolean searchContent;

    public SearchAndReplaceService(Path indexPath, String findText, int threshold, boolean searchContent) {
        this.indexPath = indexPath;
        this.findText = findText;
        this.threshold = threshold;
        this.searchContent = searchContent;
    }

    @Override
    protected SearchResult call() throws Exception {
        updateMessage("Arama yapılıyor...");

        try (IndexReader reader = DirectoryReader.open(FSDirectory.open(indexPath));
             StandardAnalyzer analyzer = new StandardAnalyzer()) {

            IndexSearcher searcher = new IndexSearcher(reader);

            int editDistance = (threshold >= 80) ? 1 : 2;
            String fuzzyQueryStr = QueryParser.escape(findText) + "~" + editDistance;

            String[] fieldsToSearch;
            if (searchContent) {
                fieldsToSearch = new String[]{"filename", "content"}; // Hem ad hem içerik
            } else {
                fieldsToSearch = new String[]{"filename"}; // Sadece ad (dizin veya dosya)
            }

            QueryParser parser = new MultiFieldQueryParser(fieldsToSearch, analyzer);
            Query query = parser.parse(fuzzyQueryStr);

            TopDocs results = searcher.search(query, 1000);
            ScoreDoc[] hits = results.scoreDocs;

            updateMessage(hits.length + " sonuç bulundu.");
            updateProgress(0, hits.length);

            for (int i = 0; i < hits.length; i++) {
                if (isCancelled()) break;

                Document doc = searcher.doc(hits[i].doc);
                Path path = Paths.get(doc.get("path"));
                String type = doc.get("type"); // "directory" veya "file"
                String status = "Bulundu (" + type + ", Skor: " + String.format("%.2f", hits[i].score) + ")";

                // GUI'ye (tabloya) sonucu anında gönder
                updateValue(new SearchResult(path.toString(), status));
                updateProgress(i + 1, hits.length);
            }
        } catch (Exception e) {
            updateMessage("Arama Hatası: " + e.getMessage());
            throw e;
        }
        return null;
    }
}