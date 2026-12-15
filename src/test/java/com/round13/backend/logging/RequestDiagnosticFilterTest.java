package com.round13.backend.logging;

import com.round13.backend.domain.CriticalErrorEventEntity;
import com.round13.backend.module.adminpanel.errorjournal.capture.*;
import com.round13.backend.module.adminpanel.errorjournal.fingerprint.ErrorFingerprintService;
import com.round13.backend.module.adminpanel.errorjournal.sanitize.ErrorJournalSanitizer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class RequestDiagnosticFilterTest {
    private final CriticalErrorEventPersistenceService store = mock(CriticalErrorEventPersistenceService.class);
    private final ErrorJournalSanitizer sanitizer = new ErrorJournalSanitizer();
    private final CriticalErrorCaptureService capture = new CriticalErrorCaptureService(
            new CriticalErrorEventFactory(sanitizer, new ErrorFingerprintService()), store);
    private final RequestDiagnosticFilter filter = new RequestDiagnosticFilter(capture, sanitizer);

    @AfterEach void clear() { MDC.clear(); }

    @Test void preservesUuidAcrossRequestStagesResponseAndDatabaseAndRestoresThreadContext() throws Exception {
        String id = UUID.randomUUID().toString();
        MDC.put("parent", "preserved");
        var request = new MockHttpServletRequest("POST", "/api/auth/entry");
        request.addHeader(DiagnosticContext.HEADER, id);
        request.setContent("{\"phone\":\"+79991234567\",\"password\":\"never-log-this\"}".getBytes());
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            assertThat(MDC.get("requestId")).isEqualTo(id);
            DiagnosticContext.stage("phone_normalization");
            DiagnosticContext.error("INVALID_PHONE_FORMAT");
            ((jakarta.servlet.http.HttpServletResponse) res).setStatus(400);
        });
        assertThat(response.getHeader(DiagnosticContext.HEADER)).isEqualTo(id);
        var event = ArgumentCaptor.forClass(CriticalErrorEventEntity.class);
        verify(store).save(event.capture());
        assertThat(event.getValue().getRequestId()).isEqualTo(id);
        assertThat(event.getValue().getDiagnosticStage()).isEqualTo("phone_normalization");
        assertThat(event.getValue().getErrorCode()).isEqualTo("INVALID_PHONE_FORMAT");
        assertThat(event.getValue().getDurationMs()).isNotNegative();
        assertThat(event.getValue().getMessage()).doesNotContain("never-log-this", "+79991234567");
        assertThat(MDC.get("requestId")).isNull();
        assertThat(MDC.get("parent")).isEqualTo("preserved");
    }

    @Test void recordsUnexpectedFailureWithTheOriginalUuidStageAndSanitizedTrace() throws Exception {
        String id = UUID.randomUUID().toString();
        var request = new MockHttpServletRequest("POST", "/api/auth/entry");
        request.addHeader(DiagnosticContext.HEADER, id);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            DiagnosticContext.stage("phone_account_lookup");
            throw new IllegalStateException("password=do-not-store +79991234567");
        });
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsString()).contains("INTERNAL_ERROR").doesNotContain("do-not-store");
        var event = ArgumentCaptor.forClass(CriticalErrorEventEntity.class);
        verify(store, times(1)).save(event.capture());
        assertThat(event.getValue().getHttpStatus()).isEqualTo(500);
        assertThat(event.getValue().getRequestId()).isEqualTo(id);
        assertThat(event.getValue().getDiagnosticStage()).isEqualTo("phone_account_lookup");
        assertThat(event.getValue().getStackTrace()).contains("IllegalStateException", "[redacted]")
                .doesNotContain("do-not-store", "+79991234567");
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test void rejectsUntrustedRequestIdAndDoesNotPersistSuccessfulRequests() throws Exception {
        var request = new MockHttpServletRequest("POST", "/api/auth/entry");
        request.addHeader(DiagnosticContext.HEADER, "malicious-id");
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {});
        assertThatCode(() -> UUID.fromString(response.getHeader(DiagnosticContext.HEADER))).doesNotThrowAnyException();
        verifyNoInteractions(store);
    }

    @Test void journalFailureDoesNotReplaceTheOriginalAuthResponse() throws Exception {
        when(store.save(any())).thenThrow(new IllegalStateException("database unavailable"));
        var request = new MockHttpServletRequest("POST", "/api/auth/login");
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> ((jakarta.servlet.http.HttpServletResponse) res).setStatus(401));
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader(DiagnosticContext.HEADER)).isNotBlank();
    }
}
