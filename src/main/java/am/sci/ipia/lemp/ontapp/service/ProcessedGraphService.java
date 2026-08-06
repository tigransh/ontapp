package am.sci.ipia.lemp.ontapp.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.util.Base64;

@Service
public class ProcessedGraphService {

    private static final Logger logger = LoggerFactory.getLogger(ProcessedGraphService.class);

    @Value("${allegrograph.host:localhost}")
    private String host;

    @Value("${allegrograph.port:10035}")
    private int port;

    @Value("${allegrograph.username:test}")
    private String username;

    @Value("${allegrograph.password:xyzzy}")
    private String password;

    private final RestTemplate restTemplate = new RestTemplate();
    private final GraphService graphService;

    public ProcessedGraphService(GraphService graphService) {
        this.graphService = graphService;
    }

    private String repoUrl(String repository) {
        return String.format("http://%s:%d/repositories/%s", host, port, repository);
    }

    private HttpHeaders authHeaders() {
        HttpHeaders headers = new HttpHeaders();
        String auth = username + ":" + password;
        String encoded = Base64.getEncoder().encodeToString(auth.getBytes(StandardCharsets.UTF_8));
        headers.set("Authorization", "Basic " + encoded);
        return headers;
    }

    public String graphUriForChunk(String chunkId) {
        return "http://lemp.local/graph/" + chunkId;
    }

    /**
     * Ensures the "processed" repository exists, creating it if necessary
     */
    private void ensureProcessedRepositoryExists() {
        try {
            String repositoryName = "processed";
            java.util.List<String> repositories = graphService.listRepositories();
            
            if (repositories == null || !repositories.contains(repositoryName)) {
                logger.info("Repository '{}' does not exist. Creating it...", repositoryName);
                boolean created = graphService.createRepository(repositoryName);
                if (created) {
                    logger.info("Successfully created repository '{}'", repositoryName);
                } else {
                    logger.warn("Failed to create repository '{}'. It may already exist or there was an error.", repositoryName);
                }
            } else {
                logger.debug("Repository '{}' already exists", repositoryName);
            }
        } catch (Exception e) {
            logger.error("Error checking/creating processed repository: {}", e.getMessage(), e);
            // Don't throw - try to proceed anyway, the upload will fail if repo doesn't exist
        }
    }

    /**
     * Clears all triples from the "processed" repository
     */
    private void clearProcessedRepository() {
        try {
            logger.info("Clearing all triples from 'processed' repository...");
            
            // Use SPARQL DELETE to remove all triples
            String deleteQuery = "DELETE { ?s ?p ?o } WHERE { ?s ?p ?o }";
            
            // AllegroGraph requires SPARQL UPDATE queries to be sent to /statements endpoint
            String url = repoUrl("processed") + "/statements";
            HttpHeaders headers = authHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            
            String requestBody = "update=" + java.net.URLEncoder.encode(deleteQuery, StandardCharsets.UTF_8);
            HttpEntity<String> request = new HttpEntity<>(requestBody, headers);
            
            ResponseEntity<String> response = restTemplate.exchange(
                url, HttpMethod.POST, request, String.class);
            
            if (response.getStatusCode().is2xxSuccessful()) {
                logger.info("Successfully cleared all triples from 'processed' repository");
            } else {
                logger.warn("Failed to clear 'processed' repository. Status: {}, Body: {}", 
                    response.getStatusCode(), response.getBody());
            }
        } catch (Exception e) {
            logger.error("Error clearing processed repository: {}", e.getMessage(), e);
            // Don't throw - try to proceed with upload anyway
        }
    }

    public void uploadRdfToProcessedGraph(String chunkId, String rdfTurtle) {
        try {
            // Ensure the processed repository exists before uploading
            ensureProcessedRepositoryExists();
            
            // Clear all existing triples from the repository before uploading new data
            clearProcessedRepository();
            
            String context = graphUriForChunk(chunkId);
            // Build URI with properly encoded context parameter
            // AllegroGraph expects the context as a query parameter
            // Use UriComponentsBuilder to properly encode the context URI

            String encodedContext = UriUtils.encode("<" + context + ">", StandardCharsets.UTF_8);
            URI uri = UriComponentsBuilder.fromHttpUrl(repoUrl("processed") + "/statements")
                    .queryParam("context", encodedContext)
                    .build(true) // indicate value already encoded (avoid encoding '%' again)
                    .toUri();

            // URI uri = UriComponentsBuilder.fromHttpUrl(repoUrl("processed") + "/statements")
            //         .queryParam("context", context)
            //         .encode()  // Properly encode query parameters
            //         .build()
            //         .toUri();
            
            logger.debug("Uploading RDF to processed graph. Context: {}, Final URI: {}", context, uri);

            HttpHeaders headers = authHeaders();
            headers.setContentType(MediaType.valueOf("text/turtle"));
            HttpEntity<String> request = new HttpEntity<>(rdfTurtle, headers);
            ResponseEntity<String> response = restTemplate.exchange(uri, HttpMethod.POST, request, String.class);
            if (!response.getStatusCode().is2xxSuccessful()) {
                logger.error("Failed upload to processed graph {}. Status: {}, Body: {}", context, response.getStatusCode(), response.getBody());
                throw new RuntimeException("Upload to processed repo failed: " + response.getStatusCode());
            }
            logger.info("Uploaded RDF to processed graph {}. Status: {}", context, response.getStatusCode());
        } catch (Exception e) {
            logger.error("Failed to upload RDF to processed repo: {}", e.getMessage(), e);
            throw new RuntimeException("Upload to processed repo failed: " + e.getMessage());
        }
    }

    public String getProcessedGraphAsNTriples(String chunkId) {
        try {
            String context = graphUriForChunk(chunkId);
            String construct = "CONSTRUCT { ?s ?p ?o } WHERE { GRAPH <" + context + "> { ?s ?p ?o } }";
            String url = repoUrl("processed");
            HttpHeaders headers = authHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            headers.set("Accept", "application/n-triples");
            String body = "query=" + java.net.URLEncoder.encode(construct, "UTF-8");
            HttpEntity<String> request = new HttpEntity<>(body, headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST, request, String.class);
            if (response.getStatusCode().is2xxSuccessful()) {
                String ntriples = response.getBody();
                if (ntriples != null && !ntriples.trim().isEmpty()) {
                    return ntriples;
                }
            }
            return null;
        } catch (Exception e) {
            logger.error("Failed to read processed graph: {}", e.getMessage());
            return null;
        }
    }

    public void copyProcessedGraphToMain(String chunkId, String targetRepo) {
        copyProcessedGraphToMain(chunkId, targetRepo, null);
    }

    public void copyProcessedGraphToMain(String chunkId, String targetRepo, StepCallback stepCallback) {
        notifyStep(stepCallback, "Ensuring target repository exists...");
        ensureRepositoryExists(targetRepo);

        notifyStep(stepCallback, "Fetching processed graph triples...");
        String ntriples = getProcessedGraphAsNTriples(chunkId);
        if (ntriples == null || ntriples.isEmpty()) {
            throw new RuntimeException("No data in processed graph for chunk " + chunkId);
        }
        int tripleEstimate = Math.max(1, ntriples.split("\\R").length);
        notifyStep(stepCallback, "Uploading approximately " + tripleEstimate + " triples to '" + targetRepo + "'...");
        try {
            String url = repoUrl(targetRepo) + "/statements";
            HttpHeaders headers = authHeaders();
            headers.setContentType(MediaType.valueOf("application/n-triples"));
            HttpEntity<String> request = new HttpEntity<>(ntriples, headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST, request, String.class);
            
            if (!response.getStatusCode().is2xxSuccessful()) {
                throw new RuntimeException("Failed to copy to repository " + targetRepo + ": HTTP " + response.getStatusCode());
            }

            notifyStep(stepCallback, "Upload completed with status " + response.getStatusCode());
            logger.info("Copied graph {} to repo {}. Status: {}", chunkId, targetRepo, response.getStatusCode());
        } catch (RuntimeException e) {
            throw e; // Re-throw RuntimeException as-is
        } catch (Exception e) {
            throw new RuntimeException("Failed to copy to repository " + targetRepo + ": " + e.getMessage(), e);
        }
    }

    @FunctionalInterface
    public interface StepCallback {
        void onStep(String step);
    }

    private void notifyStep(StepCallback stepCallback, String step) {
        if (stepCallback != null && step != null) {
            stepCallback.onStep(step);
        }
    }
    
    /**
     * Ensures a repository exists, creating it if necessary
     */
    private void ensureRepositoryExists(String repositoryName) {
        try {
            if (repositoryName == null || repositoryName.trim().isEmpty()) {
                throw new IllegalArgumentException("Repository name cannot be null or empty");
            }
            
            java.util.List<String> repositories = graphService.listRepositories();
            
            if (repositories == null || !repositories.contains(repositoryName)) {
                logger.info("Repository '{}' does not exist. Creating it...", repositoryName);
                boolean created = graphService.createRepository(repositoryName);
                if (created) {
                    logger.info("Successfully created repository '{}'", repositoryName);
                } else {
                    logger.warn("Failed to create repository '{}'. It may already exist or there was an error.", repositoryName);
                    // Don't throw - try to proceed anyway, the upload will fail if repo doesn't exist
                }
            } else {
                logger.debug("Repository '{}' already exists", repositoryName);
            }
        } catch (Exception e) {
            logger.error("Error checking/creating repository '{}': {}", repositoryName, e.getMessage(), e);
            // Don't throw - try to proceed anyway, the upload will fail if repo doesn't exist
        }
    }
}

