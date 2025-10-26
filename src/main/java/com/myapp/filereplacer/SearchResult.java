package com.myapp.filereplacer;

import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

public class SearchResult {
    private final StringProperty path;
    private final StringProperty status;

    public SearchResult(String path, String status) {
        this.path = new SimpleStringProperty(path);
        this.status = new SimpleStringProperty(status);
    }

    public String getPath() {
        return path.get();
    }

    public StringProperty pathProperty() {
        return path;
    }

    public void setStatus(String status) {
        this.status.set(status);
    }

    public StringProperty statusProperty() {
        return status;
    }
}