package am.sci.ipia.lemp.ontapp.service;

import am.sci.ipia.lemp.ontapp.model.ProcessingStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
public class ProcessingStatusService {
    
    private static final Logger logger = LoggerFactory.getLogger(ProcessingStatusService.class);
    private final ConcurrentMap<String, ProcessingStatus> processingStatuses = new ConcurrentHashMap<>();
    
    public void startProcessing(String chunkId) {
        startProcessing(chunkId, "Initializing Python environment...");
    }
    
    public void startProcessing(String chunkId, String initialStep) {
        logger.info("=== INITIALIZING PROCESSING STATUS FOR CHUNK: {} ===", chunkId);
        ProcessingStatus status = new ProcessingStatus(chunkId);
        status.setStatus("processing");
        status.setCurrentStep(initialStep);
        status.appendStep(initialStep);
        processingStatuses.put(chunkId, status);
        logger.info("Processing status created and stored for chunk: {}", chunkId);
        logger.info("Total active processing chunks: {}", processingStatuses.size());
    }
    
    public void updateStep(String chunkId, String step, String pythonOutput) {
        logger.info("=== UPDATE STEP CALLED FOR CHUNK: {} ===", chunkId);
        logger.info("Step: '{}'", step);
        logger.info("Python output length: {}", pythonOutput != null ? pythonOutput.length() : 0);
        
        ProcessingStatus status = processingStatuses.get(chunkId);
        if (status != null) {
            String previousStep = status.getCurrentStep();
            status.setCurrentStep(step);
            status.appendStep(step);
            if (pythonOutput != null) {
                status.setPythonOutput(pythonOutput);
            }
            // Update duration dynamically during processing
            if (status.getStartTime() != null) {
                long duration = java.time.Duration.between(status.getStartTime(), java.time.LocalDateTime.now()).toSeconds();
                status.setDuration(duration + "s");
            }
            logger.info("Status update for chunk {}: '{}' -> '{}'", chunkId, previousStep, step);
            logger.info("Current status object: {}", status);
        } else {
            logger.warn("No processing status found for chunk: {}", chunkId);
            logger.warn("Available chunks: {}", processingStatuses.keySet());
        }
    }
    
    public void completeProcessing(String chunkId, String finalOutput) {
        completeProcessing(chunkId, finalOutput, null, null, null);
    }

    public void completeProcessing(String chunkId, String finalOutput,
                                   Integer conceptCount, Integer relationCount, Integer tripleCount) {
        ProcessingStatus status = processingStatuses.get(chunkId);
        if (status != null) {
            status.setStatus("completed");
            status.setCurrentStep("Processing completed successfully");
            status.appendStep("Processing completed successfully");
            status.setPythonOutput(finalOutput);
            status.setEndTime(java.time.LocalDateTime.now());
            status.setConceptCount(conceptCount);
            status.setRelationCount(relationCount);
            status.setTripleCount(tripleCount);
            
            // Calculate duration
            if (status.getStartTime() != null) {
                long duration = java.time.Duration.between(status.getStartTime(), status.getEndTime()).toSeconds();
                status.setDuration(duration + "s");
                logger.info("=== COMPLETED PROCESSING FOR CHUNK: {} (Duration: {}s) ===", chunkId, duration);
            } else {
                logger.info("=== COMPLETED PROCESSING FOR CHUNK: {} ===", chunkId);
            }

            if (conceptCount != null || relationCount != null || tripleCount != null) {
                logger.info("Processing stats for chunk {}: concepts={}, relations={}, triples={}",
                        chunkId, conceptCount, relationCount, tripleCount);
            }
            
            logger.info("Final output length: {} characters", finalOutput != null ? finalOutput.length() : 0);
        } else {
            logger.warn("No processing status found for completion of chunk: {}", chunkId);
        }
    }
    
    public void failProcessing(String chunkId, String errorMessage) {
        ProcessingStatus status = processingStatuses.get(chunkId);
        if (status != null) {
            status.setStatus("error");
            status.setCurrentStep("Processing failed");
            status.appendStep("Processing failed" + (errorMessage != null ? ": " + errorMessage : ""));
            status.setErrorMessage(errorMessage);
            status.setEndTime(java.time.LocalDateTime.now());
            
            // Calculate duration
            if (status.getStartTime() != null) {
                long duration = java.time.Duration.between(status.getStartTime(), status.getEndTime()).toSeconds();
                status.setDuration(duration + "s");
                logger.error("=== FAILED PROCESSING FOR CHUNK: {} (Duration: {}s) ===", chunkId, duration);
            } else {
                logger.error("=== FAILED PROCESSING FOR CHUNK: {} ===", chunkId);
            }
            
            logger.error("Error message: {}", errorMessage);
        } else {
            logger.warn("No processing status found for failure of chunk: {}", chunkId);
        }
    }
    
    public ProcessingStatus getStatus(String chunkId) {
        return processingStatuses.get(chunkId);
    }
    
    public void removeStatus(String chunkId) {
        processingStatuses.remove(chunkId);
        logger.debug("Removed processing status for chunk: {}", chunkId);
    }
    
    public boolean isProcessing(String chunkId) {
        ProcessingStatus status = processingStatuses.get(chunkId);
        return status != null && "processing".equals(status.getStatus());
    }
}
