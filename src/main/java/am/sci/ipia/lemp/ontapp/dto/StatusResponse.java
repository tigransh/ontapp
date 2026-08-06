package am.sci.ipia.lemp.ontapp.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.ArrayList;
import java.util.List;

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

    @JsonProperty("conceptCount")
    private Integer conceptCount;

    @JsonProperty("relationCount")
    private Integer relationCount;

    @JsonProperty("tripleCount")
    private Integer tripleCount;

    @JsonProperty("steps")
    private List<String> steps = new ArrayList<>();
    
    @JsonProperty("error")
    private String error;
    
    // Constructors
    public StatusResponse() {}
    
    public StatusResponse(String id, boolean processed, String title, String status, 
                        String currentStep, String pythonOutput, String duration) {
        this(id, processed, title, status, currentStep, pythonOutput, duration, null, null, null, null);
    }

    public StatusResponse(String id, boolean processed, String title, String status,
                          String currentStep, String pythonOutput, String duration,
                          Integer conceptCount, Integer relationCount, Integer tripleCount) {
        this(id, processed, title, status, currentStep, pythonOutput, duration,
                conceptCount, relationCount, tripleCount, null);
    }

    public StatusResponse(String id, boolean processed, String title, String status,
                          String currentStep, String pythonOutput, String duration,
                          Integer conceptCount, Integer relationCount, Integer tripleCount,
                          List<String> steps) {
        this.id = id;
        this.processed = processed;
        this.title = title;
        this.status = status;
        this.currentStep = currentStep;
        this.pythonOutput = pythonOutput;
        this.duration = duration;
        this.conceptCount = conceptCount;
        this.relationCount = relationCount;
        this.tripleCount = tripleCount;
        this.steps = steps != null ? new ArrayList<>(steps) : new ArrayList<>();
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

    public List<String> getSteps() {
        return steps;
    }

    public void setSteps(List<String> steps) {
        this.steps = steps != null ? new ArrayList<>(steps) : new ArrayList<>();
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
                ", conceptCount=" + conceptCount +
                ", relationCount=" + relationCount +
                ", tripleCount=" + tripleCount +
                ", steps=" + steps +
                ", error='" + error + '\'' +
                '}';
    }
}
