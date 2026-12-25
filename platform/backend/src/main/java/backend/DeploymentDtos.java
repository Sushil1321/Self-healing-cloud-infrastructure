package backend;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class DeploymentDtos {

    private DeploymentDtos() {
    }

    public record DeployRequest(
            @NotBlank
            @Size(max = 50)
            @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_-]{0,49}")
            String name,
            @NotBlank @Size(max = 500) String repositoryUrl,
            @Size(max = 300) String buildContext,
            @Min(1) @Max(65535) int hostPort,
            @Min(1) @Max(65535) int containerPort,
            @Size(max = 200) @Pattern(regexp = "/[A-Za-z0-9._~/-]*") String healthPath) {
    }

    public record DeploymentResponse(
            Long id,
            String name,
            String repositoryUrl,
            String buildContext,
            String status,
            String containerName,
            Integer hostPort,
            Integer containerPort,
            String healthPath,
            String url,
            String logs,
            java.time.LocalDateTime createdAt,
            java.time.LocalDateTime updatedAt) {

        public static DeploymentResponse from(Deployment deployment, String publicBaseUrl) {
            return new DeploymentResponse(
                deployment.getId(),
                deployment.getName(),
                deployment.getRepositoryUrl(),
                deployment.getBuildContext(),
                deployment.getStatus(),
                deployment.getContainerName(),
                deployment.getHostPort(),
                deployment.getContainerPort(),
                deployment.getHealthPath(),
                publicBaseUrl.replaceAll("/+$", "") + ":" + deployment.getHostPort(),
                deployment.getLogs(),
                deployment.getCreatedAt(),
                deployment.getUpdatedAt());
        }
    }
}
