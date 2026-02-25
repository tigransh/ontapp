package am.sci.ipia.lemp.ontapp.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * DTO for RDF response
 */
public class RdfResponse {
    
    @JsonProperty("id")
    private String id;
    
    @JsonProperty("rdfContent")
    private String rdfContent;
    
    @JsonProperty("error")
    private String error;
    
    // Constructors
    public RdfResponse() {}
    
    public RdfResponse(String id, String rdfContent) {
        this.id = id;
        this.rdfContent = rdfContent;
    }
    
    public RdfResponse(String error) {
        this.error = error;
    }
    
    // Getters and Setters
    public String getId() {
        return id;
    }
    
    public void setId(String id) {
        this.id = id;
    }
    
    public String getRdfContent() {
        return rdfContent;
    }
    
    public void setRdfContent(String rdfContent) {
        this.rdfContent = rdfContent;
    }
    
    public String getError() {
        return error;
    }
    
    public void setError(String error) {
        this.error = error;
    }
    
    @Override
    public String toString() {
        return "RdfResponse{" +
                "id='" + id + '\'' +
                ", rdfContent='" + (rdfContent != null ? rdfContent.substring(0, Math.min(100, rdfContent.length())) + "..." : "null") + '\'' +
                ", error='" + error + '\'' +
                '}';
    }
}
