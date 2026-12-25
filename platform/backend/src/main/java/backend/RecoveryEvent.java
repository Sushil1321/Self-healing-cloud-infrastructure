
package backend;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "recovery_events")
public class RecoveryEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String containerName;
    private String eventType;
    private String message;
    private LocalDateTime eventTime;
    private Long deploymentId;
    private String ownerEmail;

    public RecoveryEvent() {
    }

    public RecoveryEvent(
            String containerName,
            String eventType,
            String message,
            LocalDateTime eventTime) {
        this(containerName, eventType, message, eventTime, null, null);
    }

    public RecoveryEvent(
            String containerName,
            String eventType,
            String message,
            LocalDateTime eventTime,
            Long deploymentId,
            String ownerEmail) {
        this.containerName = containerName;
        this.eventType = eventType;
        this.message = message;
        this.eventTime = eventTime;
        this.deploymentId = deploymentId;
        this.ownerEmail = ownerEmail;
    }

    public Long getId() {
        return id;
    }

    public String getContainerName() {
        return containerName;
    }

    public String getEventType() {
        return eventType;
    }

    public String getMessage() {
        return message;
    }

    public LocalDateTime getEventTime() {
        return eventTime;
    }

    public Long getDeploymentId() {
        return deploymentId;
    }
}
