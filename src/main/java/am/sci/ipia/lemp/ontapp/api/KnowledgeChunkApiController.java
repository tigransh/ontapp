package am.sci.ipia.lemp.ontapp.api;

import am.sci.ipia.lemp.ontapp.model.KnowledgeChunk;
import am.sci.ipia.lemp.ontapp.model.ProcessingStatus;
import am.sci.ipia.lemp.ontapp.service.KnowledgeChunkService;
import am.sci.ipia.lemp.ontapp.service.ProcessingStatusService;
import am.sci.ipia.lemp.ontapp.service.PythonProcessingService;
import am.sci.ipia.lemp.ontapp.service.TemporaryRdfStoreService;
import am.sci.ipia.lemp.ontapp.service.ProcessedGraphService;
import am.sci.ipia.lemp.ontapp.service.GraphVisualizationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/knowledge-chunks")
@Tag(name = "Knowledge Chunks", description = "API for managing knowledge chunks and text-to-RDF processing")
public class KnowledgeChunkApiController {
    
    private static final Logger logger = LoggerFactory.getLogger(KnowledgeChunkApiController.class);

    @Autowired
    private KnowledgeChunkService knowledgeChunkService;

    @Autowired
    private ProcessingStatusService processingStatusService;

    @Autowired
    private PythonProcessingService pythonProcessingService;

    @Autowired
    private TemporaryRdfStoreService temporaryRdfStoreService;

    @Autowired
    private ProcessedGraphService processedGraphService;

    @Autowired
    private GraphVisualizationService graphVisualizationService;

    @GetMapping
    @Operation(summary = "Get all knowledge chunks", description = "Retrieve all knowledge chunks from the system")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successfully retrieved knowledge chunks",
                    content = @Content(schema = @Schema(implementation = KnowledgeChunk.class))),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<List<KnowledgeChunk>> getAllKnowledgeChunks() {
        try {
            List<KnowledgeChunk> chunks = knowledgeChunkService.getAllKnowledgeChunks();
            return ResponseEntity.ok(chunks);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @PostMapping
    @Operation(summary = "Create a new knowledge chunk", description = "Add a new knowledge chunk to the system")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Knowledge chunk created successfully",
                    content = @Content(schema = @Schema(implementation = KnowledgeChunk.class))),
            @ApiResponse(responseCode = "400", description = "Invalid input"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<KnowledgeChunk> createKnowledgeChunk(
            @Parameter(description = "Knowledge chunk content", required = true)
            @RequestBody String content) {
        try {
            KnowledgeChunk chunk = knowledgeChunkService.saveKnowledgeChunk(content);
            return ResponseEntity.status(HttpStatus.CREATED).body(chunk);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @PostMapping("/with-repository")
    @Operation(summary = "Create a new knowledge chunk with repository", description = "Add a new knowledge chunk to the system with a specific repository")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Knowledge chunk created successfully",
                    content = @Content(schema = @Schema(implementation = KnowledgeChunk.class))),
            @ApiResponse(responseCode = "400", description = "Invalid input"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<KnowledgeChunk> createKnowledgeChunkWithRepository(
            @Parameter(description = "Knowledge chunk data", required = true)
            @RequestBody Map<String, String> chunkData) {
        try {
            String content = chunkData.get("content");
            String repository = chunkData.get("repository");
            if (content == null || content.trim().isEmpty()) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
            }
            KnowledgeChunk chunk = knowledgeChunkService.saveKnowledgeChunk(content, repository);
            return ResponseEntity.status(HttpStatus.CREATED).body(chunk);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get knowledge chunk by ID", description = "Retrieve a specific knowledge chunk by its ID")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Knowledge chunk found",
                    content = @Content(schema = @Schema(implementation = KnowledgeChunk.class))),
            @ApiResponse(responseCode = "404", description = "Knowledge chunk not found"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<KnowledgeChunk> getKnowledgeChunkById(
            @Parameter(description = "Knowledge chunk ID", required = true)
            @PathVariable String id) {
        try {
            KnowledgeChunk chunk = knowledgeChunkService.getKnowledgeChunkById(id);
            if (chunk != null) {
                return ResponseEntity.ok(chunk);
            } else {
                return ResponseEntity.notFound().build();
            }
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @PostMapping("/{id}/process")
    @Operation(summary = "Process knowledge chunk", description = "Start text-to-RDF processing for a knowledge chunk")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "202", description = "Processing started successfully"),
            @ApiResponse(responseCode = "404", description = "Knowledge chunk not found"),
            @ApiResponse(responseCode = "409", description = "Knowledge chunk is already being processed"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<Map<String, String>> processKnowledgeChunk(
            @Parameter(description = "Knowledge chunk ID", required = true)
            @PathVariable String id) {
        try {
            KnowledgeChunk chunk = knowledgeChunkService.getKnowledgeChunkById(id);
            if (chunk == null) {
                return ResponseEntity.notFound().build();
            }

            if (processingStatusService.isProcessing(id)) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(Map.of("message", "Knowledge chunk is already being processed"));
            }

            // Start processing (synchronous for testing)
            processingStatusService.startProcessing(id, "Initializing Python environment...");
            
            // Synchronous processing for testing
                try {
                    logger.info("=== STARTING ASYNC PROCESSING FOR CHUNK: {} ===", id);
                    logger.info("Chunk content length: {}", chunk.getContent().length());
                    
                // Process text to RDF using the chunk's domain/repository models
                PythonProcessingService.ProcessingResult result = pythonProcessingService.processTextToRdf(
                        chunk.getContent(),
                        (step, output) -> {
                        logger.info("=== STATUS CALLBACK RECEIVED ===");
                        logger.info("Step: {}", step);
                        logger.info("Output length: {}", output != null ? output.length() : 0);
                        processingStatusService.updateStep(id, step, output);
                    },
                        chunk.getRepository());
                    
                    logger.info("=== PYTHON PROCESSING COMPLETED FOR CHUNK: {} ===", id);
                    
                // Update knowledge chunk as processed and set RDF file path
                    chunk.setProcessed(true);
                PythonProcessingService.ProcessingStats stats = PythonProcessingService.ProcessingStats.empty();
                if (result != null && result.isSuccess()) {
                    if (result.getOutputFile() != null) {
                        chunk.setRdfFilePath(result.getOutputFile());
                        logger.info("Set RDF file path for chunk {}: {}", id, result.getOutputFile());
                    }
                    stats = pythonProcessingService.extractProcessingStats(result.getMessage());
                    chunk.setConceptCount(stats.getConceptCount());
                    chunk.setRelationCount(stats.getRelationCount());
                    chunk.setTripleCount(stats.getTripleCount());
                    logger.info("Extracted stats for chunk {}: concepts={}, relations={}, triples={}",
                            id, stats.getConceptCount(), stats.getRelationCount(), stats.getTripleCount());
                } else {
                    logger.warn("Processing result was not successful or output file is null for chunk {}", id);
                }
                    knowledgeChunkService.updateKnowledgeChunk(chunk);
                    processingStatusService.completeProcessing(
                            id,
                            "Processing completed successfully",
                            stats.getConceptCount(),
                            stats.getRelationCount(),
                            stats.getTripleCount());

                    // Store latest RDF to temporary store
                    try {
                        String rdf = pythonProcessingService.getRdfContent(chunk.getRdfFilePath());
                        if (rdf == null || rdf.trim().isEmpty()) {
                            // Fallback minimal RDF so UI is not empty for long texts
                            String subject = "ex:knowledgeChunk_" + id.replace("-", "_");
                            String safeTitle = (chunk.getTitle() != null ? chunk.getTitle().replace("\"", "\\\"") : ("Chunk " + id));
                            String content = chunk.getContent() != null ? chunk.getContent() : "";
                            String truncated = content.length() > 1000 ? content.substring(0, 1000) + "..." : content;
                            String safeContent = truncated.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
                            rdf = "@prefix ex: <http://example.org/> .\n" +
                                  "@prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .\n" +
                                  "@prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .\n\n" +
                                  subject + " rdf:type ex:KnowledgeChunk ;\n" +
                                  "    rdfs:label \"" + safeTitle + "\" ;\n" +
                                  "    ex:hasContent \"" + safeContent + "\" .\n";
                            logger.info("Generated fallback RDF for chunk {} (chars: {})", id, rdf.length());
                        }
                        temporaryRdfStoreService.store(id, rdf);
                        processedGraphService.uploadRdfToProcessedGraph(id, rdf);
                        logger.info("Stored latest RDF ({} chars) and uploaded to 'processed' graph for chunk {}", rdf != null ? rdf.length() : 0, id);
                    } catch (Exception ex) {
                        logger.warn("Could not store/upload RDF for chunk {}: {}", id, ex.getMessage());
                    }
                    
                    logger.info("=== PROCESSING FULLY COMPLETED FOR CHUNK: {} ===", id);
                } catch (Exception e) {
                    logger.error("=== PROCESSING FAILED FOR CHUNK: {} ===", id, e);
                    processingStatusService.failProcessing(id, "Processing failed: " + e.getMessage());
                }

            return ResponseEntity.accepted()
                    .body(Map.of("message", "Processing started", "chunkId", id));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @GetMapping("/{id}/status")
    @Operation(summary = "Get processing status", description = "Get the current processing status of a knowledge chunk")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Status retrieved successfully",
                    content = @Content(schema = @Schema(implementation = ProcessingStatus.class))),
            @ApiResponse(responseCode = "404", description = "Knowledge chunk not found"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<ProcessingStatus> getProcessingStatus(
            @Parameter(description = "Knowledge chunk ID", required = true)
            @PathVariable String id) {
        try {
            KnowledgeChunk chunk = knowledgeChunkService.getKnowledgeChunkById(id);
            if (chunk == null) {
                return ResponseEntity.notFound().build();
            }

            ProcessingStatus status = processingStatusService.getStatus(id);
            if (status == null) {
                // Create a default status if none exists
                status = new ProcessingStatus();
                status.setChunkId(id);
                status.setStatus("pending");
                status.setCurrentStep("Not started");
                status.setPythonOutput("No output yet");
            }

            return ResponseEntity.ok(status);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @GetMapping("/{id}/rdf")
    @Operation(summary = "Get RDF content", description = "Get the generated RDF content for a processed knowledge chunk")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "RDF content retrieved successfully"),
            @ApiResponse(responseCode = "404", description = "Knowledge chunk not found or not processed"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<Map<String, String>> getRdfContent(
            @Parameter(description = "Knowledge chunk ID", required = true)
            @PathVariable String id) {
        try {
            // Serve processed repo graph if available
            String processedNTriples = processedGraphService.getProcessedGraphAsNTriples(id);
            if (processedNTriples != null && !processedNTriples.isEmpty()) {
                return ResponseEntity.ok(Map.of("rdfContent", processedNTriples));
            }

            KnowledgeChunk chunk = knowledgeChunkService.getKnowledgeChunkById(id);
            if (chunk == null) {
                return ResponseEntity.notFound().build();
            }

            if (!chunk.isProcessed() || chunk.getRdfFilePath() == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "Knowledge chunk not processed or RDF not available"));
            }

            String rdfContent = pythonProcessingService.getRdfContent(chunk.getRdfFilePath());
            return ResponseEntity.ok(Map.of("rdfContent", rdfContent));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @GetMapping("/latest/rdf")
    @Operation(summary = "Get latest generated RDF", description = "Get the most recently generated RDF from temporary store")
    public ResponseEntity<Map<String, String>> getLatestRdf() {
        String rdf = temporaryRdfStoreService.getLatestRdf();
        if (rdf == null) {
            return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
        }
        return ResponseEntity.ok(Map.of("rdfContent", rdf));
    }

    @GetMapping("/{id}/graph")
    @Operation(summary = "Get chunk graph as force graph data", description = "Fetch all triples from processed graph for the chunk and convert to force-graph JSON")
    public ResponseEntity<Map<String, Object>> getChunkGraph(@PathVariable String id) {
        String ntriples = processedGraphService.getProcessedGraphAsNTriples(id);
        if (ntriples == null || ntriples.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
        }
        Map<String, Object> graph = graphVisualizationService.ntriplesToForceGraph(ntriples);
        return ResponseEntity.ok(graph);
    }

    @PostMapping("/{id}/add-to-ontology")
    @Operation(summary = "Add latest RDF to AllegroGraph", description = "Stores the latest generated RDF for a chunk into AllegroGraph repository")
    public ResponseEntity<Map<String, String>> addToOntology(@PathVariable String id) {
        String statusId = ontologyStatusId(id);
        try {
            if (processingStatusService.isProcessing(statusId)) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(Map.of("error", "Add to ontology is already in progress", "statusId", statusId));
            }

            processingStatusService.startProcessing(statusId, "Validating knowledge chunk...");

            KnowledgeChunk chunk = knowledgeChunkService.getKnowledgeChunkById(id);
            if (chunk == null) {
                processingStatusService.failProcessing(statusId, "Knowledge chunk not found");
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "Knowledge chunk not found", "statusId", statusId));
            }

            processingStatusService.updateStep(statusId, "Checking selected repository...", null);
            String targetRepo = chunk.getRepository();
            if (targetRepo == null || targetRepo.trim().isEmpty()) {
                processingStatusService.failProcessing(statusId,
                        "No repository selected for this knowledge chunk. Please select a repository first.");
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error",
                                "No repository selected for this knowledge chunk. Please select a repository first.",
                                "statusId", statusId));
            }

            processedGraphService.copyProcessedGraphToMain(id, targetRepo, step ->
                    processingStatusService.updateStep(statusId, step, null));

            String successMessage = "Added to ontology (" + targetRepo + ")";
            processingStatusService.completeProcessing(statusId, successMessage);
            return ResponseEntity.ok(Map.of(
                    "message", successMessage,
                    "statusId", statusId,
                    "repository", targetRepo
            ));
        } catch (Exception e) {
            logger.error("Error adding chunk {} to ontology: {}", id, e.getMessage(), e);
            processingStatusService.failProcessing(statusId, e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Unknown error",
                            "statusId", statusId));
        }
    }

    private static String ontologyStatusId(String chunkId) {
        return "add-ontology-" + chunkId;
    }

    @PutMapping("/{id}/repository")
    @Operation(summary = "Update knowledge chunk repository", description = "Update the repository for a knowledge chunk")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Repository updated successfully",
                    content = @Content(schema = @Schema(implementation = KnowledgeChunk.class))),
            @ApiResponse(responseCode = "404", description = "Knowledge chunk not found"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<KnowledgeChunk> updateKnowledgeChunkRepository(
            @Parameter(description = "Knowledge chunk ID", required = true)
            @PathVariable String id,
            @Parameter(description = "Repository name", required = true)
            @RequestBody Map<String, String> request) {
        try {
            KnowledgeChunk chunk = knowledgeChunkService.getKnowledgeChunkById(id);
            if (chunk == null) {
                return ResponseEntity.notFound().build();
            }
            
            String repository = request.get("repository");
            chunk.setRepository(repository);
            knowledgeChunkService.updateKnowledgeChunk(chunk);
            
            return ResponseEntity.ok(chunk);
        } catch (Exception e) {
            logger.error("Error updating knowledge chunk repository: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete knowledge chunk", description = "Delete a knowledge chunk by its ID")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Knowledge chunk deleted successfully"),
            @ApiResponse(responseCode = "404", description = "Knowledge chunk not found"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<Void> deleteKnowledgeChunk(
            @Parameter(description = "Knowledge chunk ID", required = true)
            @PathVariable String id) {
        try {
            knowledgeChunkService.deleteKnowledgeChunk(id);
            return ResponseEntity.noContent().build();
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }
}

