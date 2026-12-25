package backend;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

@Service
public class SelfHealingService {

    private static final String LEGACY_CONTAINER_NAME = "self-healing-test";
    private static final String LEGACY_HEALTH_URL = "http://localhost:8081/health";
    private static final int MAX_DEPLOYMENT_LOG_CHARACTERS = 19000;

    private final RestTemplate restTemplate;
    private final RecoveryEventRepository eventRepository;
    private final DeploymentRepository deploymentRepository;
    private final String healthHost;
    private final boolean legacyMonitoringEnabled;

    public SelfHealingService(
            RecoveryEventRepository eventRepository,
            DeploymentRepository deploymentRepository,
            @Value("${app.deploy.health-host:127.0.0.1}") String healthHost,
            @Value("${app.monitor.legacy-enabled:true}") boolean legacyMonitoringEnabled) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(2000);
        requestFactory.setReadTimeout(2000);
        this.restTemplate = new RestTemplate(requestFactory);
        this.eventRepository = eventRepository;
        this.deploymentRepository = deploymentRepository;
        this.healthHost = healthHost;
        this.legacyMonitoringEnabled = legacyMonitoringEnabled;
    }

    // Keeps the original Phase 1 sample application monitoring in place.
    @Scheduled(fixedDelay = 10000)
    public void monitorApplication() {
        if (!legacyMonitoringEnabled) {
            return;
        }
        if (isLegacyApplicationHealthy()) {
            System.out.println("MONITOR: Test application is healthy.");
            return;
        }

        System.out.println("ALERT: Test application failed. Starting recovery...");
        saveEvent(
            LEGACY_CONTAINER_NAME,
            "FAILURE",
            "Test application was unavailable.",
            null,
            null);

        try {
            String output = runDocker("restart", LEGACY_CONTAINER_NAME);
            boolean recovered = waitForHealth(LEGACY_HEALTH_URL);
            if (recovered) {
                saveEvent(
                    LEGACY_CONTAINER_NAME,
                    "RECOVERY",
                    "Application restarted and health verified.",
                    null,
                    null);
            } else {
                saveEvent(
                    LEGACY_CONTAINER_NAME,
                    "RECOVERY_FAILED",
                    "Container restarted but application remained unhealthy. " + output,
                    null,
                    null);
            }
        } catch (Exception exception) {
            saveEvent(
                LEGACY_CONTAINER_NAME,
                "RECOVERY_FAILED",
                "Docker restart failed: " + exception.getMessage(),
                null,
                null);
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
        }
    }

    // Each user's running deployments are health-checked and restarted independently.
    @Scheduled(fixedDelay = 10000)
    public void monitorDeployments() {
        List<Deployment> deployments = deploymentRepository.findAllByStatusOrderByCreatedAtAsc("RUNNING");
        for (Deployment deployment : deployments) {
            try {
                monitorDeployment(deployment);
            } catch (Exception exception) {
                System.err.println(
                    "MONITOR ERROR for deployment " + deployment.getId() + ": " + exception.getMessage());
                if (exception instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private void monitorDeployment(Deployment deployment) throws IOException, InterruptedException {
        String healthUrl = "http://" + healthHost + ":" + deployment.getHostPort() + deployment.getHealthPath();
        if (isHealthy(healthUrl)) {
            return;
        }

        Deployment current = deploymentRepository.findById(deployment.getId()).orElse(null);
        if (current == null || !"RUNNING".equals(current.getStatus())) {
            return;
        }

        System.out.println("ALERT: Deployment " + deployment.getName() + " is unhealthy. Restarting container...");
        recordDeploymentEvent(
            deployment,
            "FAILURE",
            deployment.getName() + " health check failed at " + healthUrl + ".");

        try {
            String dockerOutput = runDocker("restart", deployment.getContainerName());
            if (waitForHealth(healthUrl)) {
                recordDeploymentEvent(
                    deployment,
                    "RECOVERY",
                    deployment.getName() + " container restarted and health verified.");
            } else {
                recordDeploymentEvent(
                    deployment,
                    "RECOVERY_FAILED",
                    deployment.getName() + " container restarted but did not become healthy. " + dockerOutput);
            }
        } catch (IOException | InterruptedException exception) {
            recordDeploymentEvent(
                deployment,
                "RECOVERY_FAILED",
                deployment.getName() + " restart failed: " + exception.getMessage());
            throw exception;
        }
    }

    private boolean isLegacyApplicationHealthy() {
        try {
            String response = restTemplate.getForObject(LEGACY_HEALTH_URL, String.class);
            return "Application is healthy".equals(response);
        } catch (Exception exception) {
            return false;
        }
    }

    private boolean isHealthy(String healthUrl) {
        try {
            ResponseEntity<String> response = restTemplate.getForEntity(healthUrl, String.class);
            return response.getStatusCode().is2xxSuccessful();
        } catch (Exception exception) {
            return false;
        }
    }

    private boolean waitForHealth(String healthUrl) throws InterruptedException {
        for (int attempt = 1; attempt <= 5; attempt++) {
            Thread.sleep(2000);
            if (isHealthy(healthUrl)) {
                return true;
            }
        }
        return false;
    }

    private String runDocker(String... arguments) throws IOException, InterruptedException {
        List<String> command = new java.util.ArrayList<>();
        command.add("docker");
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();

        if (!process.waitFor(60, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            process.waitFor();
            throw new IOException("Docker command timed out.");
        }

        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        if (process.exitValue() != 0) {
            throw new IOException(output.isBlank() ? "Docker command failed." : output);
        }
        return output;
    }

    private void recordDeploymentEvent(Deployment deployment, String eventType, String message) {
        saveEvent(
            deployment.getContainerName(),
            eventType,
            message,
            deployment.getId(),
            deployment.getOwnerEmail());

        String logLine = LocalDateTime.now() + " " + eventType + ": " + message + System.lineSeparator();
        String existingLogs = deployment.getLogs() == null ? "" : deployment.getLogs();
        String logs = existingLogs + logLine;
        if (logs.length() > MAX_DEPLOYMENT_LOG_CHARACTERS) {
            logs = "(Earlier log output omitted)" + System.lineSeparator()
                + logs.substring(logs.length() - MAX_DEPLOYMENT_LOG_CHARACTERS);
        }
        deployment.setLogs(logs);
        deploymentRepository.save(deployment);
    }

    private void saveEvent(
            String containerName,
            String eventType,
            String message,
            Long deploymentId,
            String ownerEmail) {
        eventRepository.save(new RecoveryEvent(
            containerName,
            eventType,
            message,
            LocalDateTime.now(),
            deploymentId,
            ownerEmail));
    }
}
