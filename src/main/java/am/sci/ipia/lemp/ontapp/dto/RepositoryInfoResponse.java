package am.sci.ipia.lemp.ontapp.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * DTO for repository info response
 */
public class RepositoryInfoResponse {
    
    @JsonProperty("repository")
    private String repository;
    
    @JsonProperty("size")
    private String size;
    
    @JsonProperty("host")
    private String host;
    
    @JsonProperty("port")
    private String port;
    
    @JsonProperty("error")
    private String error;
    
    // Constructors
    public RepositoryInfoResponse() {}
    
    public RepositoryInfoResponse(String repository, String size, String host, String port) {
        this.repository = repository;
        this.size = size;
        this.host = host;
        this.port = port;
    }
    
    public RepositoryInfoResponse(String error) {
        this.error = error;
    }
    
    // Getters and Setters
    public String getRepository() {
        return repository;
    }
    
    public void setRepository(String repository) {
        this.repository = repository;
    }
    
    public String getSize() {
        return size;
    }
    
    public void setSize(String size) {
        this.size = size;
    }
    
    public String getHost() {
        return host;
    }
    
    public void setHost(String host) {
        this.host = host;
    }
    
    public String getPort() {
        return port;
    }
    
    public void setPort(String port) {
        this.port = port;
    }
    
    public String getError() {
        return error;
    }
    
    public void setError(String error) {
        this.error = error;
    }
    
    @Override
    public String toString() {
        return "RepositoryInfoResponse{" +
                "repository='" + repository + '\'' +
                ", size='" + size + '\'' +
                ", host='" + host + '\'' +
                ", port='" + port + '\'' +
                ", error='" + error + '\'' +
                '}';
    }
}
