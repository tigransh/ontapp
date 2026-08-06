package am.sci.ipia.lemp.ontapp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.TimeUnit;

@Service
public class ModelTrainingService {

    private static final Logger logger = LoggerFactory.getLogger(ModelTrainingService.class);

    @Value("${model.base:bert-base-uncased}")
    private String baseModel;

    @Value("${lemp.paths.training-data:notebook/training_data}")
    private String trainingDataDirectory;

    @Value("${lemp.paths.temp:webapp/ontapp/temp}")
    private String tempDirectory;

    @Value("${lemp.paths.working-dir:../..}")
    private String workingDirectory;

    @Value("${allegrograph.host:localhost}")
    private String allegroGraphHost;

    @Value("${allegrograph.port:10035}")
    private int allegroGraphPort;

    @Value("${allegrograph.username:test}")
    private String allegroGraphUsername;

    @Value("${allegrograph.password:xyzzy}")
    private String allegroGraphPassword;

    @Autowired(required = false)
    private GraphService graphService;

    @Autowired
    private ProcessingStatusService processingStatusService;

    @Autowired
    private DomainModelService domainModelService;

    private static final String NER_FINE_TUNING_SCRIPT = "python/ner_model_fine_tuning.py";
    private static final String REL_FINE_TUNING_SCRIPT = "python/rel_model_fine_tuning.py";
    private static final int TRAINING_TIMEOUT_SECONDS = 3600; // 1 hour timeout

    /**
     * Status callback interface for training progress updates
     */
    public interface StatusCallback {
        void onStep(String step, String output);
    }

    /**
     * Get status information for the shared initial NER model.
     */
    public Map<String, Object> getNerModelStatus() {
        return getNerModelStatus(null);
    }

    /**
     * Get NER model status for a repository domain, or the shared initial model when repository is null.
     */
    public Map<String, Object> getNerModelStatus(String repository) {
        Map<String, Object> status = new HashMap<>();
        
        try {
            File modelDir = resolveNerModelDir(repository);
            File baselineDir = resolveNerBaselineDir(repository);
            
            status.put("repository", repository);
            status.put("baseModel", baseModel);
            status.put("exists", modelDir.exists() && modelDir.isDirectory());
            status.put("baselineExists", baselineDir.exists() && baselineDir.isDirectory());
            
            if (modelDir.exists()) {
                status.put("path", modelDir.getAbsolutePath());
                status.put("lastModified", getLastModified(modelDir));
                status.put("size", getDirectorySize(modelDir));
            }
            
            if (baselineDir.exists()) {
                status.put("baselinePath", baselineDir.getAbsolutePath());
                status.put("baselineLastModified", getLastModified(baselineDir));
            }
            
            status.put("modelType", "BERT-based Named Entity Recognition");
            status.put("labels", new String[]{"O", "B-Entity", "I-Entity"});
            
        } catch (Exception e) {
            logger.error("Error getting NER model status: {}", e.getMessage());
            status.put("error", e.getMessage());
        }
        
        return status;
    }

    /**
     * Get status information for the shared initial REL model.
     */
    public Map<String, Object> getRelModelStatus() {
        return getRelModelStatus(null);
    }

    /**
     * Get REL model status for a repository domain, or the shared initial model when repository is null.
     */
    public Map<String, Object> getRelModelStatus(String repository) {
        Map<String, Object> status = new HashMap<>();
        
        try {
            File modelDir = resolveRelModelDir(repository);
            File baselineDir = resolveRelBaselineDir(repository);
            
            status.put("repository", repository);
            status.put("baseModel", baseModel);
            status.put("exists", modelDir.exists() && modelDir.isDirectory());
            status.put("baselineExists", baselineDir.exists() && baselineDir.isDirectory());
            
            if (modelDir.exists()) {
                status.put("path", modelDir.getAbsolutePath());
                status.put("lastModified", getLastModified(modelDir));
                status.put("size", getDirectorySize(modelDir));
            }
            
            if (baselineDir.exists()) {
                status.put("baselinePath", baselineDir.getAbsolutePath());
                status.put("baselineLastModified", getLastModified(baselineDir));
            }
            
            status.put("modelType", "BERT-based Relation Extraction");
            status.put("relations", new String[]{"no_relation", "related"});
            
        } catch (Exception e) {
            logger.error("Error getting REL model status: {}", e.getMessage());
            status.put("error", e.getMessage());
        }
        
        return status;
    }

    /**
     * Get training data statistics from a repository
     */
    public Map<String, Object> getTrainingDataStats(String repositoryName) {
        Map<String, Object> stats = new HashMap<>();
        
        try {
            if (graphService == null) {
                stats.put("error", "GraphService not available");
                stats.put("repository", repositoryName);
                stats.put("tripleCount", 0);
                stats.put("available", false);
                return stats;
            }
            
            logger.info("Getting training data stats from repository: {}", repositoryName);
            
            // Save current repository and switch to requested one
            String previousRepository = graphService.getCurrentRepository();
            try {
                graphService.setCurrentRepository(repositoryName);
                
                // Query repository for triple count
                String countQuery = "SELECT (COUNT(*) AS ?count) WHERE { ?s ?p ?o }";
                Map<String, Object> queryResult = graphService.executeSparqlQuery(countQuery);
                
                if (queryResult.containsKey("error")) {
                    stats.put("error", queryResult.get("error"));
                    stats.put("repository", repositoryName);
                    stats.put("tripleCount", 0);
                    stats.put("available", false);
                    return stats;
                }
                
                // Extract count from results
                int tripleCount = 0;
                if (queryResult.containsKey("rows") && queryResult.get("rows") instanceof List) {
                    @SuppressWarnings("unchecked")
                    List<List<String>> rows = (List<List<String>>) queryResult.get("rows");
                    if (!rows.isEmpty() && !rows.get(0).isEmpty()) {
                        try {
                            tripleCount = Integer.parseInt(rows.get(0).get(0));
                        } catch (NumberFormatException e) {
                            logger.warn("Could not parse triple count: {}", rows.get(0).get(0));
                        }
                    }
                }
                
                stats.put("repository", repositoryName);
                stats.put("tripleCount", tripleCount);
                stats.put("available", tripleCount > 0);
                
            } finally {
                // Restore previous repository
                if (previousRepository != null) {
                    graphService.setCurrentRepository(previousRepository);
                }
            }
            
        } catch (Exception e) {
            logger.error("Error getting training data stats: {}", e.getMessage());
            stats.put("error", e.getMessage());
            stats.put("repository", repositoryName);
            stats.put("tripleCount", 0);
            stats.put("available", false);
        }
        
        return stats;
    }

    public List<Map<String, String>> getNerTrainingDatasets() {
        return getTrainingDatasetFiles("ner");
    }

    public List<Map<String, String>> getRelTrainingDatasets() {
        return getTrainingDatasetFiles("rel");
    }

    private List<Map<String, String>> getTrainingDatasetFiles(String modelPrefix) {
        List<Map<String, String>> datasets = new ArrayList<>();
        try {
            File projectRoot = findProjectRoot();
            File trainingDir = new File(projectRoot, trainingDataDirectory);
            if (!trainingDir.exists() || !trainingDir.isDirectory()) {
                logger.info("Training data directory not found: {}", trainingDir.getAbsolutePath());
                return datasets;
            }

            File[] files = trainingDir.listFiles((dir, name) -> {
                String lower = name.toLowerCase();
                return lower.startsWith(modelPrefix + "_training_data_") || lower.startsWith(modelPrefix + "_tokenized_dataset_");
            });

            if (files == null || files.length == 0) {
                return datasets;
            }

            for (File file : files) {
                Map<String, String> entry = new HashMap<>();
                String name = file.getName();
                String lowerName = name.toLowerCase();
                boolean tokenized = lowerName.contains("tokenized");

                String repository = name
                    .replace(modelPrefix + "_training_data_", "")
                    .replace(modelPrefix + "_tokenized_dataset_", "")
                    .replace(".json", "");

                entry.put("type", tokenized ? "Tokenized dataset" : "Raw training data");
                entry.put("path", file.getAbsolutePath());
                entry.put("fileUrl", file.toURI().toString());
                entry.put("fileName", name);
                entry.put("repository", repository);
                entry.put("description", String.format("%s (%s)", tokenized ? "Tokenized dataset" : "Raw training data", repository));
                entry.put("lastModified", getLastModified(file));
                entry.put("lastModifiedEpoch", String.valueOf(file.lastModified()));
                entry.put("sizeBytes", String.valueOf(file.length()));

                datasets.add(entry);
            }

            datasets.sort((a, b) -> {
                long timeA = Long.parseLong(a.getOrDefault("lastModifiedEpoch", "0"));
                long timeB = Long.parseLong(b.getOrDefault("lastModifiedEpoch", "0"));
                return Long.compare(timeB, timeA);
            });

            if (datasets.size() > 10) {
                return new ArrayList<>(datasets.subList(0, 10));
            }
        } catch (Exception e) {
            logger.warn("Failed to list {} training datasets: {}", modelPrefix, e.getMessage());
        }

        return datasets;
    }

    /**
     * Start fine-tuning for NER model using ontology repository
     */
    public Map<String, Object> startNerFineTuning(String repositoryName) {
        return startNerFineTuning(repositoryName, null);
    }

    /**
     * Start fine-tuning for NER model using ontology repository with status updates
     */
    public Map<String, Object> startNerFineTuning(String repositoryName, StatusCallback statusCallback) {
        Map<String, Object> result = new HashMap<>();
        
        try {
            logger.info("Starting NER model fine-tuning with repository: {}", repositoryName);
            
            // Update status
            if (statusCallback != null) {
                statusCallback.onStep("Step 1: Loading Python script", "Preparing fine-tuning environment...");
            }
            
            // Load Python script from classpath
            Resource scriptResource = new ClassPathResource(NER_FINE_TUNING_SCRIPT);
            if (!scriptResource.exists()) {
                throw new RuntimeException("NER fine-tuning script not found: " + NER_FINE_TUNING_SCRIPT);
            }
            
            // Create temporary script file
            Path tempScriptFile = createTempFile("ner_fine_tuning_", ".py");
            try (InputStream in = scriptResource.getInputStream()) {
                Files.copy(in, tempScriptFile, StandardCopyOption.REPLACE_EXISTING);
            }
            
            // Prepare command
            String condaPythonPath = System.getProperty("user.home") + "/miniconda3/envs/lemp/bin/python";
            
            // Set working directory first
            File workingDir = findProjectRoot();

            // Fine-tune into the repository's domain NER folder
            domainModelService.ensureDomainModels(repositoryName);
            File outputDirFile = resolveNerModelDir(repositoryName);
            File baselineDirFile = resolveNerBaselineDir(repositoryName);
            String outputDir = outputDirFile.getAbsolutePath();
            String baselineDir = baselineDirFile.getAbsolutePath();
            
            logger.info("NER Model output directory (domain): {}", outputDir);
            logger.info("NER Model baseline directory (domain): {}", baselineDir);
            
            ProcessBuilder processBuilder = new ProcessBuilder(
                condaPythonPath,
                tempScriptFile.toString(),
                repositoryName,
                outputDir,
                baselineDir
            );
            
            processBuilder.directory(workingDir);
            processBuilder.redirectErrorStream(true);
            
            logger.info("Executing NER fine-tuning script for repository: {}", repositoryName);
            
            if (statusCallback != null) {
                statusCallback.onStep("Step 2: Executing Python script", "Starting fine-tuning process...");
            }
            
            Process process = processBuilder.start();
            
            // Read output - only capture lines that look like JSON (start with { or are part of JSON)
            StringBuilder output = new StringBuilder();
            StringBuilder allOutput = new StringBuilder(); // For full logging
            boolean inJson = false;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    allOutput.append(line).append("\n");
                    // Check if this line starts JSON or is part of JSON
                    String trimmed = line.trim();
                    if (trimmed.startsWith("{") || inJson) {
                        inJson = true;
                        output.append(line).append("\n");
                        // Check if JSON ends
                        if (trimmed.endsWith("}") && countBraces(output.toString()) == 0) {
                            break; // Complete JSON found
                        }
                    } else {
                        // Log non-JSON lines at debug level
                        logger.debug("NER Training (non-JSON): {}", line);
                        // Update status with non-JSON output (these are usually step messages)
                        if (statusCallback != null) {
                            // Check if this line contains training data file path
                            if (line.contains("Training data saved to:")) {
                                int pathIdx = line.indexOf("Training data saved to:") + "Training data saved to:".length();
                                if (pathIdx > 0 && line.length() > pathIdx) {
                                    String path = line.substring(pathIdx).trim();
                                    statusCallback.onStep("Training data saved", "Training data available at: " + path);
                                }
                            }
                            // Extract step information from Python logger output
                            else if (line.contains("Step") || line.contains("INFO")) {
                                // Extract step number and description
                                String stepInfo = line;
                                if (line.contains("Step")) {
                                    int stepIdx = line.indexOf("Step");
                                    stepInfo = line.substring(stepIdx);
                                    if (stepInfo.length() > 80) {
                                        stepInfo = stepInfo.substring(0, 80) + "...";
                                    }
                                } else if (line.contains("INFO")) {
                                    int infoIdx = line.indexOf("INFO");
                                    if (infoIdx >= 0 && line.length() > infoIdx + 10) {
                                        stepInfo = line.substring(infoIdx + 10);
                                        if (stepInfo.length() > 80) {
                                            stepInfo = stepInfo.substring(0, 80) + "...";
                                        }
                                    }
                                }
                                statusCallback.onStep("Training in progress", stepInfo);
                            } else if (line.contains("Extracting") || line.contains("Converting") || 
                                      line.contains("Loading") || line.contains("Training") || 
                                      line.contains("Saving")) {
                                String stepInfo = line.length() > 100 ? line.substring(0, 100) + "..." : line;
                                statusCallback.onStep("Training in progress", stepInfo);
                            }
                        }
                    }
                }
            }
            
            // If we didn't find JSON in the filtered output, try to extract from all output
            if (output.length() == 0 || !output.toString().trim().startsWith("{")) {
                String allStr = allOutput.toString();
                int jsonStart = allStr.indexOf("{");
                int jsonEnd = allStr.lastIndexOf("}") + 1;
                if (jsonStart >= 0 && jsonEnd > jsonStart) {
                    output = new StringBuilder(allStr.substring(jsonStart, jsonEnd));
                } else {
                    output = allOutput; // Fallback to all output
                }
            }
            
            // Wait for completion with periodic status updates
            if (statusCallback != null) {
                statusCallback.onStep("Step 3: Training model", "Waiting for training to complete...");
            }
            
            boolean finished = process.waitFor(TRAINING_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                if (statusCallback != null) {
                    statusCallback.onStep("Training failed", "Timeout after " + TRAINING_TIMEOUT_SECONDS + " seconds");
                }
                result.put("success", false);
                result.put("error", "Training timeout after " + TRAINING_TIMEOUT_SECONDS + " seconds");
                return result;
            }
            
            int exitCode = process.exitValue();
            
            if (statusCallback != null) {
                statusCallback.onStep("Step 4: Processing results", "Parsing training output...");
            }
            
            // Parse JSON output
            String outputStr = output.toString();
            logger.info("Full NER Python script output (first 2000 chars): {}", 
                outputStr.length() > 2000 ? outputStr.substring(0, 2000) + "..." : outputStr);
            
            try {
                // Extract JSON from output (might have log messages before/after)
                int jsonStart = outputStr.indexOf("{");
                int jsonEnd = outputStr.lastIndexOf("}") + 1;
                if (jsonStart >= 0 && jsonEnd > jsonStart) {
                    String jsonStr = outputStr.substring(jsonStart, jsonEnd);
                    logger.debug("Extracted JSON: {}", jsonStr);
                    ObjectMapper mapper = new ObjectMapper();
                    JsonNode jsonNode = mapper.readTree(jsonStr);
                    
                    result.put("success", jsonNode.has("success") && jsonNode.get("success").asBoolean());
                    result.put("repository", repositoryName);
                    result.put("triplesCount", jsonNode.has("triples_count") ? jsonNode.get("triples_count").asInt() : 0);
                    result.put("trainingExamples", jsonNode.has("training_examples") ? jsonNode.get("training_examples").asInt() : 0);
                    result.put("outputDir", jsonNode.has("output_dir") ? jsonNode.get("output_dir").asText() : outputDir);
                    result.put("trainingDataFile", jsonNode.has("training_data_file") && !jsonNode.get("training_data_file").isNull() 
                        ? jsonNode.get("training_data_file").asText() : null);
                    result.put("tokenizedDatasetFile", jsonNode.has("tokenized_dataset_file") && !jsonNode.get("tokenized_dataset_file").isNull() 
                        ? jsonNode.get("tokenized_dataset_file").asText() : null);
                    
                    if (jsonNode.has("error")) {
                        result.put("error", jsonNode.get("error").asText());
                        logger.error("NER Training error from Python script: {}", jsonNode.get("error").asText());
                    }
                    
                    // Update status with training data file paths
                    if (statusCallback != null) {
                        if (jsonNode.has("training_data_file") && !jsonNode.get("training_data_file").isNull()) {
                            String trainingDataPath = jsonNode.get("training_data_file").asText();
                            statusCallback.onStep("Training data saved", "Raw training data available at: " + trainingDataPath);
                        }
                        if (jsonNode.has("tokenized_dataset_file") && !jsonNode.get("tokenized_dataset_file").isNull()) {
                            String tokenizedDatasetPath = jsonNode.get("tokenized_dataset_file").asText();
                            statusCallback.onStep("Tokenized dataset saved", "Tokenized dataset available at: " + tokenizedDatasetPath);
                        }
                    }
                } else {
                    logger.warn("No JSON found in NER output. Exit code: {}. Output: {}", exitCode, outputStr);
                    result.put("success", exitCode == 0);
                    result.put("output", outputStr);
                    result.put("error", "No JSON output from Python script. Check logs for details.");
                }
            } catch (Exception e) {
                logger.error("Could not parse NER JSON output: {}. Full output: {}", e.getMessage(), outputStr);
                result.put("success", false);
                result.put("output", outputStr);
                result.put("error", "Failed to parse Python script output: " + e.getMessage());
            }
            
            if (exitCode != 0) {
                result.put("success", false);
                if (!result.containsKey("error")) {
                    result.put("error", "Training failed with exit code: " + exitCode);
                }
            }
            
            result.put("startedAt", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            
        } catch (Exception e) {
            logger.error("Error starting NER fine-tuning: {}", e.getMessage(), e);
            result.put("success", false);
            result.put("error", e.getMessage());
        }
        
        return result;
    }

    /**
     * Start fine-tuning for REL model using ontology repository
     */
    public Map<String, Object> startRelFineTuning(String repositoryName) {
        return startRelFineTuning(repositoryName, null);
    }

    /**
     * Start fine-tuning for REL model using ontology repository with status updates
     */
    public Map<String, Object> startRelFineTuning(String repositoryName, StatusCallback statusCallback) {
        Map<String, Object> result = new HashMap<>();
        
        try {
            logger.info("Starting REL model fine-tuning with repository: {}", repositoryName);
            
            // Update status
            if (statusCallback != null) {
                statusCallback.onStep("Step 1: Loading Python script", "Preparing fine-tuning environment...");
            }
            
            // Load Python script from classpath
            Resource scriptResource = new ClassPathResource(REL_FINE_TUNING_SCRIPT);
            if (!scriptResource.exists()) {
                throw new RuntimeException("REL fine-tuning script not found: " + REL_FINE_TUNING_SCRIPT);
            }
            
            // Create temporary script file
            Path tempScriptFile = createTempFile("rel_fine_tuning_", ".py");
            try (InputStream in = scriptResource.getInputStream()) {
                Files.copy(in, tempScriptFile, StandardCopyOption.REPLACE_EXISTING);
            }
            
            // Prepare command
            String condaPythonPath = System.getProperty("user.home") + "/miniconda3/envs/lemp/bin/python";
            
            // Set working directory first
            File workingDir = findProjectRoot();

            // Fine-tune into the repository's domain REL folder
            domainModelService.ensureDomainModels(repositoryName);
            File outputDirFile = resolveRelModelDir(repositoryName);
            File baselineDirFile = resolveRelBaselineDir(repositoryName);
            String outputDir = outputDirFile.getAbsolutePath();
            String baselineDir = baselineDirFile.getAbsolutePath();
            
            logger.info("REL Model output directory (domain): {}", outputDir);
            logger.info("REL Model baseline directory (domain): {}", baselineDir);
            
            ProcessBuilder processBuilder = new ProcessBuilder(
                condaPythonPath,
                tempScriptFile.toString(),
                repositoryName,
                outputDir,
                baselineDir
            );
            
            processBuilder.directory(workingDir);
            processBuilder.redirectErrorStream(true);
            
            logger.info("Executing REL fine-tuning script for repository: {}", repositoryName);
            
            if (statusCallback != null) {
                statusCallback.onStep("Step 2: Executing Python script", "Starting fine-tuning process...");
            }
            
            Process process = processBuilder.start();
            
            // Read output - only capture lines that look like JSON (start with { or are part of JSON)
            StringBuilder output = new StringBuilder();
            StringBuilder allOutput = new StringBuilder(); // For full logging
            boolean inJson = false;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    allOutput.append(line).append("\n");
                    // Check if this line starts JSON or is part of JSON
                    String trimmed = line.trim();
                    if (trimmed.startsWith("{") || inJson) {
                        inJson = true;
                        output.append(line).append("\n");
                        // Check if JSON ends
                        if (trimmed.endsWith("}") && countBraces(output.toString()) == 0) {
                            break; // Complete JSON found
                        }
                    } else {
                        // Log non-JSON lines at debug level
                        logger.debug("REL Training (non-JSON): {}", line);
                        // Update status with non-JSON output (these are usually step messages)
                        if (statusCallback != null) {
                            // Check if this line contains training data file path
                            if (line.contains("Training data saved to:")) {
                                int pathIdx = line.indexOf("Training data saved to:") + "Training data saved to:".length();
                                if (pathIdx > 0 && line.length() > pathIdx) {
                                    String path = line.substring(pathIdx).trim();
                                    statusCallback.onStep("Training data saved", "Training data available at: " + path);
                                }
                            }
                            // Extract step information from Python logger output
                            else if (line.contains("Step") || line.contains("INFO")) {
                                // Extract step number and description
                                String stepInfo = line;
                                if (line.contains("Step")) {
                                    int stepIdx = line.indexOf("Step");
                                    stepInfo = line.substring(stepIdx);
                                    if (stepInfo.length() > 80) {
                                        stepInfo = stepInfo.substring(0, 80) + "...";
                                    }
                                } else if (line.contains("INFO")) {
                                    int infoIdx = line.indexOf("INFO");
                                    if (infoIdx >= 0 && line.length() > infoIdx + 10) {
                                        stepInfo = line.substring(infoIdx + 10);
                                        if (stepInfo.length() > 80) {
                                            stepInfo = stepInfo.substring(0, 80) + "...";
                                        }
                                    }
                                }
                                statusCallback.onStep("Training in progress", stepInfo);
                            } else if (line.contains("Extracting") || line.contains("Converting") || 
                                      line.contains("Loading") || line.contains("Training") || 
                                      line.contains("Saving")) {
                                String stepInfo = line.length() > 100 ? line.substring(0, 100) + "..." : line;
                                statusCallback.onStep("Training in progress", stepInfo);
                            }
                        }
                    }
                }
            }
            
            // If we didn't find JSON in the filtered output, try to extract from all output
            if (output.length() == 0 || !output.toString().trim().startsWith("{")) {
                String allStr = allOutput.toString();
                int jsonStart = allStr.indexOf("{");
                int jsonEnd = allStr.lastIndexOf("}") + 1;
                if (jsonStart >= 0 && jsonEnd > jsonStart) {
                    output = new StringBuilder(allStr.substring(jsonStart, jsonEnd));
                } else {
                    output = allOutput; // Fallback to all output
                }
            }
            
            // Wait for completion with periodic status updates
            if (statusCallback != null) {
                statusCallback.onStep("Step 3: Training model", "Waiting for training to complete...");
            }
            
            boolean finished = process.waitFor(TRAINING_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                if (statusCallback != null) {
                    statusCallback.onStep("Training failed", "Timeout after " + TRAINING_TIMEOUT_SECONDS + " seconds");
                }
                result.put("success", false);
                result.put("error", "Training timeout after " + TRAINING_TIMEOUT_SECONDS + " seconds");
                return result;
            }
            
            int exitCode = process.exitValue();
            
            if (statusCallback != null) {
                statusCallback.onStep("Step 4: Processing results", "Parsing training output...");
            }
            
            // Parse JSON output
            String outputStr = output.toString();
            logger.info("Full REL Python script output (first 2000 chars): {}", 
                outputStr.length() > 2000 ? outputStr.substring(0, 2000) + "..." : outputStr);
            
            try {
                // Extract JSON from output (might have log messages before/after)
                int jsonStart = outputStr.indexOf("{");
                int jsonEnd = outputStr.lastIndexOf("}") + 1;
                if (jsonStart >= 0 && jsonEnd > jsonStart) {
                    String jsonStr = outputStr.substring(jsonStart, jsonEnd);
                    logger.debug("Extracted JSON: {}", jsonStr);
                    ObjectMapper mapper = new ObjectMapper();
                    JsonNode jsonNode = mapper.readTree(jsonStr);
                    
                    result.put("success", jsonNode.has("success") && jsonNode.get("success").asBoolean());
                    result.put("repository", repositoryName);
                    result.put("triplesCount", jsonNode.has("triples_count") ? jsonNode.get("triples_count").asInt() : 0);
                    result.put("trainingExamples", jsonNode.has("training_examples") ? jsonNode.get("training_examples").asInt() : 0);
                    result.put("outputDir", jsonNode.has("output_dir") ? jsonNode.get("output_dir").asText() : outputDir);
                    result.put("trainingDataFile", jsonNode.has("training_data_file") && !jsonNode.get("training_data_file").isNull() 
                        ? jsonNode.get("training_data_file").asText() : null);
                    result.put("tokenizedDatasetFile", jsonNode.has("tokenized_dataset_file") && !jsonNode.get("tokenized_dataset_file").isNull() 
                        ? jsonNode.get("tokenized_dataset_file").asText() : null);
                    
                    if (jsonNode.has("error")) {
                        result.put("error", jsonNode.get("error").asText());
                        logger.error("REL Training error from Python script: {}", jsonNode.get("error").asText());
                    }
                    
                    // Update status with training data file paths
                    if (statusCallback != null) {
                        if (jsonNode.has("training_data_file") && !jsonNode.get("training_data_file").isNull()) {
                            String trainingDataPath = jsonNode.get("training_data_file").asText();
                            statusCallback.onStep("Training data saved", "Raw training data available at: " + trainingDataPath);
                        }
                        if (jsonNode.has("tokenized_dataset_file") && !jsonNode.get("tokenized_dataset_file").isNull()) {
                            String tokenizedDatasetPath = jsonNode.get("tokenized_dataset_file").asText();
                            statusCallback.onStep("Tokenized dataset saved", "Tokenized dataset available at: " + tokenizedDatasetPath);
                        }
                    }
                } else {
                    logger.warn("No JSON found in REL output. Exit code: {}. Output: {}", exitCode, outputStr);
                    result.put("success", exitCode == 0);
                    result.put("output", outputStr);
                    result.put("error", "No JSON output from Python script. Check logs for details.");
                }
            } catch (Exception e) {
                logger.error("Could not parse REL JSON output: {}. Full output: {}", e.getMessage(), outputStr);
                result.put("success", false);
                result.put("output", outputStr);
                result.put("error", "Failed to parse Python script output: " + e.getMessage());
            }
            
            if (exitCode != 0) {
                result.put("success", false);
                if (!result.containsKey("error")) {
                    result.put("error", "Training failed with exit code: " + exitCode);
                }
                if (statusCallback != null) {
                    statusCallback.onStep("Training failed", result.get("error").toString());
                }
            } else {
                if (statusCallback != null) {
                    statusCallback.onStep("Training completed", "Model saved successfully");
                }
            }
            
            result.put("startedAt", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            
        } catch (Exception e) {
            logger.error("Error starting REL fine-tuning: {}", e.getMessage(), e);
            if (statusCallback != null) {
                statusCallback.onStep("Training failed", "Error: " + e.getMessage());
            }
            result.put("success", false);
            result.put("error", e.getMessage());
        }
        
        return result;
    }

    /**
     * Count opening and closing braces to check if JSON is complete
     */
    private int countBraces(String str) {
        int count = 0;
        for (char c : str.toCharArray()) {
            if (c == '{') count++;
            else if (c == '}') count--;
        }
        return count;
    }

    /**
     * Resolve project working directory from config, with notebook/ discovery fallback.
     */
    private File findProjectRoot() {
        File configured = new File(workingDirectory);
        if (configured.exists()) {
            return configured;
        }
        File workingDir = new File(".");
        File notebookDir = new File(workingDir, "notebook");
        if (!notebookDir.exists()) {
            File parentDir = workingDir.getParentFile();
            if (parentDir != null) {
                File parentNotebookDir = new File(parentDir, "notebook");
                if (parentNotebookDir.exists()) {
                    return parentDir;
                }
                File grandParentDir = parentDir.getParentFile();
                if (grandParentDir != null) {
                    File grandParentNotebookDir = new File(grandParentDir, "notebook");
                    if (grandParentNotebookDir.exists()) {
                        return grandParentDir;
                    }
                }
            }
        }
        return workingDir;
    }

    private Path createTempFile(String prefix, String suffix) throws IOException {
        Path directory = resolvePath(tempDirectory);
        if (!Files.exists(directory)) {
            Files.createDirectories(directory);
        }
        return Files.createTempFile(directory, prefix, suffix);
    }

    private Path resolvePath(String pathValue) {
        Path path = Paths.get(pathValue);
        if (path.isAbsolute()) {
            return path.normalize();
        }
        return findProjectRoot().toPath().resolve(path).normalize();
    }

    private File resolveNerModelDir(String repository) {
        if (repository != null && !repository.isBlank()) {
            return domainModelService.getNerModelPath(repository).toFile();
        }
        // No global chess seed anymore; status without a repo refers to configured base model id.
        File placeholder = resolvePath("models/base-bert-ner").toFile();
        return placeholder;
    }

    private File resolveRelModelDir(String repository) {
        if (repository != null && !repository.isBlank()) {
            return domainModelService.getRelModelPath(repository).toFile();
        }
        File placeholder = resolvePath("models/base-bert-rel").toFile();
        return placeholder;
    }

    private File resolveNerBaselineDir(String repository) {
        if (repository != null && !repository.isBlank()) {
            return domainModelService.getNerBaselinePath(repository).toFile();
        }
        return resolvePath("models/base-bert-ner").toFile();
    }

    private File resolveRelBaselineDir(String repository) {
        if (repository != null && !repository.isBlank()) {
            return domainModelService.getRelBaselinePath(repository).toFile();
        }
        return resolvePath("models/base-bert-rel").toFile();
    }

    private String getLastModified(File dir) {
        try {
            Path path = Paths.get(dir.toURI());
            LocalDateTime lastModified = LocalDateTime.ofInstant(
                Files.getLastModifiedTime(path).toInstant(),
                java.time.ZoneId.systemDefault()
            );
            return lastModified.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        } catch (Exception e) {
            return "Unknown";
        }
    }

    private long getDirectorySize(File dir) {
        long size = 0;
        try {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isFile()) {
                        size += file.length();
                    } else if (file.isDirectory()) {
                        size += getDirectorySize(file);
                    }
                }
            }
        } catch (Exception e) {
            logger.warn("Error calculating directory size: {}", e.getMessage());
        }
        return size;
    }
}

