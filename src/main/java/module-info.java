module com.example.filereplacer {
    requires javafx.controls;
    requires javafx.fxml;
    requires org.apache.poi.ooxml;
    requires lucene.core;
    requires org.apache.tika.core;
    requires lucene.queryparser;

    opens com.myapp.filereplacer to javafx.fxml;
    exports com.myapp.filereplacer;
}