package am.sci.ipia.lemp.ontapp.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * DTO for status response
 */
public class StatusResponse {
    
    @JsonProperty("id")
    private String id;
    
    @JsonProperty("processed")
    private boolean processed;
    
    @JsonProperty("title")
    private String title;
    
    @JsonProperty("status")
    private String status;
    
    @JsonProperty("currentStep")
    private String currentStep;
    
    @JsonProperty("pythonOutput")
    private String pythonOutput;
    
    @JsonProperty("duration")
    private String duration;
    
    @JsonProperty("error")
    private String error;
    
    // Constructors
    public StatusResponse() {}
    
    public StatusResponse(String id, boolean processed, String title, String status, 
                        String currentStep, String pythonOutput, String duration) {
        this.id = id;
        this.processed = processed;
        this.title = title;
        this.status = status;
        this.currentStep = currentStep;
        this.pythonOutput = pythonOutput;
        this.duration = duration;
    }
    
    public StatusResponse(String error) {
        this.error = error;
    }
    
    // Getters and Setters
    public String getId() {
        return id;
    }
    
    public void setId(String id) {
        this.id = id;
    }
    
    public boolean isProcessed() {
        return processed;
    }
    
    public void setProcessed(boolean processed) {
        this.processed = processed;
    }
    
    public String getTitle() {
        return title;
    }
    
    public void setTitle(String title) {
        this.title = title;
    }
    
    public String getStatus() {
        return status;
    }
    
    public void setStatus(String status) {
        this.status = status;
    }
    
    public String getCurrentStep() {
        return currentStep;
    }
    
    public void setCurrentStep(String currentStep) {
        this.currentStep = currentStep;
    }
    
    public String getPythonOutput() {
        return pythonOutput;
    }
    
    public void setPythonOutput(String pythonOutput) {
        this.pythonOutput = pythonOutput;
    }
    
    public String getDuration() {
        return duration;
    }
    
    public void setDuration(String duration) {
        this.duration = duration;
    }
    
    public String getError() {
        return error;
    }
    
    public void setError(String error) {
        this.error = error;
    }
    
    @Override
    public String toString() {
        return "StatusResponse{" +
                "id='" + id + '\'' +
                ", processed=" + processed +
                ", title='" + title + '\'' +
                ", status='" + status + '\'' +
                ", currentStep='" + currentStep + '\'' +
                ", pythonOutput='" + pythonOutput + '\'' +
                ", duration='" + duration + '\'' +
                ", error='" + error + '\'' +
                '}';
    }
}
