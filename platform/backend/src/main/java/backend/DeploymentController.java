package backend;

import java.util.List;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/deployments")
public class DeploymentController {

    private final DeploymentService deploymentService;

    public DeploymentController(DeploymentService deploymentService) {
        this.deploymentService = deploymentService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DeploymentDtos.DeploymentResponse deploy(
            @Valid @RequestBody DeploymentDtos.DeployRequest request,
            Authentication authentication) {
        return deploymentService.deploy(request, authentication.getName());
    }

    @GetMapping
    public List<DeploymentDtos.DeploymentResponse> list(Authentication authentication) {
        return deploymentService.listForOwner(authentication.getName());
    }

    @GetMapping("/{id}")
    public DeploymentDtos.DeploymentResponse get(
            @PathVariable Long id,
            Authentication authentication) {
        return deploymentService.getForOwner(id, authentication.getName());
    }

    @DeleteMapping("/{id}")
    public DeploymentDtos.DeploymentResponse stop(
            @PathVariable Long id,
            Authentication authentication) {
        return deploymentService.stop(id, authentication.getName());
    }
}
