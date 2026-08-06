package am.sci.ipia.lemp.ontapp.controller;

import am.sci.ipia.lemp.ontapp.dto.RdfResponse;
import am.sci.ipia.lemp.ontapp.dto.StatusResponse;
import am.sci.ipia.lemp.ontapp.model.KnowledgeChunk;
import am.sci.ipia.lemp.ontapp.model.ProcessingStatus;
import am.sci.ipia.lemp.ontapp.service.KnowledgeChunkService;
import am.sci.ipia.lemp.ontapp.service.PythonProcessingService;
import am.sci.ipia.lemp.ontapp.service.ProcessingStatusService;
import am.sci.ipia.lemp.ontapp.util.UrlUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@Controller
public class PythonController {
    
    private static final Logger logger = LoggerFactory.getLogger(PythonController.class);
    
    @Autowired
    private PythonProcessingService pythonProcessingService;
    
    @Autowired
    private KnowledgeChunkService knowledgeChunkService;
    
    @Autowired
    private ProcessingStatusService processingStatusService;
    
    private final RestTemplate restTemplate = new RestTemplate();
    
    /**
     * Process a single knowledge chunk through Python pipeline
     */
    @PostMapping("/process-knowledge-chunk")
    public String processKnowledgeChunk(@RequestParam String chunkId, Model model) {
        logger.info("Processing knowledge chunk: {}", chunkId);
        
        try {
            // Start processing via API
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> request = new HttpEntity<>(chunkId, headers);
            
            @SuppressWarnings("unchecked")
            ResponseEntity<Map<String, Object>> response = restTemplate.postForEntity(
                UrlUtils.buildResourceActionUrl("knowledge-chunks", chunkId, "process"), request, (Class<Map<String, Object>>) (Class<?>) Map.class);
            
            if (response.getStatusCode().is2xxSuccessful()) {
                Map<String, Object> result = response.getBody();
                model.addAttribute("info", "Processing started for knowledge chunk: " + chunkId);
            } else {
                model.addAttribute("error", "Failed to start processing via API");
            }
            
        } catch (Exception e) {
            logger.error("Error starting processing for knowledge chunk: {}", e.getMessage(), e);
            model.addAttribute("error", "Error starting processing: " + e.getMessage());
        }
        
        return "forward:/";
    }
    
    /**
     * Start async processing of knowledge chunk
     */
    private void startAsyncProcessing(String chunkId, String content) {
        logger.info("=== STARTING ASYNC PROCESSING FOR CHUNK: {} ===", chunkId);
        logger.info("Content length: {} characters", content.length());
        
        processingStatusService.startProcessing(chunkId);
        logger.info("Processing status initialized for chunk: {}", chunkId);
        
        CompletableFuture.runAsync(() -> {
            try {
                logger.info("Async processing started for chunk: {}", chunkId);
                
                KnowledgeChunk latestChunk = knowledgeChunkService.getKnowledgeChunkById(chunkId);
                String repository = latestChunk != null ? latestChunk.getRepository() : null;

                // Process through Python pipeline with domain-specific models
                PythonProcessingService.ProcessingResult result = pythonProcessingService.processTextToRdf(content, 
                    (step, output) -> {
                        // Update status in real-time based on Python output
                        logger.debug("Status callback for chunk {}: {}", chunkId, step);
                        processingStatusService.updateStep(chunkId, step, output);
                    },
                    repository);
                
                logger.info("Python processing completed for chunk: {}. Success: {}", chunkId, result.isSuccess());
                
                if (result.isSuccess()) {
                    logger.info("Updating knowledge chunk with RDF results for chunk: {}", chunkId);
                    PythonProcessingService.ProcessingStats stats =
                            pythonProcessingService.extractProcessingStats(result.getMessage());
                    
                    // Update the knowledge chunk with the generated RDF
                    KnowledgeChunk chunk = knowledgeChunkService.getKnowledgeChunkById(chunkId);
                    if (chunk != null) {
                        logger.info("Found knowledge chunk: {}. Updating with RDF content", chunkId);
                        chunk.setSparqlRepresentation(result.getRdfContent());
                        chunk.setProcessed(true);
                        chunk.setRdfFilePath(result.getOutputFile());
                        chunk.setConceptCount(stats.getConceptCount());
                        chunk.setRelationCount(stats.getRelationCount());
                        chunk.setTripleCount(stats.getTripleCount());
                        
                        knowledgeChunkService.saveKnowledgeChunk(chunk);
                        logger.info("Knowledge chunk updated and saved: {}", chunkId);
                        
                        // Store RDF file path for visualization
                        logger.info("RDF file path stored: {}", result.getOutputFile());
                    } else {
                        logger.warn("Knowledge chunk not found for ID: {}", chunkId);
                    }
                    
                    processingStatusService.completeProcessing(
                            chunkId,
                            result.getMessage(),
                            stats.getConceptCount(),
                            stats.getRelationCount(),
                            stats.getTripleCount());
                    logger.info("=== SUCCESSFULLY PROCESSED KNOWLEDGE CHUNK: {} ===", chunkId);
                } else {
                    logger.error("Python processing failed for chunk: {}. Error: {}", chunkId, result.getMessage());
                    processingStatusService.failProcessing(chunkId, result.getMessage());
                    logger.error("Failed to process knowledge chunk {}: {}", chunkId, result.getMessage());
                }
                
            } catch (Exception e) {
                logger.error("=== ASYNC PROCESSING FAILED FOR CHUNK: {} ===", chunkId);
                logger.error("Exception in async processing for chunk {}: {}", chunkId, e.getMessage(), e);
                processingStatusService.failProcessing(chunkId, e.getMessage());
            }
        });
    }
    
    /**
     * Process all unprocessed knowledge chunk
     */
    @PostMapping("/process-all-knowledge-chunks")
    public String processAllKnowledgeChunks(Model model) {
        logger.info("Processing all unprocessed knowledge chunks");
        
        try {
            List<KnowledgeChunk> unprocessedChunks = knowledgeChunkService.getUnprocessedChunks();
            int processedCount = 0;
            int errorCount = 0;
            
            for (KnowledgeChunk chunk : unprocessedChunks) {
                try {
                    PythonProcessingService.ProcessingResult result = pythonProcessingService.processTextToRdf(
                            chunk.getContent(), null, chunk.getRepository());
                    
                    if (result.isSuccess()) {
                        chunk.setSparqlRepresentation(result.getRdfContent());
                        chunk.setProcessed(true);
                        knowledgeChunkService.saveKnowledgeChunk(chunk);
                        processedCount++;
                        logger.info("Processed chunk: {}", chunk.getTitle());
                    } else {
                        errorCount++;
                        logger.warn("Failed to process chunk {}: {}", chunk.getTitle(), result.getMessage());
                    }
                } catch (Exception e) {
                    errorCount++;
                    logger.error("Error processing chunk {}: {}", chunk.getTitle(), e.getMessage());
                }
            }
            
            model.addAttribute("success", String.format("Processed %d chunks successfully, %d errors", processedCount, errorCount));
            
        } catch (Exception e) {
            logger.error("Error processing all knowledge chunks: {}", e.getMessage(), e);
            model.addAttribute("error", "Error processing knowledge chunks: " + e.getMessage());
        }
        
        return "forward:/";
    }
    
    /**
     * Get processing status for a knowledge chunk
     */
    @GetMapping("/knowledge-chunk-status/{id}")
    @ResponseBody
    public StatusResponse getKnowledgeChunkStatus(@PathVariable String id) {
        try {
            logger.info("Getting status for chunk ID: {}", id);
            
            // First try to get status from ProcessingStatusService directly
            ProcessingStatus status = processingStatusService.getStatus(id);
            if (status != null) {
                logger.info("Found status in ProcessingStatusService: {}", status);
                return new StatusResponse(
                    id, 
                    status.isProcessed(), 
                    status.getTitle(), 
                    status.getStatus(), 
                    status.getCurrentStep(), 
                    status.getShortPythonOutput(), 
                    status.getFormattedDuration(),
                    status.getConceptCount(),
                    status.getRelationCount(),
                    status.getTripleCount(),
                    status.getSteps()
                );
            }

            // Local-only statuses; don't fall through to chunk API.
            if (id != null && (id.startsWith("add-ontology-") || id.startsWith("create-repo-"))) {
                String title = id.startsWith("create-repo-") ? "Create repository" : "Add to ontology";
                return new StatusResponse(
                        id,
                        false,
                        title,
                        "pending",
                        "Waiting to start...",
                        null,
                        "0s",
                        null,
                        null,
                        null,
                        java.util.List.of("Waiting to start...")
                );
            }
            
            // If not found in ProcessingStatusService, try API
            logger.info("Status not found in ProcessingStatusService, trying API...");
            ResponseEntity<ProcessingStatus> response = restTemplate.getForEntity(
                UrlUtils.buildResourceActionUrl("knowledge-chunks", id, "status"), ProcessingStatus.class);
            
            if (response.getStatusCode().is2xxSuccessful()) {
                ProcessingStatus apiStatus = response.getBody();
                if (apiStatus != null) {
                    logger.info("Found status via API: {}", apiStatus);
                    return new StatusResponse(
                        id, 
                        apiStatus.isProcessed(), 
                        apiStatus.getTitle(), 
                        apiStatus.getStatus(), 
                        apiStatus.getCurrentStep(), 
                        apiStatus.getShortPythonOutput(), 
                        apiStatus.getFormattedDuration(),
                        apiStatus.getConceptCount(),
                        apiStatus.getRelationCount(),
                        apiStatus.getTripleCount(),
                        apiStatus.getSteps()
                    );
                } else {
                    logger.warn("API returned null status for chunk: {}", id);
                    return new StatusResponse("No status data received from API");
                }
            } else {
                logger.warn("API returned status code: {} for chunk: {}", response.getStatusCode(), id);
                return new StatusResponse("Failed to get status from API - status code: " + response.getStatusCode());
            }
                
        } catch (Exception e) {
            logger.error("Error getting knowledge chunk status for ID {}: {}", id, e.getMessage(), e);
            return new StatusResponse(e.getMessage());
        }
    }
    
    /**
     * Get detailed processing status for a knowledge chunk
     */
    @GetMapping("/processing-status/{id}")
    @ResponseBody
    public ProcessingStatus getProcessingStatus(@PathVariable String id) {
        return processingStatusService.getStatus(id);
    }
    
    /**
     * Get RDF content for a knowledge chunk
     */
    @GetMapping("/knowledge-chunk-rdf/{id}")
    @ResponseBody
    public RdfResponse getKnowledgeChunkRdf(@PathVariable String id) {
        try {
            // Get RDF content via API
            @SuppressWarnings("unchecked")
            ResponseEntity<Map<String, Object>> response = restTemplate.getForEntity(
                UrlUtils.buildResourceActionUrl("knowledge-chunks", id, "rdf"), (Class<Map<String, Object>>) (Class<?>) Map.class);
            
            if (response.getStatusCode().is2xxSuccessful()) {
                Map<String, Object> result = response.getBody();
                if (result != null && result.get("rdfContent") != null) {
                    return new RdfResponse(id, result.get("rdfContent").toString());
                } else {
                    return new RdfResponse("No RDF content found in API response");
                }
            } else {
                return new RdfResponse("Failed to get RDF content from API");
            }
                
        } catch (Exception e) {
            logger.error("Error getting knowledge chunk RDF: {}", e.getMessage());
            return new RdfResponse(e.getMessage());
        }
    }
    
    @GetMapping("/knowledge-chunk-rdf-file/{id}")
    @ResponseBody
    public ResponseEntity<String> getKnowledgeChunkRdfFile(@PathVariable String id) {
        try {
            // Get RDF file content via API
            ResponseEntity<String> response = restTemplate.getForEntity(
                UrlUtils.buildResourceActionUrl("knowledge-chunks", id, "rdf"), String.class);
            
            if (response.getStatusCode().is2xxSuccessful()) {
                return ResponseEntity.ok()
                    .header("Content-Type", "text/turtle")
                    .body(response.getBody());
            } else {
                return ResponseEntity.status(response.getStatusCode()).body("Error retrieving RDF file from API");
            }
                
        } catch (Exception e) {
            logger.error("Error getting RDF file for knowledge chunk {}: {}", id, e.getMessage());
            return ResponseEntity.status(500).body("Error retrieving RDF file: " + e.getMessage());
        }
    }
}
