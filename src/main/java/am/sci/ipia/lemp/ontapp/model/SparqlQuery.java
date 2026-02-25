package am.sci.ipia.lemp.ontapp.model;

import java.time.LocalDateTime;

public class SparqlQuery {
    private String id;
    private String query;
    private String description;
    private LocalDateTime timestamp;
    private String result;
    private boolean executed;
    
    public SparqlQuery() {
        this.id = java.util.UUID.randomUUID().toString();
        this.timestamp = LocalDateTime.now();
        this.executed = false;
    }
    
    public SparqlQuery(String query, String description) {
        this();
        this.query = query;
        this.description = description;
    }
    
    // Getters and Setters
    public String getId() {
        return id;
    }
    
    public void setId(String id) {
        this.id = id;
    }
    
    public String getQuery() {
        return query;
    }
    
    public void setQuery(String query) {
        this.query = query;
    }
    
    public String getDescription() {
        return description;
    }
    
    public void setDescription(String description) {
        this.description = description;
    }
    
    public LocalDateTime getTimestamp() {
        return timestamp;
    }
    
    public void setTimestamp(LocalDateTime timestamp) {
        this.timestamp = timestamp;
    }
    
    public String getResult() {
        return result;
    }
    
    public void setResult(String result) {
        this.result = result;
    }
    
    public boolean isExecuted() {
        return executed;
    }
    
    public void setExecuted(boolean executed) {
        this.executed = executed;
    }
    
    public String getFormattedTimestamp() {
        return timestamp != null ? timestamp.toString().replace("T", " ") : "";
    }
}
