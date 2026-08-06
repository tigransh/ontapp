package am.sci.ipia.lemp.ontapp.model;

import java.time.LocalDateTime;

public class KnowledgeChunk {
    private String id;
    private String title;
    private String content;
    private String category;
    private String domain;
    private LocalDateTime timestamp;
    private boolean processed;
    private String sparqlRepresentation;
    private String rdfFilePath;
    private String repository;
    private Integer conceptCount;
    private Integer relationCount;
    private Integer tripleCount;
    
    public KnowledgeChunk() {
        this.id = java.util.UUID.randomUUID().toString();
        this.timestamp = LocalDateTime.now();
        this.processed = false;
    }
    
    public KnowledgeChunk(String title, String content, String category, String domain) {
        this();
        this.title = title;
        this.content = content;
        this.category = category;
        this.domain = domain;
    }
    
    // Getters and Setters
    public String getId() {
        return id;
    }
    
    public void setId(String id) {
        this.id = id;
    }
    
    public String getTitle() {
        return title;
    }
    
    public void setTitle(String title) {
        this.title = title;
    }
    
    public String getContent() {
        return content;
    }
    
    public void setContent(String content) {
        this.content = content;
    }
    
    public String getCategory() {
        return category;
    }
    
    public void setCategory(String category) {
        this.category = category;
    }
    
    public String getDomain() {
        return domain;
    }
    
    public void setDomain(String domain) {
        this.domain = domain;
    }
    
    public LocalDateTime getTimestamp() {
        return timestamp;
    }
    
    public void setTimestamp(LocalDateTime timestamp) {
        this.timestamp = timestamp;
    }
    
    public boolean isProcessed() {
        return processed;
    }
    
    public void setProcessed(boolean processed) {
        this.processed = processed;
    }
    
    public String getSparqlRepresentation() {
        return sparqlRepresentation;
    }
    
    public void setSparqlRepresentation(String sparqlRepresentation) {
        this.sparqlRepresentation = sparqlRepresentation;
    }
    
    public String getRdfFilePath() {
        return rdfFilePath;
    }
    
    public void setRdfFilePath(String rdfFilePath) {
        this.rdfFilePath = rdfFilePath;
    }

    public String getRepository() {
        return repository;
    }

    public void setRepository(String repository) {
        this.repository = repository;
    }

    public Integer getConceptCount() {
        return conceptCount;
    }

    public void setConceptCount(Integer conceptCount) {
        this.conceptCount = conceptCount;
    }

    public Integer getRelationCount() {
        return relationCount;
    }

    public void setRelationCount(Integer relationCount) {
        this.relationCount = relationCount;
    }

    public Integer getTripleCount() {
        return tripleCount;
    }

    public void setTripleCount(Integer tripleCount) {
        this.tripleCount = tripleCount;
    }
    
    public String getFormattedTimestamp() {
        return timestamp != null ? timestamp.toString().replace("T", " ") : "";
    }
}
