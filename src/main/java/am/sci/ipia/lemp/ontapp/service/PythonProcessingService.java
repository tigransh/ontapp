package am.sci.ipia.lemp.ontapp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ClassPathResource;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class PythonProcessingService {

    private static final Logger logger = LoggerFactory.getLogger(PythonProcessingService.class);
    
    /**
     * Callback interface for real-time status updates
     */
    public interface StatusCallback {
        void updateStatus(String step, String output);
    }
    
    private static final String TEXT_TO_RDF_SCRIPT_PATH = "python/text_to_rdf_processor.py";
    private static final String RDF_TO_BERT_SCRIPT_PATH = "python/rdf_to_bert_processor.py";
    private static final int TIMEOUT_SECONDS = 300; // 5 minutes timeout

    private final Path generatedRdfDir;
    private final Path tempDir;
    private final Path workingDir;
    private final String runPythonScript;
    private final DomainModelService domainModelService;
    private final GraphService graphService;

    public PythonProcessingService(
            @Value("${lemp.paths.generated-rdf:webapp/ontapp/generated_rdf}") String generatedRdfDir,
            @Value("${lemp.paths.temp:webapp/ontapp/temp}") String tempDir,
            @Value("${lemp.paths.working-dir:../..}") String workingDir,
            @Value("${lemp.paths.run-python-script:webapp/ontapp/run_python.sh}") String runPythonScript,
            DomainModelService domainModelService,
            GraphService graphService) {
        this.workingDir = Paths.get(workingDir).toAbsolutePath().normalize();
        this.generatedRdfDir = resolveAgainstWorkingDir(generatedRdfDir);
        this.tempDir = resolveAgainstWorkingDir(tempDir);
        this.runPythonScript = runPythonScript;
        this.domainModelService = domainModelService;
        this.graphService = graphService;
    }

    private Path resolveAgainstWorkingDir(String pathValue) {
        Path path = Paths.get(pathValue);
        if (path.isAbsolute()) {
            return path.normalize();
        }
        return workingDir.resolve(path).normalize();
    }
    
    /**
     * Process text through the text-to-RDF Python pipeline
     */
    public ProcessingResult processTextToRdf(String text) {
        return processTextToRdf(text, null, null);
    }

    public ProcessingResult processTextToRdf(String text, StatusCallback statusCallback) {
        return processTextToRdf(text, statusCallback, null);
    }

    /**
     * Process text through the text-to-RDF Python pipeline with real-time status updates.
     * When repository is set, domain-specific NER/REL models for that repo are used.
     */
    public ProcessingResult processTextToRdf(String text, StatusCallback statusCallback, String repository) {
        logger.info("=== STARTING TEXT-TO-RDF PROCESSING ===");
        logger.info("Input text: {}", text.substring(0, Math.min(100, text.length())));
        logger.info("Text length: {} characters", text.length());
        logger.info("Repository/domain: {}", repository);
        
        try {
            logger.info("Step 1: Setting up output directory structure");
            Path outputDir = ensureDirectory(generatedRdfDir);
            logger.info("Using generated RDF directory: {}", outputDir.toAbsolutePath());
            
            logger.info("Step 2: Preparing input text file");
            Path tempFile = createTempFile("knowledge_chunk_", ".txt");
            Files.write(tempFile, text.getBytes("UTF-8"));
            logger.info("Created temporary input file: {} with {} characters", tempFile, text.length());
            
            logger.info("Step 3: Setting up output file path");
            // Create output file path
            String outputFileName = "rdf_output_" + System.currentTimeMillis() + ".ttl";
            Path outputFile = outputDir.resolve(outputFileName);
            logger.info("Output RDF file will be: {}", outputFile);
            
            logger.info("Step 4: Loading Python script from classpath");
            // Load the Python script from the classpath
            Resource scriptResource = new ClassPathResource(TEXT_TO_RDF_SCRIPT_PATH);
            if (!scriptResource.exists()) {
                logger.error("Python script not found in classpath: {}", TEXT_TO_RDF_SCRIPT_PATH);
                throw new RuntimeException("Python script not found in classpath: " + TEXT_TO_RDF_SCRIPT_PATH);
            }
            
            // Create a temporary file for the script to ensure it's executable
            Path tempScriptFile = createTempFile("text_to_rdf_processor_", ".py");
            try (InputStream in = scriptResource.getInputStream()) {
                Files.copy(in, tempScriptFile, StandardCopyOption.REPLACE_EXISTING);
            }
            logger.info("Python script copied to temporary file: {}", tempScriptFile);

            String domain = resolveDomain(repository);
            String nerModelPath = null;
            String relModelPath = null;
            if (domain != null) {
                domainModelService.ensureDomainModels(domain);
                nerModelPath = domainModelService.getNerModelPath(domain).toAbsolutePath().toString();
                relModelPath = domainModelService.getRelModelPath(domain).toAbsolutePath().toString();
                logger.info("Using domain models for '{}': ner={}, rel={}", domain, nerModelPath, relModelPath);
            } else {
                logger.warn("No repository/domain available; domain NER/REL models will not be used");
            }
            
            logger.info("Step 5: Building Python command");
            File processWorkingDir = resolveWorkingDir();
            List<String> command = new ArrayList<>();
            Path shellScriptPath = resolveRunPythonScript(processWorkingDir);
            if (Files.exists(shellScriptPath)) {
                command.add("/bin/bash");
                command.add(shellScriptPath.toString());
                command.add(tempScriptFile.toAbsolutePath().toString());
                command.add(text);
                command.add(outputFile.toString());
            } else {
                command.add("conda");
                command.add("run");
                command.add("-n");
                command.add("lemp");
                command.add("python");
                command.add(tempScriptFile.toAbsolutePath().toString());
                command.add(text);
                command.add(outputFile.toString());
            }
            if (nerModelPath != null && relModelPath != null) {
                command.add(nerModelPath);
                command.add(relModelPath);
            }
            ProcessBuilder processBuilder = new ProcessBuilder(command);
            
            processBuilder.directory(processWorkingDir);
            
            // Redirect error stream to output stream
            processBuilder.redirectErrorStream(true);
            
            logger.info("Step 6: Executing Python script");
            logger.info("Command: {}", String.join(" ", processBuilder.command()));
            logger.info("Working directory: {}", processWorkingDir.getAbsolutePath());
            
            // Start the process
            Process process = processBuilder.start();
            logger.info("Python process started with PID: {}", process.pid());
            
            // Read output with real-time status updates
            logger.info("Step 7: Opening Python output stream");
            StringBuilder output = new StringBuilder();
            int lineCount = 0;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    lineCount++;
                    output.append(line).append("\n");
                    logger.debug("Python output line {}: {}", lineCount, line);
                    
                    // Check for status updates from Python script
                    if (statusCallback != null && line.startsWith("STATUS: ")) {
                        String statusMessage = line.substring(8); // Remove "STATUS: " prefix
                        logger.info("=== STATUS UPDATE RECEIVED: {} ===", statusMessage);
                        logger.info("Calling status callback with step: '{}'", statusMessage);
                        logger.info("Current output length: {}", output.length());
                        statusCallback.updateStatus(statusMessage, output.toString());
                        logger.info("Status callback completed");
                    } else if (statusCallback != null) {
                        logger.debug("Python output line (no STATUS prefix): {}", line);
                    } else {
                        logger.debug("No status callback available for line: {}", line);
                    }
                }
            }
            logger.info("Finished reading Python output. Total lines: {}", lineCount);
            
            // Wait for process to complete
            logger.info("Step 8: Waiting for Python process to complete (timeout: {} seconds)", TIMEOUT_SECONDS);
            boolean finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            
            if (!finished) {
                logger.error("Python process timed out after {} seconds, forcing termination", TIMEOUT_SECONDS);
                process.destroyForcibly();
                throw new RuntimeException("Python process timed out after " + TIMEOUT_SECONDS + " seconds");
            }
            
            int exitCode = process.exitValue();
            logger.info("Python process completed with exit code: {}", exitCode);
            
            if (exitCode != 0) {
                logger.error("Python process failed with exit code: {}", exitCode);
                logger.error("Python output: {}", output.toString());
                throw new RuntimeException("Python process failed with exit code: " + exitCode + "\nOutput: " + output.toString());
            }
            
            // Parse the JSON result
            String jsonOutput = output.toString();
            logger.info("Step 9: Python script completed successfully");
            logger.debug("Full Python output: {}", jsonOutput);
            
            // Check if output file was created
            logger.info("Step 10: Verifying RDF output file creation");
            if (!Files.exists(outputFile)) {
                logger.error("RDF output file was not created: {}", outputFile);
                throw new RuntimeException("RDF output file was not created: " + outputFile);
            }
            logger.info("RDF output file created successfully: {}", outputFile);
            
            // Read the RDF content
            logger.info("Step 11: Reading RDF content from file");
            String rdfContent = Files.readString(outputFile);
            logger.info("RDF content read successfully. Size: {} characters", rdfContent.length());
            
            // Clean up temporary file
            logger.info("Step 12: Cleaning up temporary files");
            Files.deleteIfExists(tempFile);
            Files.deleteIfExists(tempScriptFile);
            logger.info("Temporary files cleaned up: {}, {}", tempFile, tempScriptFile);
            
            logger.info("=== TEXT-TO-RDF PROCESSING COMPLETED SUCCESSFULLY ===");
            return new ProcessingResult(true, rdfContent, outputFile.toString(), jsonOutput);
            
        } catch (Exception e) {
            logger.error("=== TEXT-TO-RDF PROCESSING FAILED ===");
            logger.error("Error processing text to RDF: {}", e.getMessage(), e);
            logger.error("Exception type: {}", e.getClass().getSimpleName());
            logger.error("Stack trace:", e);
            return new ProcessingResult(false, null, null, "Error: " + e.getMessage());
        }
    }
    
    /**
     * Process text through the RDF-to-BERT Python pipeline
     */
    public ProcessingResult processRdfToBert(String rdfContent) {
        logger.info("Processing RDF to BERT: {}", rdfContent.substring(0, Math.min(100, rdfContent.length())));
        
        try {
            Path outputDir = ensureDirectory(generatedRdfDir);
            
            // Create temporary file for RDF content
            Path tempFile = createTempFile("rdf_input_", ".ttl");
            Files.write(tempFile, rdfContent.getBytes("UTF-8"));
            
            // Create output file path
            String outputFileName = "bert_output_" + System.currentTimeMillis() + ".json";
            Path outputFile = outputDir.resolve(outputFileName);
            
            // Load the Python script from the classpath
            Resource scriptResource = new ClassPathResource(RDF_TO_BERT_SCRIPT_PATH);
            if (!scriptResource.exists()) {
                throw new RuntimeException("RDF-to-BERT Python script not found in classpath: " + RDF_TO_BERT_SCRIPT_PATH);
            }
            
            // Create a temporary file for the script to ensure it's executable
            Path tempScriptFile = createTempFile("rdf_to_bert_processor_", ".py");
            try (InputStream in = scriptResource.getInputStream()) {
                Files.copy(in, tempScriptFile, StandardCopyOption.REPLACE_EXISTING);
            }
            
            // Prepare command with conda environment
            ProcessBuilder processBuilder = new ProcessBuilder(
                "conda", "run", "-n", "lemp", "python", 
                tempScriptFile.toString(),
                tempFile.toString(),
                outputFile.toString()
            );
            
            processBuilder.directory(resolveWorkingDir());
            
            // Redirect error stream to output stream
            processBuilder.redirectErrorStream(true);
            
            logger.info("Executing RDF-to-BERT Python script: {}", String.join(" ", processBuilder.command()));
            
            // Start the process
            Process process = processBuilder.start();
            
            // Read output
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                    logger.debug("Python output: {}", line);
                }
            }
            
            // Wait for process to complete
            boolean finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            
            if (!finished) {
                process.destroyForcibly();
                throw new RuntimeException("Python process timed out after " + TIMEOUT_SECONDS + " seconds");
            }
            
            int exitCode = process.exitValue();
            if (exitCode != 0) {
                throw new RuntimeException("Python process failed with exit code: " + exitCode + "\nOutput: " + output.toString());
            }
            
            // Parse the JSON result
            String jsonOutput = output.toString();
            logger.info("RDF-to-BERT Python script completed successfully");
            logger.debug("Python output: {}", jsonOutput);
            
            // Check if output file was created
            if (!Files.exists(outputFile)) {
                throw new RuntimeException("BERT output file was not created: " + outputFile);
            }
            
            // Read the BERT content
            String bertContent = Files.readString(outputFile);
            
            // Clean up temporary file
            Files.deleteIfExists(tempFile);
            Files.deleteIfExists(tempScriptFile);
            
            return new ProcessingResult(true, bertContent, outputFile.toString(), jsonOutput);
            
        } catch (Exception e) {
            logger.error("Error processing RDF to BERT: {}", e.getMessage(), e);
            return new ProcessingResult(false, null, null, "Error: " + e.getMessage());
        }
    }
    
    /**
     * Check if Python environment is properly set up
     */
    public boolean checkPythonEnvironment() {
        try {
            // First check if conda is available
            ProcessBuilder condaBuilder = new ProcessBuilder("conda", "--version");
            Process condaProcess = condaBuilder.start();
            
            boolean condaFinished = condaProcess.waitFor(5, TimeUnit.SECONDS);
            if (!condaFinished) {
                condaProcess.destroyForcibly();
                logger.error("Conda is not available or not responding");
                return false;
            }
            
            int condaExitCode = condaProcess.exitValue();
            if (condaExitCode != 0) {
                logger.error("Conda is not properly installed");
                return false;
            }
            
            // Check if lemp environment exists
            ProcessBuilder envBuilder = new ProcessBuilder("conda", "env", "list");
            Process envProcess = envBuilder.start();
            
            boolean envFinished = envProcess.waitFor(5, TimeUnit.SECONDS);
            if (!envFinished) {
                envProcess.destroyForcibly();
                logger.error("Cannot check conda environments");
                return false;
            }
            
            // Read output to check if lemp environment exists
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(envProcess.getInputStream()))) {
                String line;
                boolean lempExists = false;
                while ((line = reader.readLine()) != null) {
                    if (line.contains("lemp")) {
                        lempExists = true;
                        break;
                    }
                }
                
                if (!lempExists) {
                    logger.error("LEMP conda environment does not exist. Please run ./install_python_deps.sh");
                    return false;
                }
            }
            
            // Test Python execution in lemp environment
            ProcessBuilder pythonBuilder = new ProcessBuilder("conda", "run", "-n", "lemp", "python", "--version");
            Process pythonProcess = pythonBuilder.start();
            
            boolean pythonFinished = pythonProcess.waitFor(10, TimeUnit.SECONDS);
            if (!pythonFinished) {
                pythonProcess.destroyForcibly();
                logger.error("Python in lemp environment is not responding");
                return false;
            }
            
            int pythonExitCode = pythonProcess.exitValue();
            return pythonExitCode == 0;
            
        } catch (Exception e) {
            logger.error("Error checking Python environment: {}", e.getMessage());
            return false;
        }
    }
    
    private String resolveDomain(String repository) {
        if (repository != null && !repository.isBlank()) {
            return repository.trim();
        }
        try {
            String current = graphService.getCurrentRepository();
            if (current != null && !current.isBlank()) {
                logger.info("No chunk repository set; falling back to current AllegroGraph repository '{}'", current);
                return current.trim();
            }
        } catch (Exception e) {
            logger.warn("Could not resolve current repository for domain models: {}", e.getMessage());
        }
        return null;
    }

    private Path ensureDirectory(Path directory) throws IOException {
        if (!Files.exists(directory)) {
            Files.createDirectories(directory);
            logger.info("Created directory: {}", directory.toAbsolutePath());
        }
        return directory;
    }

    private Path createTempFile(String prefix, String suffix) throws IOException {
        Path directory = ensureDirectory(tempDir);
        return Files.createTempFile(directory, prefix, suffix);
    }

    private File resolveWorkingDir() {
        File configured = workingDir.toFile();
        if (configured.exists()) {
            return configured;
        }
        // Fall back to discovering a directory that contains notebook/
        File candidate = new File(".");
        File notebookDir = new File(candidate, "notebook");
        if (!notebookDir.exists()) {
            File parentDir = candidate.getParentFile();
            if (parentDir != null) {
                if (new File(parentDir, "notebook").exists()) {
                    return parentDir;
                }
                File grandParentDir = parentDir.getParentFile();
                if (grandParentDir != null && new File(grandParentDir, "notebook").exists()) {
                    return grandParentDir;
                }
            }
        }
        return candidate;
    }

    private Path resolveRunPythonScript(File processWorkingDir) {
        Path configured = Paths.get(runPythonScript);
        if (configured.isAbsolute() && Files.exists(configured)) {
            return configured;
        }
        Path fromWorkingDir = processWorkingDir.toPath().resolve(runPythonScript);
        if (Files.exists(fromWorkingDir)) {
            return fromWorkingDir;
        }
        Path fromUserDir = Paths.get(System.getProperty("user.dir")).resolve(runPythonScript);
        if (Files.exists(fromUserDir)) {
            return fromUserDir;
        }
        return fromWorkingDir;
    }

    /**
     * Get RDF content from a file path
     */
    public String getRdfContent(String filePath) {
        try {
            Path path = Paths.get(filePath);
            if (!Files.exists(path)) {
                throw new RuntimeException("RDF file not found: " + filePath);
            }
            return Files.readString(path);
        } catch (Exception e) {
            logger.error("Error reading RDF content from file: {}", e.getMessage());
            throw new RuntimeException("Error reading RDF content: " + e.getMessage());
        }
    }

    /**
     * Extract concept/relation/triple counts from Python stdout (JSON result and/or STATUS lines).
     */
    public ProcessingStats extractProcessingStats(String pythonOutput) {
        if (pythonOutput == null || pythonOutput.isBlank()) {
            return ProcessingStats.empty();
        }

        // Prefer STATUS lines (always emitted); fall back to the final JSON payload.
        ProcessingStats fromStatus = extractStatsFromStatusLines(pythonOutput);
        if (!fromStatus.isEmpty()) {
            return fromStatus;
        }
        return extractStatsFromJson(pythonOutput);
    }

    private ProcessingStats extractStatsFromJson(String pythonOutput) {
        ObjectMapper mapper = new ObjectMapper();
        int searchFrom = pythonOutput.length();
        while (searchFrom > 0) {
            int brace = pythonOutput.lastIndexOf('{', searchFrom - 1);
            if (brace < 0) {
                break;
            }
            String candidate = pythonOutput.substring(brace).trim();
            try {
                JsonNode root = mapper.readTree(candidate);
                if (root != null && (root.has("entities") || root.has("relations") || root.has("triple_count"))) {
                    int concepts = root.has("entities") && root.get("entities").isArray()
                            ? root.get("entities").size() : 0;
                    int relations = root.has("relations") && root.get("relations").isArray()
                            ? root.get("relations").size() : 0;
                    int triples = root.has("triple_count") ? root.get("triple_count").asInt(0) : 0;
                    return new ProcessingStats(concepts, relations, triples);
                }
            } catch (Exception ignored) {
                // keep scanning earlier '{' candidates
            }
            searchFrom = brace;
        }
        return ProcessingStats.empty();
    }

    private ProcessingStats extractStatsFromStatusLines(String pythonOutput) {
        Integer concepts = matchInt(pythonOutput, Pattern.compile("Found\\s+(\\d+)\\s+entities", Pattern.CASE_INSENSITIVE));
        Integer relations = matchInt(pythonOutput, Pattern.compile("Found\\s+(\\d+)\\s+relations", Pattern.CASE_INSENSITIVE));
        Integer triples = matchInt(pythonOutput, Pattern.compile("RDF triple count:\\s*(\\d+)", Pattern.CASE_INSENSITIVE));
        if (concepts == null && relations == null && triples == null) {
            return ProcessingStats.empty();
        }
        return new ProcessingStats(
                concepts != null ? concepts : 0,
                relations != null ? relations : 0,
                triples != null ? triples : 0
        );
    }

    private Integer matchInt(String text, Pattern pattern) {
        Matcher matcher = pattern.matcher(text);
        Integer last = null;
        while (matcher.find()) {
            last = Integer.parseInt(matcher.group(1));
        }
        return last;
    }

    /**
     * Result class for Python processing operations
     */
    public static class ProcessingResult {
        private final boolean success;
        private final String content;
        private final String outputFile;
        private final String message;
        
        public ProcessingResult(boolean success, String content, String outputFile, String message) {
            this.success = success;
            this.content = content;
            this.outputFile = outputFile;
            this.message = message;
        }
        
        public boolean isSuccess() {
            return success;
        }
        
        public String getContent() {
            return content;
        }
        
        public String getRdfContent() {
            return content; // Alias for backward compatibility
        }
        
        public String getOutputFile() {
            return outputFile;
        }
        
        public String getMessage() {
            return message;
        }
    }

    public static class ProcessingStats {
        private final int conceptCount;
        private final int relationCount;
        private final int tripleCount;

        public ProcessingStats(int conceptCount, int relationCount, int tripleCount) {
            this.conceptCount = conceptCount;
            this.relationCount = relationCount;
            this.tripleCount = tripleCount;
        }

        public static ProcessingStats empty() {
            return new ProcessingStats(0, 0, 0);
        }

        public boolean isEmpty() {
            return conceptCount == 0 && relationCount == 0 && tripleCount == 0;
        }

        public int getConceptCount() {
            return conceptCount;
        }

        public int getRelationCount() {
            return relationCount;
        }

        public int getTripleCount() {
            return tripleCount;
        }
    }
}
