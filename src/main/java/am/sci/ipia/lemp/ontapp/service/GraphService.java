package am.sci.ipia.lemp.ontapp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

@Service
public class GraphService {

    private static final Logger logger = LoggerFactory.getLogger(GraphService.class);

    private final String host;
    private final int port;
    private final String username;
    private final String password;

    private String currentRepository;

    private final RestTemplate restTemplate = new RestTemplate();
    private final DomainModelService domainModelService;

    public GraphService(
            @Value("${allegrograph.host:localhost}") String host,
            @Value("${allegrograph.port:10035}") int port,
            @Value("${allegrograph.username:test}") String username,
            @Value("${allegrograph.password:xyzzy}") String password,
            @Value("${allegrograph.repository:lemp2}") String repository,
            DomainModelService domainModelService) {
        this.host = host;
        this.port = port;
        this.username = username;
        this.password = password;
        this.domainModelService = domainModelService;
        logger.info("Initializing currentRepository with default value: {}", repository);
        this.currentRepository = repository;
    }

    public String getCurrentRepository() {
        logger.debug("getCurrentRepository called, returning: {}", currentRepository);
        return currentRepository;
    }

    public void setCurrentRepository(String repository) {
        logger.info("Switching current repository from '{}' to '{}'", this.currentRepository, repository);
        this.currentRepository = repository;
    }

    public List<String> listRepositories() {
        logger.debug("Listing all repositories");
        try {
            String url = String.format("http://%s:%d/repositories", host, port);

            HttpHeaders headers = createAuthHeaders();
            HttpEntity<String> request = new HttpEntity<>(headers);

            ResponseEntity<String> response = restTemplate.exchange(
                url, HttpMethod.GET, request, String.class);

            // Parse the text response to extract repository names
            String responseBody = response.getBody();
            logger.info("Raw AllegroGraph /repositories response: {}", responseBody);
            List<String> repositories = new ArrayList<>();

            if (responseBody != null && !responseBody.trim().isEmpty()) {
                String[] lines = responseBody.split("\\r?\\n");
                for (String line : lines) {
                    line = line.trim();
                    if (line.startsWith("id: ")) {
                        String repoName = line.substring(4).trim();
                        if (!repoName.isEmpty()) {
                            repositories.add(repoName);
                        }
                    }
                }
            }

            logger.debug("Found {} repositories: {}", repositories.size(), repositories);
            return repositories;

        } catch (Exception e) {
            logger.error("Error listing repositories: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    @FunctionalInterface
    public interface StepCallback {
        void onStep(String step);
    }

    public boolean createRepository(String repositoryName) {
        return createRepository(repositoryName, null);
    }

    public boolean createRepository(String repositoryName, StepCallback stepCallback) {
        logger.debug("Creating repository: {}", repositoryName);
        try {
            notifyStep(stepCallback, "Creating AllegroGraph repository '" + repositoryName + "'...");
            String url = String.format("http://%s:%d/repositories/%s", host, port, repositoryName);

            HttpHeaders headers = createAuthHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

            // Create repository with default settings
            String requestBody = "type=native&override=false";

            HttpEntity<String> request = new HttpEntity<>(requestBody, headers);

            ResponseEntity<String> response = restTemplate.exchange(
                url, HttpMethod.PUT, request, String.class);

            logger.debug("Repository creation response: {}", response.getStatusCode());
            boolean created = response.getStatusCode().is2xxSuccessful();
            if (created) {
                notifyStep(stepCallback, "AllegroGraph repository created");
                notifyStep(stepCallback, "Initializing fresh NER/REL models (this may take a while)...");
                // Always provision brand-new base-BERT models for a new repository (never reuse chess seeds).
                boolean modelsReady = domainModelService.provisionFreshDomainModels(
                        repositoryName,
                        stepCallback == null ? null : stepCallback::onStep);
                if (modelsReady) {
                    notifyStep(stepCallback, "Domain NER/REL models ready");
                } else {
                    notifyStep(stepCallback, "Warning: domain NER/REL models were not fully provisioned");
                    logger.warn("Repository '{}' created, but domain NER/REL models were not fully provisioned",
                            repositoryName);
                }
            } else {
                notifyStep(stepCallback, "AllegroGraph rejected repository creation (" + response.getStatusCode() + ")");
            }
            return created;

        } catch (Exception e) {
            logger.error("Error creating repository {}: {}", repositoryName, e.getMessage());
            notifyStep(stepCallback, "Error: " + e.getMessage());
            return false;
        }
    }

    private void notifyStep(StepCallback stepCallback, String step) {
        if (stepCallback != null && step != null) {
            stepCallback.onStep(step);
        }
    }

    public String executeSparqlQueryString(String sparqlQuery) {
        logger.debug("Executing SPARQL query: {}", sparqlQuery);

        try {
            String url = String.format("http://%s:%d/repositories/%s", host, port, currentRepository);
            logger.debug("AllegroGraph URL: {}", url);
            logger.debug("Repository: {}, Host: {}, Port: {}", currentRepository, host, port);
            
            HttpHeaders headers = createAuthHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            headers.set("Accept", "application/sparql-results+json, application/json, text/plain");
            
            String requestBody = "query=" + URLEncoder.encode(sparqlQuery, StandardCharsets.UTF_8);
            logger.debug("Request body: {}", requestBody);
            
            HttpEntity<String> request = new HttpEntity<>(requestBody, headers);
            
            ResponseEntity<String> response = restTemplate.exchange(
                url, HttpMethod.POST, request, String.class);
            
            logger.debug("Response status: {}", response.getStatusCode());
            logger.debug("Response body: {}", response.getBody());
            
            return formatSparqlResults(response.getBody());
            
        } catch (Exception e) {
            logger.error("Error executing SPARQL query: {}", e.getMessage(), e);
            return "Error executing query: " + e.getMessage();
        }
    }

    public String executeConstructQuery(String sparqlQuery) {
        logger.debug("Executing CONSTRUCT query: {}", sparqlQuery);
        return executeSparqlQueryString(sparqlQuery);
    }

    public String executeAskQuery(String sparqlQuery) {
        logger.debug("Executing ASK query: {}", sparqlQuery);
        return executeSparqlQueryString(sparqlQuery);
    }

    public String executeUpdateQuery(String sparqlQuery) {
        logger.debug("Executing UPDATE query: {}", sparqlQuery);

        try {
            String url = String.format("http://%s:%d/repositories/%s/statements", host, port, currentRepository);
            
            HttpHeaders headers = createAuthHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            
            String requestBody = "update=" + URLEncoder.encode(sparqlQuery, StandardCharsets.UTF_8);
            HttpEntity<String> request = new HttpEntity<>(requestBody, headers);
            
            restTemplate.exchange(
                url, HttpMethod.POST, request, String.class);
            
            return "Update executed successfully";
            
        } catch (Exception e) {
            logger.error("Error executing UPDATE query: {}", e.getMessage());
            return "Error executing update: " + e.getMessage();
        }
    }

    public String getRepositoryInfo() {
        try {
            String url = String.format("http://%s:%d/repositories/%s/size", host, port, currentRepository);

            HttpHeaders headers = createAuthHeaders();
            HttpEntity<String> request = new HttpEntity<>(headers);

            ResponseEntity<String> response = restTemplate.exchange(
                url, HttpMethod.GET, request, String.class);

            return String.format("Repository: %s, Size: %s triples", currentRepository, response.getBody());
            
        } catch (Exception e) {
            logger.error("Error getting repository info: {}", e.getMessage());
            return "Error getting repository info: " + e.getMessage();
        }
    }

    public Map<String, Object> executeSparqlQuery(String sparqlQuery) {
        logger.debug("Executing SPARQL query for API: {}", sparqlQuery);

        try {
            String url = String.format("http://%s:%d/repositories/%s", host, port, currentRepository);
            logger.debug("AllegroGraph URL: {}", url);
            
            HttpHeaders headers = createAuthHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            headers.set("Accept", "application/sparql-results+json, application/json, text/plain");
            
            String requestBody = "query=" + URLEncoder.encode(sparqlQuery, StandardCharsets.UTF_8);
            HttpEntity<String> request = new HttpEntity<>(requestBody, headers);
            
            ResponseEntity<String> response = restTemplate.exchange(
                url, HttpMethod.POST, request, String.class);
            
            logger.debug("Response status: {}", response.getStatusCode());
            logger.debug("Response body: {}", response.getBody());
            
            return parseSparqlResults(response.getBody());
            
        } catch (Exception e) {
            logger.error("Error executing SPARQL query: {}", e.getMessage(), e);
            Map<String, Object> errorResult = new HashMap<>();
            errorResult.put("error", "Error executing query: " + e.getMessage());
            return errorResult;
        }
    }

    public Map<String, Object> getRepositoryInfoMap() {
        try {
            String url = String.format("http://%s:%d/repositories/%s/size", host, port, currentRepository);

            HttpHeaders headers = createAuthHeaders();
            HttpEntity<String> request = new HttpEntity<>(headers);

            ResponseEntity<String> response = restTemplate.exchange(
                url, HttpMethod.GET, request, String.class);

            Map<String, Object> info = new HashMap<>();
            info.put("repository", currentRepository);
            info.put("size", response.getBody());
            info.put("host", host);
            info.put("port", port);

            return info;
            
        } catch (Exception e) {
            logger.error("Error getting repository info: {}", e.getMessage());
            Map<String, Object> errorResult = new HashMap<>();
            errorResult.put("error", "Error getting repository info: " + e.getMessage());
            return errorResult;
        }
    }

    private Map<String, Object> parseSparqlResults(String response) {
        Map<String, Object> result = new HashMap<>();
        
        try {
            if (response == null || response.trim().isEmpty()) {
                result.put("headers", new ArrayList<>());
                result.put("rows", new ArrayList<>());
                result.put("message", "No results found.");
                return result;
            }
            
            logger.debug("Raw response: {}", response);
            
            // Try to parse as JSON first
            try {
                ObjectMapper mapper = new ObjectMapper();
                JsonNode root = mapper.readTree(response);
                
                JsonNode head = root.get("head");
                JsonNode vars = head.get("vars");
                JsonNode results = root.get("results");
                JsonNode bindings = results.get("bindings");
                
                if (bindings == null || !bindings.isArray() || bindings.isEmpty()) {
                    result.put("headers", new ArrayList<>());
                    result.put("rows", new ArrayList<>());
                    result.put("message", "No results found.");
                    return result;
                }
                
                // Get variable names
                List<String> variableNames = new ArrayList<>();
                if (vars != null && vars.isArray()) {
                    for (JsonNode var : vars) {
                        variableNames.add(var.asText());
                    }
                }
                
                // Parse data rows
                List<List<String>> dataRows = new ArrayList<>();
                for (JsonNode binding : bindings) {
                    List<String> row = new ArrayList<>();
                    for (String varName : variableNames) {
                        JsonNode value = binding.get(varName);
                        if (value != null && value.has("value")) {
                            String cellValue = value.get("value").asText().replaceAll("\\r?\\n", " ");
                            row.add(cellValue);
                        } else {
                            row.add("");
                        }
                    }
                    dataRows.add(row);
                }
                
                result.put("headers", variableNames);
                result.put("rows", dataRows);
                result.put("count", dataRows.size());
                
                logger.debug("Parsed result: {} headers, {} rows", variableNames.size(), dataRows.size());
                
                return result;
                
            } catch (Exception jsonException) {
                logger.debug("Not JSON format, trying as plain text: {}", jsonException.getMessage());
                
                // If not JSON, return as plain text
                result.put("headers", new ArrayList<>());
                result.put("rows", new ArrayList<>());
                result.put("message", response);
                return result;
            }
            
        } catch (Exception e) {
            logger.error("Error parsing SPARQL results: {}", e.getMessage());
            result.put("error", "Error parsing results: " + e.getMessage());
            return result;
        }
    }

    private HttpHeaders createAuthHeaders() {
        HttpHeaders headers = new HttpHeaders();
        String auth = username + ":" + password;
        String encodedAuth = Base64.getEncoder().encodeToString(auth.getBytes());
        headers.set("Authorization", "Basic " + encodedAuth);
        return headers;
    }
    
    private String formatSparqlResults(String response) {
        try {
            if (response == null || response.trim().isEmpty()) {
                return "No results found.";
            }
            
            logger.debug("Raw response: {}", response);
            
            // Try to parse as JSON first
            try {
                ObjectMapper mapper = new ObjectMapper();
                JsonNode root = mapper.readTree(response);
                
                JsonNode head = root.get("head");
                JsonNode vars = head.get("vars");
                JsonNode results = root.get("results");
                JsonNode bindings = results.get("bindings");
                
                if (bindings == null || !bindings.isArray() || bindings.isEmpty()) {
                    return "No results found.";
                }
                
                // Get variable names
                List<String> variableNames = new ArrayList<>();
                if (vars != null && vars.isArray()) {
                    for (JsonNode var : vars) {
                        variableNames.add(var.asText());
                    }
                }
                
                // Format as tab-separated values
                StringBuilder result = new StringBuilder();
                
                // Add header row
                result.append(String.join("|||", variableNames)).append("\n");
                
                // Add data rows
                for (JsonNode binding : bindings) {
                    List<String> row = new ArrayList<>();
                    for (String varName : variableNames) {
                        JsonNode value = binding.get(varName);
                        if (value != null && value.has("value")) {
                            // Replace any newlines in the value to prevent table formatting issues
                            String cellValue = value.get("value").asText().replaceAll("\\r?\\n", " ");
                            row.add(cellValue);
                        } else {
                            row.add("");
                        }
                    }
                    result.append(String.join("|||", row)).append("\n");
                }
                
                logger.debug("Formatted result: {}", result);
                
                return result.toString();
                
            } catch (Exception jsonException) {
                logger.debug("Not JSON format, trying as tab-separated: {}", jsonException.getMessage());
                
                // If not JSON, assume it's already tab-separated or plain text
                return response;
            }
            
        } catch (Exception e) {
            logger.error("Error formatting SPARQL results: {}", e.getMessage());
            return "Error formatting results: " + e.getMessage();
        }
    }
}
