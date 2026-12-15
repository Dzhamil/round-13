package com.round13.backend.module.adminpanel.errorjournal.capture;

import com.round13.backend.domain.*;
import com.round13.backend.module.adminpanel.errorjournal.fingerprint.ErrorFingerprintService;
import com.round13.backend.module.adminpanel.errorjournal.repo.CriticalErrorEventRepository;
import com.round13.backend.module.adminpanel.errorjournal.sanitize.ErrorJournalSanitizer;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;

@Service
@RequiredArgsConstructor
public class ClientDiagnosticService {
    private static final Logger log = LoggerFactory.getLogger(ClientDiagnosticService.class);
    private final CriticalErrorEventRepository repository;
    private final CriticalErrorEventPersistenceService persistence;
    private final ErrorJournalSanitizer sanitizer;
    private final ErrorFingerprintService fingerprints;

    public void accept(ClientDiagnosticEvent input, HttpServletRequest request) {
        CriticalErrorEventEntity event = new CriticalErrorEventEntity();
        event.setOccurredAt(OffsetDateTime.now());
        event.setClientEventId(input.eventId());
        event.setSeverity(CriticalErrorSeverity.CLIENT_ERROR);
        event.setSource(CriticalErrorSource.FRONTEND);
        event.setErrorCode(input.errorCode());
        event.setErrorType(input.errorCode());
        event.setRequestId(input.requestId());
        event.setDiagnosticStage(input.stage());
        event.setRequestMethod(input.method());
        event.setRequestPath(sanitizer.requestPath(input.path()));
        event.setDurationMs(input.durationMs());
        event.setAppVersion(sanitizer.shortValue(input.appVersion(), 64));
        event.setHttpStatus(input.httpStatus());
        event.setMessage(sanitizer.message(input.message()));
        event.setStackTrace(sanitizer.shortValue(input.stackTrace(), 16000));
        event.setUserAgent(sanitizer.userAgent(request.getHeader("User-Agent")));
        event.setRemoteAddr(sanitizer.remoteAddr(request.getRemoteAddr()));
        event.setFingerprint(fingerprints.fingerprint(CriticalErrorSource.FRONTEND, null,
                input.method(), event.getRequestPath(), input.errorCode(), input.httpStatus()));
        try {
            if (repository.existsByClientEventId(input.eventId())) return;
            try {
                persistence.save(event);
            } catch (DataIntegrityViolationException duplicate) {
                if (!repository.existsByClientEventId(input.eventId())) throw duplicate;
            }
        } catch (RuntimeException unavailable) {
            log.error("client_diagnostic_not_persisted eventId={} originalRequestId={} stage={} code={} path={} message={} stack={}",
                    input.eventId(), input.requestId(), input.stage(), input.errorCode(), event.getRequestPath(),
                    event.getMessage(), event.getStackTrace());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Diagnostic storage unavailable");
        }
        log.warn("client_diagnostic eventId={} originalRequestId={} stage={} code={} status={} durationMs={} release={}",
                input.eventId(), input.requestId(), input.stage(), input.errorCode(), input.httpStatus(),
                input.durationMs(), event.getAppVersion());
    }
}
