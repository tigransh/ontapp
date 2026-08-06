package am.sci.ipia.lemp.ontapp.controller;

import am.sci.ipia.lemp.ontapp.model.ProcessingStatus;
import am.sci.ipia.lemp.ontapp.service.DomainModelService;
import am.sci.ipia.lemp.ontapp.service.ModelTrainingService;
import am.sci.ipia.lemp.ontapp.service.ProcessingStatusService;
import am.sci.ipia.lemp.ontapp.util.UrlUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Controller
@RequestMapping("/models")
public class ModelsController {

    private static final Logger logger = LoggerFactory.getLogger(ModelsController.class);

    @Autowired
    private ModelTrainingService modelTrainingService;

    @Autowired
    private ProcessingStatusService processingStatusService;

    @Autowired
    private DomainModelService domainModelService;

    private final RestTemplate restTemplate = new RestTemplate();

    @GetMapping
    public String models(Model model) {
        logger.debug("Models page requested");

        // Base-model statuses (fresh bert-base-uncased domain models, not chess seeds)
        model.addAttribute("nerStatus", modelTrainingService.getNerModelStatus());
        model.addAttribute("relStatus", modelTrainingService.getRelModelStatus());

        // Get available repositories for fine-tuning
        List<String> repositories = new ArrayList<>();
        Map<String, Map<String, Object>> trainingDataStats = new HashMap<>();
        Map<String, Map<String, Object>> domainModelStatuses = new HashMap<>();
        
        try {
            ResponseEntity<String[]> reposResponse = restTemplate.getForEntity(
                UrlUtils.buildEndpointUrl("sparql", "repositories"), String[].class);
            String[] body = reposResponse.getBody();
            repositories = body != null 
                ? List.of(body) 
                : new ArrayList<>();
            
            // Get training data stats and domain model status for each repository
            for (String repo : repositories) {
                try {
                    Map<String, Object> stats = modelTrainingService.getTrainingDataStats(repo);
                    trainingDataStats.put(repo, stats);
                } catch (Exception e) {
                    logger.warn("Error getting training data stats for {}: {}", repo, e.getMessage());
                    trainingDataStats.put(repo, Map.of("error", e.getMessage()));
                }
                try {
                    domainModelService.ensureDomainModels(repo);
                    domainModelStatuses.put(repo, domainModelService.getDomainModelStatus(repo));
                } catch (Exception e) {
                    logger.warn("Error getting domain model status for {}: {}", repo, e.getMessage());
                    domainModelStatuses.put(repo, Map.of("error", e.getMessage(), "ready", false));
                }
            }
            
            logger.info("Fetched repositories for models page: {}", repositories);
        } catch (Exception e) {
            logger.error("Error fetching repositories: {}", e.getMessage());
        }
        
        model.addAttribute("repositories", repositories);
        model.addAttribute("trainingDataStats", trainingDataStats);
        model.addAttribute("domainModelStatuses", domainModelStatuses);
        model.addAttribute("nerTrainingDatasets", modelTrainingService.getNerTrainingDatasets());
        model.addAttribute("relTrainingDatasets", modelTrainingService.getRelTrainingDatasets());

        return "models";
    }

    @PostMapping("/fine-tune/ner")
    @ResponseBody
    public Map<String, Object> fineTuneNer(@RequestParam String repository) {
        logger.info("NER fine-tuning requested for repository: {}", repository);

        // Validate repository exists and has data
        try {
            Map<String, Object> repoStats = modelTrainingService.getTrainingDataStats(repository);
            if (!repoStats.containsKey("available") || !(Boolean) repoStats.get("available")) {
                Map<String, Object> errorResponse = new HashMap<>();
                errorResponse.put("success", false);
                errorResponse.put("error", "Repository '" + repository + "' does not exist or has no data");
                return errorResponse;
            }
        } catch (Exception e) {
            logger.error("Error validating repository: {}", e.getMessage());
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", "Failed to validate repository: " + e.getMessage());
            return errorResponse;
        }

        // Create a unique training ID
        String trainingId = "ner-training-" + UUID.randomUUID().toString();

        // Start status tracking
        processingStatusService.startProcessing(trainingId, "Initializing NER fine-tuning...");
        
        // Start training asynchronously with status updates
        new Thread(() -> {
            try {
                Map<String, Object> trainingResult = modelTrainingService.startNerFineTuning(repository, (step, output) -> {
                    processingStatusService.updateStep(trainingId, step, output);
                });
                
                ProcessingStatus status = processingStatusService.getStatus(trainingId);
                if (status != null && status.getStatus().equals("processing")) {
                    // Store training data file paths in status
                    if (trainingResult.containsKey("trainingDataFile") && trainingResult.get("trainingDataFile") != null) {
                        status.setTrainingDataFile(trainingResult.get("trainingDataFile").toString());
                    }
                    if (trainingResult.containsKey("tokenizedDatasetFile") && trainingResult.get("tokenizedDatasetFile") != null) {
                        status.setTokenizedDatasetFile(trainingResult.get("tokenizedDatasetFile").toString());
                    }
                    processingStatusService.completeProcessing(trainingId, "NER fine-tuning completed successfully");
                }
            } catch (Exception e) {
                logger.error("Error during NER fine-tuning: {}", e.getMessage(), e);
                processingStatusService.failProcessing(trainingId, "Error: " + e.getMessage());
            }
        }).start();
        
        // Return immediately with training ID
        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("trainingId", trainingId);
        response.put("message", "NER fine-tuning started");
        return response;
    }

    @PostMapping("/fine-tune/rel")
    @ResponseBody
    public Map<String, Object> fineTuneRel(@RequestParam String repository) {
        logger.info("REL fine-tuning requested for repository: {}", repository);

        // Validate repository exists and has data
        try {
            Map<String, Object> repoStats = modelTrainingService.getTrainingDataStats(repository);
            if (!repoStats.containsKey("available") || !(Boolean) repoStats.get("available")) {
                Map<String, Object> errorResponse = new HashMap<>();
                errorResponse.put("success", false);
                errorResponse.put("error", "Repository '" + repository + "' does not exist or has no data");
                return errorResponse;
            }
        } catch (Exception e) {
            logger.error("Error validating repository: {}", e.getMessage());
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", "Failed to validate repository: " + e.getMessage());
            return errorResponse;
        }

        // Create a unique training ID
        String trainingId = "rel-training-" + UUID.randomUUID().toString();

        // Start status tracking
        processingStatusService.startProcessing(trainingId, "Initializing REL fine-tuning...");
        
        // Start training asynchronously with status updates
        new Thread(() -> {
            try {
                Map<String, Object> trainingResult = modelTrainingService.startRelFineTuning(repository, (step, output) -> {
                    processingStatusService.updateStep(trainingId, step, output);
                });
                
                ProcessingStatus status = processingStatusService.getStatus(trainingId);
                if (status != null && status.getStatus().equals("processing")) {
                    // Store training data file paths in status
                    if (trainingResult.containsKey("trainingDataFile") && trainingResult.get("trainingDataFile") != null) {
                        status.setTrainingDataFile(trainingResult.get("trainingDataFile").toString());
                    }
                    if (trainingResult.containsKey("tokenizedDatasetFile") && trainingResult.get("tokenizedDatasetFile") != null) {
                        status.setTokenizedDatasetFile(trainingResult.get("tokenizedDatasetFile").toString());
                    }
                    processingStatusService.completeProcessing(trainingId, "REL fine-tuning completed successfully");
                }
            } catch (Exception e) {
                logger.error("Error during REL fine-tuning: {}", e.getMessage(), e);
                processingStatusService.failProcessing(trainingId, "Error: " + e.getMessage());
            }
        }).start();
        
        // Return immediately with training ID
        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("trainingId", trainingId);
        response.put("message", "REL fine-tuning started");
        return response;
    }

    @GetMapping("/training-status/{trainingId}")
    @ResponseBody
    public ProcessingStatus getTrainingStatus(@PathVariable String trainingId) {
        logger.debug("Training status requested for: {}", trainingId);
        ProcessingStatus status = processingStatusService.getStatus(trainingId);
        if (status == null) {
            status = new ProcessingStatus(trainingId);
            status.setStatus("not_found");
        }
        return status;
    }

    @GetMapping("/training-data/{repository}")
    @ResponseBody
    public Map<String, Object> getTrainingDataStats(@PathVariable String repository) {
        logger.info("Training data stats requested for repository: {}", repository);
        return modelTrainingService.getTrainingDataStats(repository);
    }
}

