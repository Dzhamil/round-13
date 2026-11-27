package com.round13.backend.module.auth.access;

import lombok.RequiredArgsConstructor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import com.round13.backend.module.members.service.TrainerInboxService;

@RestController
@RequestMapping("/api/trainer/access-requests")
@RequiredArgsConstructor
public class TrainerAccessController {
    public record Decision(@NotNull Boolean approve) {}
    private final TrainerInboxService service;

    @GetMapping
    public List<TrainerAccessService.Review> incoming(Authentication auth) {
        return service.incoming(UUID.fromString(auth.getName()));
    }

    @PostMapping("/{id}/review")
    public PasswordRecoveryService.Delivery review(Authentication auth, @PathVariable UUID id,
                                                   @Valid @RequestBody Decision decision, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return service.review(UUID.fromString(auth.getName()), id, decision.approve());
    }
}
