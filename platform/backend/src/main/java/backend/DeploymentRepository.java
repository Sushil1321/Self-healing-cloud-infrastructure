package backend;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DeploymentRepository extends JpaRepository<Deployment, Long> {

    List<Deployment> findAllByOwnerEmailOrderByCreatedAtDesc(String ownerEmail);

    Optional<Deployment> findByIdAndOwnerEmail(Long id, String ownerEmail);

    List<Deployment> findAllByStatusOrderByCreatedAtAsc(String status);
}
