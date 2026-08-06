package am.sci.ipia.lemp.ontapp.controller;

import am.sci.ipia.lemp.ontapp.model.Message;
import am.sci.ipia.lemp.ontapp.model.KnowledgeChunk;
import am.sci.ipia.lemp.ontapp.model.SparqlQuery;
import am.sci.ipia.lemp.ontapp.service.KnowledgeChunkService;
import am.sci.ipia.lemp.ontapp.service.GraphService;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Controller
public class HomeController {
    
    private static final Logger logger = LoggerFactory.getLogger(HomeController.class);
    private List<Message> messages = new ArrayList<>();
    
    @Autowired
    private KnowledgeChunkService knowledgeChunkService;

    @Autowired
    private GraphService graphService;
    
    private final RestTemplate restTemplate = new RestTemplate();
    
    @GetMapping({"/", "/ontologies"})
    public String ontologies(Model model) {
        logger.debug("Home page requested - current message count: {}", messages.size());
        model.addAttribute("messages", messages);
        model.addAttribute("newMessage", new Message());
        model.addAttribute("messageCount", messages.size());

        // Get data from API endpoints
        try {
            // Get SPARQL queries from API
            ResponseEntity<SparqlQuery[]> sparqlResponse = restTemplate.getForEntity(
                UrlUtils.buildCollectionUrl("sparql"), SparqlQuery[].class);
            model.addAttribute("sparqlQueries", List.of(sparqlResponse.getBody()));
        } catch (Exception e) {
            logger.error("Error fetching SPARQL queries from API: {}", e.getMessage());
            model.addAttribute("sparqlQueries", new ArrayList<>());
        }

        try {
            // Get knowledge chunks from API
            ResponseEntity<KnowledgeChunk[]> chunksResponse = restTemplate.getForEntity(
                UrlUtils.buildCollectionUrl("knowledge-chunks"), KnowledgeChunk[].class);
            model.addAttribute("knowledgeChunks", List.of(chunksResponse.getBody()));
        } catch (Exception e) {
            logger.error("Error fetching knowledge chunks from API: {}", e.getMessage());
            model.addAttribute("knowledgeChunks", new ArrayList<>());
        }

        // Get repository information
        try {
            // Get current repository directly from service
            model.addAttribute("currentRepository", graphService.getCurrentRepository());
            logger.info("HomeController: Fetched currentRepository from service: {}", graphService.getCurrentRepository());
        } catch (Exception e) {
            logger.error("Error fetching current repository from service: {}", e.getMessage());
            model.addAttribute("currentRepository", "Unknown"); // Fallback
        }

        try {
            // Get all repositories, excluding "processed"
            ResponseEntity<String[]> reposResponse = restTemplate.getForEntity(
                UrlUtils.buildEndpointUrl("sparql", "repositories"), String[].class);
            List<String> allRepos = reposResponse.getBody() != null ? List.of(reposResponse.getBody()) : new ArrayList<>();
            // Filter out "processed" repository
            List<String> filteredRepos = allRepos.stream()
                .filter(repo -> !"processed".equals(repo))
                .collect(Collectors.toList());
            model.addAttribute("repositories", filteredRepos);
            logger.info("HomeController: Fetched repositories (excluding 'processed'): {}", filteredRepos);
        } catch (Exception e) {
            logger.error("Error fetching repositories from API: {}", e.getMessage());
            model.addAttribute("repositories", new ArrayList<>());
        }

        return "index";
    }
    
    @PostMapping({"/", "/ontologies"})
    public String ontologiesPost(Model model) {
        // This handles forwarded requests from GraphController
        logger.debug("Home page POST requested - current message count: {}", messages.size());
        model.addAttribute("messages", messages);
        model.addAttribute("newMessage", new Message());
        model.addAttribute("messageCount", messages.size());

        // Get data from API endpoints
        try {
            // Get SPARQL queries from API
            ResponseEntity<SparqlQuery[]> sparqlResponse = restTemplate.getForEntity(
                UrlUtils.buildCollectionUrl("sparql"), SparqlQuery[].class);
            model.addAttribute("sparqlQueries", List.of(sparqlResponse.getBody()));
        } catch (Exception e) {
            logger.error("Error fetching SPARQL queries from API: {}", e.getMessage());
            model.addAttribute("sparqlQueries", new ArrayList<>());
        }

        try {
            // Get current repository directly from service
            model.addAttribute("currentRepository", graphService.getCurrentRepository());
            logger.info("HomeController (POST): Fetched currentRepository from service: {}", graphService.getCurrentRepository());
        } catch (Exception e) {
            logger.error("Error fetching current repository from service (POST): {}", e.getMessage());
            model.addAttribute("currentRepository", "Unknown"); // Fallback
        }

        try {
            // Get all repositories, excluding "processed"
            ResponseEntity<String[]> reposResponse = restTemplate.getForEntity(
                UrlUtils.buildEndpointUrl("sparql", "repositories"), String[].class);
            List<String> allRepos = reposResponse.getBody() != null ? List.of(reposResponse.getBody()) : new ArrayList<>();
            // Filter out "processed" repository
            List<String> filteredRepos = allRepos.stream()
                .filter(repo -> !"processed".equals(repo))
                .collect(Collectors.toList());
            model.addAttribute("repositories", filteredRepos);
            logger.info("HomeController (POST): Fetched repositories (excluding 'processed'): {}", filteredRepos);
        } catch (Exception e) {
            logger.error("Error fetching repositories from API (POST): {}", e.getMessage());
            model.addAttribute("repositories", new ArrayList<>());
        }
        
        try {
            // Get knowledge chunks from API
            ResponseEntity<KnowledgeChunk[]> chunksResponse = restTemplate.getForEntity(
                UrlUtils.buildCollectionUrl("knowledge-chunks"), KnowledgeChunk[].class);
            model.addAttribute("knowledgeChunks", List.of(chunksResponse.getBody()));
        } catch (Exception e) {
            logger.error("Error fetching knowledge chunks from API: {}", e.getMessage());
            model.addAttribute("knowledgeChunks", new ArrayList<>());
        }
        
        return "index";
    }
    
    @PostMapping("/add-message")
    public String addMessage(@RequestParam String content, 
                           @RequestParam(required = false) String author) {
        logger.debug("Adding new message - Content: '{}', Author: '{}'", content, author);
        Message message = new Message();
        message.setContent(content);
        message.setAuthor(author != null && !author.trim().isEmpty() ? author : "Anonymous");
        message.setTimestamp(LocalDateTime.now());
        messages.add(message);
        logger.info("Message added successfully. Total messages: {}", messages.size());
        return "redirect:/ontologies";
    }
    
    @GetMapping("/clear")
    public String clearMessages() {
        logger.info("Clearing all messages. Previous count: {}", messages.size());
        messages.clear();
        return "redirect:/ontologies";
    }
    
    @GetMapping("/about")
    public String about(Model model) {
        model.addAttribute("appName", "Simple Web App");
        model.addAttribute("version", "1.0.0");
        return "about";
    }
    
    
    // Knowledge Chunk endpoints
    @PostMapping("/add-knowledge-chunk")
    public String addKnowledgeChunk(@RequestParam String content) {
        logger.debug("Adding knowledge chunk with content: {}", content);

        try {
            // Create knowledge chunk via API
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> request = new HttpEntity<>(content, headers);

            ResponseEntity<KnowledgeChunk> response = restTemplate.postForEntity(
                UrlUtils.buildCollectionUrl("knowledge-chunks"), request, KnowledgeChunk.class);

            if (response.getStatusCode().is2xxSuccessful()) {
                logger.info("Knowledge chunk created successfully via API");
            } else {
                logger.error("Failed to create knowledge chunk via API: {}", response.getStatusCode());
            }
        } catch (Exception e) {
            logger.error("Error creating knowledge chunk via API: {}", e.getMessage());
        }

        return "redirect:/ontologies";
    }
    
    @GetMapping("/knowledge-chunk/{id}")
    public String viewKnowledgeChunk(@RequestParam String id, Model model) {
        KnowledgeChunk chunk = knowledgeChunkService.getKnowledgeChunkById(id);
        if (chunk != null) {
            model.addAttribute("chunk", chunk);
            return "knowledge-chunk-details";
        }
        return "redirect:/ontologies";
    }
    
    @PostMapping("/delete-knowledge-chunk")
    public String deleteKnowledgeChunk(@RequestParam String id) {
        logger.info("Deleting knowledge chunk: {}", id);
        
        try {
            // Delete knowledge chunk via API
            restTemplate.delete(UrlUtils.buildResourceUrl("knowledge-chunks", id));
            logger.info("Knowledge chunk deleted successfully via API");
        } catch (Exception e) {
            logger.error("Error deleting knowledge chunk via API: {}", e.getMessage());
        }
        
        return "redirect:/ontologies";
    }
    
    @PostMapping("/process-knowledge-chunks")
    public String processKnowledgeChunks() {
        logger.info("Processing all unprocessed knowledge chunks");
        List<KnowledgeChunk> unprocessed = knowledgeChunkService.getUnprocessedChunks();
        for (KnowledgeChunk chunk : unprocessed) {
            knowledgeChunkService.markAsProcessed(chunk.getId());
        }
        return "redirect:/ontologies";
    }

    // Repository management endpoints
    @PostMapping("/switch-repository")
    public String switchRepository(@RequestParam String repositoryName) {
        logger.info("Switching to repository: {}", repositoryName);

        try {
            // Switch repository via API
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            HttpEntity<String> request = new HttpEntity<>("name=" + repositoryName, headers);

            ResponseEntity<Void> response = restTemplate.postForEntity(
                UrlUtils.buildEndpointUrl("sparql", "repository/switch"), request, Void.class);

            if (response.getStatusCode().is2xxSuccessful()) {
                logger.info("Successfully switched to repository: {}", repositoryName);
            } else {
                logger.error("Failed to switch to repository: {} - Status: {}", repositoryName, response.getStatusCode());
            }
        } catch (Exception e) {
            logger.error("Error switching repository via API: {}", e.getMessage());
        }

        return "redirect:/ontologies";
    }

    @PostMapping("/create-repository")
    public String createRepository(@RequestParam String repositoryName) {
        logger.info("Creating new repository: {}", repositoryName);

        try {
            // Create repository via API (async; UI prefers POST /api/sparql/repositories directly)
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            HttpEntity<String> request = new HttpEntity<>("name=" + repositoryName, headers);

            ResponseEntity<Map> response = restTemplate.postForEntity(
                UrlUtils.buildEndpointUrl("sparql", "repositories"), request, Map.class);

            if (response.getStatusCode().is2xxSuccessful()) {
                logger.info("Successfully started repository creation: {}", repositoryName);
            } else {
                logger.error("Failed to start repository creation: {} - Status: {}", repositoryName, response.getStatusCode());
            }
        } catch (Exception e) {
            logger.error("Error creating repository via API: {}", e.getMessage());
        }

        return "redirect:/ontologies";
    }

}
