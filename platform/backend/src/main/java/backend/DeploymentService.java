package backend;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DeploymentService {

    private static final int MAX_LOG_CHARACTERS = 19000;

    private final DeploymentRepository deploymentRepository;
    private final Path workspaceRoot;
    private final String publicBaseUrl;
    private final Set<String> allowedDeployers;

    public DeploymentService(
            DeploymentRepository deploymentRepository,
            @Value("${app.deploy.workspace:${java.io.tmpdir}/self-healing-deployments}") String workspace,
            @Value("${app.deploy.public-base-url:http://localhost}") String publicBaseUrl,
            @Value("${app.deploy.allowed-emails:}") String allowedEmails) {
        this.deploymentRepository = deploymentRepository;
        this.workspaceRoot = Path.of(workspace).toAbsolutePath().normalize();
        this.publicBaseUrl = publicBaseUrl;
        this.allowedDeployers = allowedEmails.isBlank()
            ? Set.of()
            : java.util.Arrays.stream(allowedEmails.split(","))
                .map(email -> email.trim().toLowerCase(Locale.ROOT))
                .filter(email -> !email.isBlank())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public DeploymentDtos.DeploymentResponse deploy(
            DeploymentDtos.DeployRequest request,
            String ownerEmail) {
        ensureDeploymentAllowed(ownerEmail);
        String repositoryUrl = validateGitHubRepositoryUrl(request.repositoryUrl());
        String buildContext = normalizeBuildContext(request.buildContext());
        String healthPath = normalizeHealthPath(request.healthPath());
        String id = UUID.randomUUID().toString().replace("-", "");
        String containerName = "self-healing-" + id.substring(0, 16);
        String imageName = "self-healing/" + id.toLowerCase();

        Deployment deployment = deploymentRepository.save(new Deployment(
            request.name().trim(),
            repositoryUrl,
            buildContext,
            containerName,
            imageName,
            request.hostPort(),
            request.containerPort(),
            healthPath,
            ownerEmail));

        Path checkoutDirectory = workspaceRoot.resolve(id).normalize();
        StringBuilder log = new StringBuilder();

        try {
            Files.createDirectories(workspaceRoot);
            runCommand(
                List.of("git", "clone", "--depth", "1", repositoryUrl, checkoutDirectory.toString()),
                workspaceRoot,
                Duration.ofMinutes(2),
                log);

            Path dockerContext = resolveBuildContext(checkoutDirectory, buildContext);
            if (!Files.isRegularFile(dockerContext.resolve("Dockerfile"))) {
                throw new IllegalStateException("The selected build context must contain a Dockerfile.");
            }

            runCommand(
                List.of("docker", "build", "-t", imageName, dockerContext.toString()),
                workspaceRoot,
                Duration.ofMinutes(10),
                log);

            runCommand(
                List.of(
                    "docker", "run", "-d",
                    "--name", containerName,
                    "--restart", "unless-stopped",
                    "-p", request.hostPort() + ":" + request.containerPort(),
                    imageName),
                workspaceRoot,
                Duration.ofMinutes(1),
                log);

            deployment.setStatus("RUNNING");
            deployment.setLogs(limitLog(log.toString()));
            return toResponse(deploymentRepository.save(deployment));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            deployment.setStatus("FAILED");
            deployment.setLogs(limitLog(log + "\nDeployment was interrupted."));
            deploymentRepository.save(deployment);
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Deployment was interrupted");
        } catch (Exception exception) {
            deployment.setStatus("FAILED");
            deployment.setLogs(limitLog(log + "\n" + exception.getMessage()));
            deploymentRepository.save(deployment);
            throw new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "Deployment failed. Check this deployment's logs for details.");
        } finally {
            deleteWorkspace(checkoutDirectory);
        }
    }

    @Transactional(readOnly = true)
    public List<DeploymentDtos.DeploymentResponse> listForOwner(String ownerEmail) {
        return deploymentRepository.findAllByOwnerEmailOrderByCreatedAtDesc(ownerEmail)
            .stream()
            .map(this::toResponse)
            .toList();
    }

    @Transactional
    public DeploymentDtos.DeploymentResponse stop(Long id, String ownerEmail) {
        Deployment deployment = findForOwner(id, ownerEmail);
        if ("STOPPED".equals(deployment.getStatus())) {
            return toResponse(deployment);
        }

        try {
            runCommand(
                List.of("docker", "rm", "--force", deployment.getContainerName()),
                workspaceRoot,
                Duration.ofMinutes(1),
                new StringBuilder());
            deployment.setStatus("STOPPED");
            return toResponse(deploymentRepository.save(deployment));
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not stop the deployment container");
        }
    }

    @Transactional(readOnly = true)
    public DeploymentDtos.DeploymentResponse getForOwner(Long id, String ownerEmail) {
        return toResponse(findForOwner(id, ownerEmail));
    }

    private DeploymentDtos.DeploymentResponse toResponse(Deployment deployment) {
        return DeploymentDtos.DeploymentResponse.from(deployment, publicBaseUrl);
    }

    private void ensureDeploymentAllowed(String ownerEmail) {
        if (!allowedDeployers.isEmpty()
                && !allowedDeployers.contains(ownerEmail.toLowerCase(Locale.ROOT))) {
            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "This account is not allowed to deploy applications.");
        }
    }

    private Deployment findForOwner(Long id, String ownerEmail) {
        return deploymentRepository.findByIdAndOwnerEmail(id, ownerEmail)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Deployment not found"));
    }

    private String validateGitHubRepositoryUrl(String value) {
        try {
            URI uri = URI.create(value.trim());
            String path = uri.getPath() == null ? "" : uri.getPath().replaceAll("/+$", "");
            String[] segments = path.split("/");
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !"github.com".equalsIgnoreCase(uri.getHost())
                    || uri.getUserInfo() != null
                    || uri.getQuery() != null
                    || uri.getFragment() != null
                    || segments.length != 3
                    || segments[1].isBlank()
                    || segments[2].isBlank()) {
                throw new IllegalArgumentException();
            }

            String repositoryPath = path.endsWith(".git") ? path : path + ".git";
            return "https://github.com" + repositoryPath;
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Use a public GitHub repository URL such as https://github.com/owner/repository");
        }
    }

    private String normalizeBuildContext(String value) {
        if (value == null || value.isBlank()) {
            return ".";
        }

        String normalized = value.trim().replace('\\', '/');
        Path relativePath;
        try {
            relativePath = Path.of(normalized);
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Docker build context path");
        }

        if (relativePath.isAbsolute() || relativePath.normalize().startsWith("..")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Build context must stay inside the repository");
        }
        return relativePath.normalize().toString();
    }

    private Path resolveBuildContext(Path checkoutDirectory, String buildContext) {
        Path root = checkoutDirectory.toAbsolutePath().normalize();
        Path context = root.resolve(buildContext).normalize();
        if (!context.startsWith(root) || !Files.isDirectory(context)) {
            throw new IllegalStateException("The selected build context directory was not found in the repository.");
        }
        return context;
    }

    private String normalizeHealthPath(String value) {
        if (value == null || value.isBlank()) {
            return "/health";
        }
        String path = value.trim();
        if (!path.matches("/[A-Za-z0-9._~/-]*")) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Health path must start with / and contain only URL path characters");
        }
        return path;
    }

    private void runCommand(
            List<String> command,
            Path workingDirectory,
            Duration timeout,
            StringBuilder deploymentLog) throws IOException, InterruptedException {
        Path outputFile = Files.createTempFile(workspaceRoot, "command-", ".log");
        try {
            Process process = new ProcessBuilder(new ArrayList<>(command))
                .directory(workingDirectory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(outputFile.toFile())
                .start();

            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                process.waitFor();
                throw new IllegalStateException("Command timed out: " + command.get(0));
            }

            String output = Files.readString(outputFile);
            if (!output.isBlank()) {
                deploymentLog.append(output).append(System.lineSeparator());
            }
            if (process.exitValue() != 0) {
                throw new IllegalStateException(
                    command.get(0) + " exited with code " + process.exitValue() + ": " + output);
            }
        } finally {
            Files.deleteIfExists(outputFile);
        }
    }

    private String limitLog(String log) {
        if (log.length() <= MAX_LOG_CHARACTERS) {
            return log;
        }
        return "(Earlier log output omitted)\n" + log.substring(log.length() - MAX_LOG_CHARACTERS);
    }

    private void deleteWorkspace(Path path) {
        Path normalized = path.toAbsolutePath().normalize();
        if (!normalized.startsWith(workspaceRoot) || normalized.equals(workspaceRoot)) {
            return;
        }
        try (var paths = Files.walk(normalized)) {
            paths.sorted(Comparator.reverseOrder()).forEach(item -> {
                try {
                    Files.deleteIfExists(item);
                } catch (IOException ignored) {
                    // A temporary checkout can be removed manually if Windows still has a file open.
                }
            });
        } catch (IOException ignored) {
            // Deployment and its recorded logs are retained if temporary cleanup fails.
        }
    }
}
