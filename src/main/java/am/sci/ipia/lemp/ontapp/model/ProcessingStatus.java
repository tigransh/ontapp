package am.sci.ipia.lemp.ontapp.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class ProcessingStatus {
    private String chunkId;
    private String status; // "pending", "processing", "completed", "error"
    private String currentStep;
    private String pythonOutput;
    private String errorMessage;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String duration;
    private String trainingDataFile;
    private String tokenizedDatasetFile;
    private Integer conceptCount;
    private Integer relationCount;
    private Integer tripleCount;
    private final List<String> steps = new ArrayList<>();
    private CompletableFuture<Void> future;
    
    public ProcessingStatus() {
        this.status = "pending";
        this.startTime = LocalDateTime.now();
    }
    
    public ProcessingStatus(String chunkId) {
        this.chunkId = chunkId;
        this.status = "pending";
        this.startTime = LocalDateTime.now();
    }

    public void appendStep(String step) {
        if (step == null || step.isBlank()) {
            return;
        }
        String trimmed = step.trim();
        if (steps.isEmpty() || !steps.get(steps.size() - 1).equals(trimmed)) {
            steps.add(trimmed);
        }
    }

    public List<String> getSteps() {
        return Collections.unmodifiableList(steps);
    }
    
    // Getters and Setters
    public String getChunkId() {
        return chunkId;
    }
    
    public void setChunkId(String chunkId) {
        this.chunkId = chunkId;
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
    
    public String getErrorMessage() {
        return errorMessage;
    }
    
    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
    
    public LocalDateTime getStartTime() {
        return startTime;
    }
    
    public void setStartTime(LocalDateTime startTime) {
        this.startTime = startTime;
    }
    
    public LocalDateTime getEndTime() {
        return endTime;
    }
    
    public void setEndTime(LocalDateTime endTime) {
        this.endTime = endTime;
    }
    
    public String getDuration() {
        return duration;
    }
    
    public void setDuration(String duration) {
        this.duration = duration;
    }
    
    public CompletableFuture<Void> getFuture() {
        return future;
    }
    
    public void setFuture(CompletableFuture<Void> future) {
        this.future = future;
    }
    
    public String getFormattedDuration() {
        if (startTime == null) return "0s";
        LocalDateTime end = endTime != null ? endTime : LocalDateTime.now();
        long seconds = java.time.Duration.between(startTime, end).getSeconds();
        return seconds + "s";
    }
    
    public String getShortPythonOutput() {
        if (pythonOutput == null || pythonOutput.trim().isEmpty()) {
            return "No output yet";
        }
        
        // Extract key information from Python output
        String[] lines = pythonOutput.split("\n");
        StringBuilder shortOutput = new StringBuilder();
        
        for (String line : lines) {
            line = line.trim();
            if (line.contains("Processing text to RDF") || 
                line.contains("Loading models") ||
                line.contains("Creating spaCy pipeline") ||
                line.contains("Processing text") ||
                line.contains("Generating RDF") ||
                line.contains("Saving to file") ||
                line.contains("Completed successfully") ||
                line.contains("Error:")) {
                shortOutput.append(line).append("; ");
            }
        }
        
        String result = shortOutput.toString();
        return result.length() > 200 ? result.substring(0, 200) + "..." : result;
    }
    
    public boolean isProcessed() {
        return "completed".equals(status);
    }
    
    public String getTitle() {
        return "Knowledge Chunk " + chunkId;
    }
    
    public String getTrainingDataFile() {
        return trainingDataFile;
    }
    
    public void setTrainingDataFile(String trainingDataFile) {
        this.trainingDataFile = trainingDataFile;
    }
    
    public String getTokenizedDatasetFile() {
        return tokenizedDatasetFile;
    }
    
    public void setTokenizedDatasetFile(String tokenizedDatasetFile) {
        this.tokenizedDatasetFile = tokenizedDatasetFile;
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
}
