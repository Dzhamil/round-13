package com.round13.backend.module.adminpanel.errorjournal.capture;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/diagnostics/client-events")
@RequiredArgsConstructor
public class ClientDiagnosticController {
    private final ClientDiagnosticService service;

    @PostMapping
    public ResponseEntity<Void> report(@Valid @RequestBody ClientDiagnosticEvent event, HttpServletRequest request) {
        service.accept(event, request);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
