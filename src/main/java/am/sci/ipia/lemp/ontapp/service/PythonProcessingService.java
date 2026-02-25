package am.sci.ipia.lemp.ontapp.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ClassPathResource;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.TimeUnit;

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
    private static final String OUTPUT_DIR = "generated_rdf";
    private static final int TIMEOUT_SECONDS = 300; // 5 minutes timeout
    
    /**
     * Process text through the text-to-RDF Python pipeline
     */
    public ProcessingResult processTextToRdf(String text) {
        return processTextToRdf(text, null);
    }

    /**
     * Process text through the text-to-RDF Python pipeline with real-time status updates
     */
    public ProcessingResult processTextToRdf(String text, StatusCallback statusCallback) {
        logger.info("=== STARTING TEXT-TO-RDF PROCESSING ===");
        logger.info("Input text: {}", text.substring(0, Math.min(100, text.length())));
        logger.info("Text length: {} characters", text.length());
        
        try {
            logger.info("Step 1: Setting up output directory structure");
            // Create output directory if it doesn't exist
            Path outputDir = Paths.get(OUTPUT_DIR);
            if (!Files.exists(outputDir)) {
                Files.createDirectories(outputDir);
                logger.info("Created output directory: {}", outputDir);
            } else {
                logger.info("Output directory already exists: {}", outputDir);
            }
            
            logger.info("Step 2: Preparing input text file");
            // Create temporary file for input text
            Path tempFile = Files.createTempFile("knowledge_chunk_", ".txt");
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
            Path tempScriptFile = Files.createTempFile("text_to_rdf_processor_", ".py");
            try (InputStream in = scriptResource.getInputStream()) {
                Files.copy(in, tempScriptFile, StandardCopyOption.REPLACE_EXISTING);
            }
            logger.info("Python script copied to temporary file: {}", tempScriptFile);
            
            logger.info("Step 5: Building shell script command");
            // Use a simple shell script wrapper instead of direct python execution
            String shellScriptPath = System.getProperty("user.dir") + "/run_python.sh";
            ProcessBuilder processBuilder = new ProcessBuilder(
                "/bin/bash",
                shellScriptPath,
                text,
                outputFile.toString()
            );
            
            // Set working directory to the project root (where notebook folder is)
            // Try to find project root by looking for notebook directory
            File workingDir = new File(".");
            File notebookDir = new File(workingDir, "notebook");
            if (!notebookDir.exists()) {
                // Try going up one level (from webapp/ontapp to project root)
                File parentDir = workingDir.getParentFile();
                if (parentDir != null) {
                    File parentNotebookDir = new File(parentDir, "notebook");
                    if (parentNotebookDir.exists()) {
                        workingDir = parentDir;
                        logger.info("Found notebook directory at parent level, using: {}", workingDir.getAbsolutePath());
                    }
                }
                // Try going up two levels (from webapp/ontapp/target to project root)
                if (parentDir != null) {
                    File grandParentDir = parentDir.getParentFile();
                    if (grandParentDir != null) {
                        File grandParentNotebookDir = new File(grandParentDir, "notebook");
                        if (grandParentNotebookDir.exists()) {
                            workingDir = grandParentDir;
                            logger.info("Found notebook directory at grandparent level, using: {}", workingDir.getAbsolutePath());
                        }
                    }
                }
            } else {
                logger.info("Found notebook directory at current level: {}", notebookDir.getAbsolutePath());
            }
            
            processBuilder.directory(workingDir);
            
            // Redirect error stream to output stream
            processBuilder.redirectErrorStream(true);
            
            logger.info("Step 6: Executing Python script");
            logger.info("Command: {}", String.join(" ", processBuilder.command()));
            logger.info("Working directory: {}", workingDir.getAbsolutePath());
            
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
            // Create output directory if it doesn't exist
            Path outputDir = Paths.get(OUTPUT_DIR);
            if (!Files.exists(outputDir)) {
                Files.createDirectories(outputDir);
            }
            
            // Create temporary file for RDF content
            Path tempFile = Files.createTempFile("rdf_input_", ".ttl");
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
            Path tempScriptFile = Files.createTempFile("rdf_to_bert_processor_", ".py");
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
            
            // Set working directory to the project root (where notebook folder is)
            // Try to find project root by looking for notebook directory
            File workingDir = new File(".");
            File notebookDir = new File(workingDir, "notebook");
            if (!notebookDir.exists()) {
                // Try going up one level (from webapp/ontapp to project root)
                File parentDir = workingDir.getParentFile();
                if (parentDir != null) {
                    File parentNotebookDir = new File(parentDir, "notebook");
                    if (parentNotebookDir.exists()) {
                        workingDir = parentDir;
                    }
                }
                // Try going up two levels (from webapp/ontapp/target to project root)
                if (parentDir != null) {
                    File grandParentDir = parentDir.getParentFile();
                    if (grandParentDir != null) {
                        File grandParentNotebookDir = new File(grandParentDir, "notebook");
                        if (grandParentNotebookDir.exists()) {
                            workingDir = grandParentDir;
                        }
                    }
                }
            }
            processBuilder.directory(workingDir);
            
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
}
