package backend;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "deployments")
public class Deployment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(nullable = false, length = 500)
    private String repositoryUrl;

    @Column(nullable = false, length = 300)
    private String buildContext;

    @Column(nullable = false, unique = true, length = 80)
    private String containerName;

    @Column(nullable = false, length = 100)
    private String imageName;

    @Column(nullable = false)
    private Integer hostPort;

    @Column(nullable = false)
    private Integer containerPort;

    @Column(length = 200)
    private String healthPath;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(nullable = false, length = 255)
    private String ownerEmail;

    @Column(length = 20000)
    private String logs;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    public Deployment() {
    }

    public Deployment(
            String name,
            String repositoryUrl,
            String buildContext,
            String containerName,
            String imageName,
            Integer hostPort,
            Integer containerPort,
            String healthPath,
            String ownerEmail) {
        this.name = name;
        this.repositoryUrl = repositoryUrl;
        this.buildContext = buildContext;
        this.containerName = containerName;
        this.imageName = imageName;
        this.hostPort = hostPort;
        this.containerPort = containerPort;
        this.healthPath = healthPath;
        this.ownerEmail = ownerEmail;
        this.status = "BUILDING";
        this.logs = "";
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getRepositoryUrl() { return repositoryUrl; }
    public String getBuildContext() { return buildContext; }
    public String getContainerName() { return containerName; }
    public String getImageName() { return imageName; }
    public Integer getHostPort() { return hostPort; }
    public Integer getContainerPort() { return containerPort; }
    public String getHealthPath() { return healthPath == null ? "/health" : healthPath; }
    public String getStatus() { return status; }
    public String getOwnerEmail() { return ownerEmail; }
    public String getLogs() { return logs; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    public void setStatus(String status) {
        this.status = status;
        this.updatedAt = LocalDateTime.now();
    }

    public void setLogs(String logs) {
        this.logs = logs;
        this.updatedAt = LocalDateTime.now();
    }
}
