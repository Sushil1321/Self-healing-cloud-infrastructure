package backend;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@CrossOrigin(origins = "*")
@RequestMapping("/api/recovery-events")
public class RecoveryEventController {

    private final RecoveryEventRepository eventRepository;
    private final DeploymentRepository deploymentRepository;

    public RecoveryEventController(
            RecoveryEventRepository eventRepository,
            DeploymentRepository deploymentRepository) {
        this.eventRepository = eventRepository;
        this.deploymentRepository = deploymentRepository;
    }

    @GetMapping
    public List<RecoveryEvent> getEvents(
            @RequestParam(required = false) Long deploymentId,
            Authentication authentication) {
        String ownerEmail = authentication.getName();
        if (deploymentId == null) {
            return eventRepository.findAllByOwnerEmailOrderByEventTimeDesc(ownerEmail);
        }

        if (!deploymentRepository.findByIdAndOwnerEmail(deploymentId, ownerEmail).isPresent()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Deployment not found");
        }
        return eventRepository.findAllByOwnerEmailAndDeploymentIdOrderByEventTimeDesc(
            ownerEmail,
            deploymentId);
    }
}
