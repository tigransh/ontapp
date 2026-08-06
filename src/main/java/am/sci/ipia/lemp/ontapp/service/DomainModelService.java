package am.sci.ipia.lemp.ontapp.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Manages per-repository (domain) NER/REL model directories.
 * On repository creation, initializes fresh base-BERT models with no prior domain knowledge.
 */
@Service
public class DomainModelService {

    private static final Logger logger = LoggerFactory.getLogger(DomainModelService.class);
    private static final String INIT_SCRIPT = "python/init_domain_models.py";
    private static final int INIT_TIMEOUT_MINUTES = 30;
    /** Labels that indicate a chess-seeded checkpoint, not a fresh base-BERT domain model. */
    private static final Set<String> CHESS_LABEL_MARKERS = Set.of(
            "b-piece", "i-piece", "b-movetype", "i-movetype", "b-action", "i-action",
            "captures", "moves", "attacks", "defends"
    );

    private final Path domainsRoot;
    private final Path workingDir;
    private final Path tempDir;
    private final String baseModel;
    private final String nerLabels;
    private final String relLabels;
    private final String condaPythonPath;

    public DomainModelService(
            @Value("${lemp.paths.working-dir:../..}") String workingDir,
            @Value("${lemp.paths.temp:webapp/ontapp/temp}") String tempDir,
            @Value("${model.domains-root:models/domains}") String domainsRoot,
            @Value("${model.base:bert-base-uncased}") String baseModel,
            @Value("${model.ner.labels:O,B-Entity,I-Entity}") String nerLabels,
            @Value("${model.rel.labels:no_relation,related}") String relLabels,
            @Value("${model.conda-python:${user.home}/miniconda3/envs/lemp/bin/python}") String condaPythonPath) {
        this.workingDir = Paths.get(workingDir).toAbsolutePath().normalize();
        this.tempDir = resolveAgainstWorkingDir(tempDir);
        this.domainsRoot = resolveAgainstWorkingDir(domainsRoot);
        this.baseModel = baseModel;
        this.nerLabels = nerLabels;
        this.relLabels = relLabels;
        this.condaPythonPath = condaPythonPath;
        logger.info("Domain model root: {}", this.domainsRoot);
        logger.info("Fresh domain models will be initialized from base model '{}'", this.baseModel);
    }

    public Path getDomainsRoot() {
        return domainsRoot;
    }

    public Path getDomainRoot(String repository) {
        String safeName = sanitizeRepositoryName(repository);
        return domainsRoot.resolve(safeName);
    }

    public Path getNerModelPath(String repository) {
        return getDomainRoot(repository).resolve("ner");
    }

    public Path getRelModelPath(String repository) {
        return getDomainRoot(repository).resolve("rel");
    }

    public Path getNerBaselinePath(String repository) {
        return getDomainRoot(repository).resolve("ner-baseline");
    }

    public Path getRelBaselinePath(String repository) {
        return getDomainRoot(repository).resolve("rel-baseline");
    }

    @FunctionalInterface
    public interface StepCallback {
        void onStep(String step);
    }

    /**
     * Ensure domain model folders exist for the repository.
     * Initializes fresh base-BERT NER/REL models when missing or when existing
     * checkpoints look like chess/legacy seeds.
     */
    public boolean ensureDomainModels(String repository) {
        return ensureDomainModels(repository, null);
    }

    public boolean ensureDomainModels(String repository, StepCallback stepCallback) {
        if (repository == null || repository.isBlank()) {
            logger.warn("Cannot ensure domain models: repository name is empty");
            return false;
        }

        String safeName = sanitizeRepositoryName(repository);
        if (!safeName.equals(repository)) {
            logger.info("Sanitized repository name '{}' -> '{}'", repository, safeName);
        }

        Path domainRoot = getDomainRoot(safeName);
        Path nerPath = getNerModelPath(safeName);
        Path relPath = getRelModelPath(safeName);
        Path nerBaselinePath = getNerBaselinePath(safeName);
        Path relBaselinePath = getRelBaselinePath(safeName);

        try {
            Files.createDirectories(domainRoot);

            boolean nerReady = Files.isDirectory(nerPath) && !isDirectoryEmpty(nerPath);
            boolean relReady = Files.isDirectory(relPath) && !isDirectoryEmpty(relPath);
            boolean chessSeeded = (nerReady && looksLikeChessSeed(nerPath))
                    || (relReady && looksLikeChessSeed(relPath));

            if (nerReady && relReady && !chessSeeded) {
                notifyStep(stepCallback, "Domain models already present for '" + safeName + "'");
                ensureBaselineSnapshot(nerPath, nerBaselinePath, "NER", safeName);
                ensureBaselineSnapshot(relPath, relBaselinePath, "REL", safeName);
                logger.debug("Domain models already present for '{}': {}", safeName, domainRoot);
                return true;
            }

            if (chessSeeded) {
                notifyStep(stepCallback,
                        "Replacing chess-seeded domain models with fresh base-BERT checkpoints...");
                logger.warn("Replacing chess-seeded domain models for '{}' under {}", safeName, domainRoot);
            }

            return provisionFreshDomainModels(safeName, stepCallback);
        } catch (Exception e) {
            notifyStep(stepCallback, "Error initializing models: " + e.getMessage());
            logger.error("Failed to ensure domain models for '{}': {}", safeName, e.getMessage(), e);
            return false;
        }
    }

    /**
     * Always initialize brand-new base-BERT NER/REL models for a repository.
     * Used when creating a new AllegroGraph repository.
     */
    public boolean provisionFreshDomainModels(String repository) {
        return provisionFreshDomainModels(repository, null);
    }

    public boolean provisionFreshDomainModels(String repository, StepCallback stepCallback) {
        if (repository == null || repository.isBlank()) {
            logger.warn("Cannot provision domain models: repository name is empty");
            return false;
        }

        String safeName = sanitizeRepositoryName(repository);
        Path domainRoot = getDomainRoot(safeName);
        Path nerPath = getNerModelPath(safeName);
        Path relPath = getRelModelPath(safeName);
        Path nerBaselinePath = getNerBaselinePath(safeName);
        Path relBaselinePath = getRelBaselinePath(safeName);

        try {
            Files.createDirectories(domainRoot);
            notifyStep(stepCallback, "Preparing fresh base-BERT models from '" + baseModel + "'...");
            logger.info("Provisioning fresh NER/REL models for domain '{}' from '{}'", safeName, baseModel);
            boolean initialized = initializeFreshModels(
                    nerPath, relPath, nerBaselinePath, relBaselinePath, stepCallback);
            if (initialized) {
                notifyStep(stepCallback, "Fresh NER/REL models saved under " + domainRoot);
                logger.info("Fresh domain models ready for repository '{}' at {}", safeName, domainRoot);
                return true;
            }

            notifyStep(stepCallback, "Failed to initialize fresh domain models");
            logger.warn("Failed to initialize fresh domain models for '{}'", safeName);
            return false;
        } catch (Exception e) {
            notifyStep(stepCallback, "Error initializing models: " + e.getMessage());
            logger.error("Failed to provision domain models for '{}': {}", safeName, e.getMessage(), e);
            return false;
        }
    }

    private void notifyStep(StepCallback stepCallback, String step) {
        if (stepCallback != null && step != null) {
            stepCallback.onStep(step);
        }
    }

    public boolean hasDomainModels(String repository) {
        if (repository == null || repository.isBlank()) {
            return false;
        }
        Path nerPath = getNerModelPath(repository);
        Path relPath = getRelModelPath(repository);
        return Files.isDirectory(nerPath) && Files.isDirectory(relPath)
                && !isDirectoryEmpty(nerPath) && !isDirectoryEmpty(relPath)
                && !looksLikeChessSeed(nerPath) && !looksLikeChessSeed(relPath);
    }

    public Map<String, Object> getDomainModelStatus(String repository) {
        Map<String, Object> status = new HashMap<>();
        status.put("repository", repository);
        status.put("baseModel", baseModel);

        if (repository == null || repository.isBlank()) {
            status.put("ready", false);
            status.put("error", "Repository name is empty");
            return status;
        }

        Path domainRoot = getDomainRoot(repository);
        Path nerPath = getNerModelPath(repository);
        Path relPath = getRelModelPath(repository);
        boolean nerExists = Files.isDirectory(nerPath) && !isDirectoryEmpty(nerPath);
        boolean relExists = Files.isDirectory(relPath) && !isDirectoryEmpty(relPath);
        boolean chessSeeded = (nerExists && looksLikeChessSeed(nerPath))
                || (relExists && looksLikeChessSeed(relPath));

        status.put("domainRoot", domainRoot.toAbsolutePath().toString());
        status.put("nerPath", nerPath.toAbsolutePath().toString());
        status.put("relPath", relPath.toAbsolutePath().toString());
        status.put("nerBaselinePath", getNerBaselinePath(repository).toAbsolutePath().toString());
        status.put("relBaselinePath", getRelBaselinePath(repository).toAbsolutePath().toString());
        status.put("nerExists", nerExists);
        status.put("relExists", relExists);
        status.put("ready", hasDomainModels(repository));
        status.put("seededFromChess", chessSeeded);
        status.put("freshCheckpoint",
                nerExists && relExists
                        && isFreshDomainCheckpoint(nerPath)
                        && isFreshDomainCheckpoint(relPath));
        return status;
    }

    private boolean initializeFreshModels(Path nerPath, Path relPath,
                                          Path nerBaselinePath, Path relBaselinePath,
                                          StepCallback stepCallback) throws Exception {
        Path scriptFile = materializeInitScript();
        Files.createDirectories(tempDir);

        if (Files.exists(nerPath)) {
            deleteRecursively(nerPath);
        }
        if (Files.exists(relPath)) {
            deleteRecursively(relPath);
        }
        if (Files.exists(nerBaselinePath)) {
            deleteRecursively(nerBaselinePath);
        }
        if (Files.exists(relBaselinePath)) {
            deleteRecursively(relBaselinePath);
        }

        ProcessBuilder processBuilder = buildInitProcess(
                scriptFile,
                nerPath,
                relPath,
                nerBaselinePath,
                relBaselinePath
        );
        processBuilder.directory(workingDir.toFile());
        processBuilder.redirectErrorStream(true);
        processBuilder.environment().put("LEMP_BASE_MODEL", baseModel);
        processBuilder.environment().put("LEMP_NER_LABELS", nerLabels);
        processBuilder.environment().put("LEMP_REL_LABELS", relLabels);

        logger.info("Running domain model init: {}", String.join(" ", processBuilder.command()));
        notifyStep(stepCallback, "Downloading/loading base model and writing domain checkpoints...");
        Process process = processBuilder.start();

        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append('\n');
                logger.info("[init-domain-models] {}", line);
                if (line.startsWith("STATUS: ")) {
                    notifyStep(stepCallback, line.substring(8).trim());
                }
            }
        }

        boolean finished = process.waitFor(INIT_TIMEOUT_MINUTES, TimeUnit.MINUTES);
        if (!finished) {
            process.destroyForcibly();
            throw new IllegalStateException("Domain model initialization timed out after "
                    + INIT_TIMEOUT_MINUTES + " minutes");
        }

        int exitCode = process.exitValue();
        if (exitCode != 0) {
            throw new IllegalStateException("Domain model initialization failed with exit code "
                    + exitCode + ": " + output);
        }

        return Files.isDirectory(nerPath) && !isDirectoryEmpty(nerPath)
                && Files.isDirectory(relPath) && !isDirectoryEmpty(relPath)
                && !looksLikeChessSeed(nerPath)
                && !looksLikeChessSeed(relPath);
    }

    /**
     * Fresh init markers (domain_init.json from base BERT). Fine-tuned models may keep these.
     */
    private boolean isFreshDomainCheckpoint(Path modelPath) {
        if (!Files.isDirectory(modelPath) || isDirectoryEmpty(modelPath) || looksLikeChessSeed(modelPath)) {
            return false;
        }
        Path initMeta = modelPath.resolve("domain_init.json");
        if (!Files.isRegularFile(initMeta)) {
            return false;
        }
        try {
            String json = Files.readString(initMeta).toLowerCase(Locale.ROOT);
            if (json.contains("\"domain_seed\": true") || json.contains("\"domain_seed\":true")) {
                return false;
            }
            return json.contains(baseModel.toLowerCase(Locale.ROOT));
        } catch (IOException e) {
            logger.warn("Could not read {}: {}", initMeta, e.getMessage());
            return false;
        }
    }

    private boolean looksLikeChessSeed(Path modelPath) {
        Path config = modelPath.resolve("config.json");
        if (!Files.isRegularFile(config)) {
            return false;
        }
        try {
            String cfg = Files.readString(config).toLowerCase(Locale.ROOT);
            for (String marker : CHESS_LABEL_MARKERS) {
                if (cfg.contains("\"" + marker + "\"")) {
                    return true;
                }
            }
            return false;
        } catch (IOException e) {
            logger.warn("Could not inspect model config at {}: {}", config, e.getMessage());
            return false;
        }
    }

    private void ensureBaselineSnapshot(Path modelPath, Path baselinePath, String label, String repository)
            throws IOException {
        if (Files.isDirectory(baselinePath) && !isDirectoryEmpty(baselinePath)
                && !looksLikeChessSeed(baselinePath)) {
            return;
        }
        if (!Files.isDirectory(modelPath) || isDirectoryEmpty(modelPath)) {
            return;
        }
        if (Files.exists(baselinePath)) {
            deleteRecursively(baselinePath);
        }
        copyDirectory(modelPath, baselinePath);
        logger.info("Created {} baseline snapshot for '{}': {}", label, repository, baselinePath);
    }

    private Path materializeInitScript() throws IOException {
        Resource scriptResource = new ClassPathResource(INIT_SCRIPT);
        if (!scriptResource.exists()) {
            throw new IllegalStateException("Init script not found in classpath: " + INIT_SCRIPT);
        }
        Files.createDirectories(tempDir);
        Path scriptFile = tempDir.resolve("init_domain_models.py");
        try (InputStream in = scriptResource.getInputStream()) {
            Files.copy(in, scriptFile, StandardCopyOption.REPLACE_EXISTING);
        }
        return scriptFile;
    }

    private ProcessBuilder buildInitProcess(Path scriptFile, Path nerPath, Path relPath,
                                            Path nerBaselinePath, Path relBaselinePath) {
        String script = scriptFile.toAbsolutePath().toString();
        String ner = nerPath.toAbsolutePath().toString();
        String rel = relPath.toAbsolutePath().toString();
        String nerBaseline = nerBaselinePath.toAbsolutePath().toString();
        String relBaseline = relBaselinePath.toAbsolutePath().toString();

        Path configured = Paths.get(condaPythonPath.replace("${user.home}", System.getProperty("user.home")));
        if (Files.isExecutable(configured)) {
            return new ProcessBuilder(configured.toString(), script, ner, rel, nerBaseline, relBaseline, baseModel);
        }
        Path homeConda = Paths.get(System.getProperty("user.home"), "miniconda3", "envs", "lemp", "bin", "python");
        if (Files.isExecutable(homeConda)) {
            return new ProcessBuilder(homeConda.toString(), script, ner, rel, nerBaseline, relBaseline, baseModel);
        }
        Path homeAnaconda = Paths.get(System.getProperty("user.home"), "anaconda3", "envs", "lemp", "bin", "python");
        if (Files.isExecutable(homeAnaconda)) {
            return new ProcessBuilder(homeAnaconda.toString(), script, ner, rel, nerBaseline, relBaseline, baseModel);
        }

        logger.warn("Configured conda python not found ({}), falling back to 'conda run -n lemp'", condaPythonPath);
        return new ProcessBuilder(
                "conda", "run", "-n", "lemp", "python",
                script, ner, rel, nerBaseline, relBaseline, baseModel
        );
    }

    private Path resolveAgainstWorkingDir(String pathValue) {
        Path path = Paths.get(pathValue.replace("${user.home}", System.getProperty("user.home")));
        if (path.isAbsolute()) {
            return path.normalize();
        }
        return workingDir.resolve(path).normalize();
    }

    private String sanitizeRepositoryName(String repository) {
        return repository.trim().replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    private boolean isDirectoryEmpty(Path directory) {
        if (!Files.isDirectory(directory)) {
            return true;
        }
        try (var stream = Files.list(directory)) {
            return stream.findAny().isEmpty();
        } catch (IOException e) {
            return true;
        }
    }

    private void copyDirectory(Path source, Path target) throws IOException {
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Path relative = source.relativize(dir);
                Path destDir = target.resolve(relative);
                Files.createDirectories(destDir);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path relative = source.relativize(file);
                Path destFile = target.resolve(relative);
                Files.copy(file, destFile, StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void deleteRecursively(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        Files.walkFileTree(path, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                if (exc != null) {
                    throw exc;
                }
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
