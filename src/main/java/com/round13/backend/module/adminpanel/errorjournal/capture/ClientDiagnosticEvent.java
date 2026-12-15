package com.round13.backend.module.adminpanel.errorjournal.capture;

import jakarta.validation.constraints.*;
import java.util.UUID;

public record ClientDiagnosticEvent(
        @NotNull UUID eventId,
        @NotBlank @Pattern(regexp = "[a-fA-F0-9]{32}|[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}") String requestId,
        @NotBlank @Pattern(regexp = "[A-Z_]{1,64}") String errorCode,
        @NotBlank @Pattern(regexp = "[a-zA-Z0-9_.-]{1,64}") String stage,
        @NotBlank @Size(max = 512) String path,
        @Pattern(regexp = "GET|POST|PUT|PATCH|DELETE|HEAD|OPTIONS") String method,
        @Min(100) @Max(599) Integer httpStatus,
        @Min(0) @Max(86_400_000) Long durationMs,
        @Size(max = 64) String appVersion,
        @Size(max = 1000) String message,
        @Size(max = 16000) String stackTrace
) {}
