
package backend;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RecoveryEventRepository
        extends JpaRepository<RecoveryEvent, Long> {

    List<RecoveryEvent> findAllByOwnerEmailOrderByEventTimeDesc(String ownerEmail);

    List<RecoveryEvent> findAllByOwnerEmailAndDeploymentIdOrderByEventTimeDesc(
        String ownerEmail,
        Long deploymentId);
}
