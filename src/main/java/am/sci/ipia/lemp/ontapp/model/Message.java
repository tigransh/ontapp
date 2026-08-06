package am.sci.ipia.lemp.ontapp.model;

import java.time.LocalDateTime;

public class Message {
    private Long id;
    private String content;
    private String author;
    private LocalDateTime timestamp;
    
    public Message() {}
    
    public Message(String content, String author) {
        this.content = content;
        this.author = author;
        this.timestamp = LocalDateTime.now();
    }
    
    // Getters and Setters
    public Long getId() {
        return id;
    }
    
    public void setId(Long id) {
        this.id = id;
    }
    
    public String getContent() {
        return content;
    }
    
    public void setContent(String content) {
        this.content = content;
    }
    
    public String getAuthor() {
        return author;
    }
    
    public void setAuthor(String author) {
        this.author = author;
    }
    
    public LocalDateTime getTimestamp() {
        return timestamp;
    }
    
    public void setTimestamp(LocalDateTime timestamp) {
        this.timestamp = timestamp;
    }
    
    public String getFormattedTimestamp() {
        return timestamp != null ? timestamp.toString().replace("T", " ") : "";
    }
}
