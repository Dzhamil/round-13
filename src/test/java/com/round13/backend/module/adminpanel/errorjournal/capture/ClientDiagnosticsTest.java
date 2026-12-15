package com.round13.backend.module.adminpanel.errorjournal.capture;

import com.round13.backend.domain.CriticalErrorEventEntity;
import com.round13.backend.module.adminpanel.errorjournal.repo.CriticalErrorEventRepository;
import com.round13.backend.module.adminpanel.errorjournal.fingerprint.ErrorFingerprintService;
import com.round13.backend.module.adminpanel.errorjournal.sanitize.ErrorJournalSanitizer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClientDiagnosticsTest {
    private final CriticalErrorEventRepository repository = mock(CriticalErrorEventRepository.class);
    private final CriticalErrorEventPersistenceService persistence = mock(CriticalErrorEventPersistenceService.class);
    private final ClientDiagnosticService service = new ClientDiagnosticService(repository, persistence,
            new ErrorJournalSanitizer(), new ErrorFingerprintService());

    private ClientDiagnosticEvent event() {
        return new ClientDiagnosticEvent(UUID.randomUUID(), UUID.randomUUID().toString(), "API_TIMEOUT", "phone_entry",
                "/api/auth/entry?token=hidden", "POST", null, 15000L, "diagnostic-test",
                "password=hidden +79991234567", "Error: token=hidden\n at client.ts:12");
    }

    @Test void storesClientFailureWithOriginalUuidAndSanitizedMetadata() {
        var input = event();
        service.accept(input, new MockHttpServletRequest());
        var saved = ArgumentCaptor.forClass(CriticalErrorEventEntity.class);
        verify(persistence).save(saved.capture());
        var value = saved.getValue();
        assertThat(value.getRequestId()).isEqualTo(input.requestId());
        assertThat(value.getClientEventId()).isEqualTo(input.eventId());
        assertThat(value.getDiagnosticStage()).isEqualTo("phone_entry");
        assertThat(value.getDurationMs()).isEqualTo(15000L);
        assertThat(value.getRequestPath()).isEqualTo("/api/auth/entry");
        assertThat(value.getMessage()).doesNotContain("hidden", "+79991234567");
        assertThat(value.getStackTrace()).contains("client.ts:12").doesNotContain("hidden");
    }

    @Test void repeatedDeliveryDoesNotInsertDuplicate() {
        var input = event();
        when(repository.existsByClientEventId(input.eventId())).thenReturn(true);
        service.accept(input, new MockHttpServletRequest());
        verifyNoInteractions(persistence);
    }

    @Test void storageFailureReturnsRetryable503RatherThanAcknowledgingLoss() {
        when(repository.existsByClientEventId(any())).thenThrow(new IllegalStateException("db down"));
        assertThatThrownBy(() -> service.accept(event(), new MockHttpServletRequest()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode().value()).isEqualTo(503));
    }

    @Test void rejectsOversizeBodyBeforeBindingAndLimitsAnonymousWriters() throws Exception {
        var filter = new ClientDiagnosticAdmissionFilter(new ClientDiagnosticRateLimiter());
        var request = new MockHttpServletRequest("POST", "/api/diagnostics/client-events");
        request.setContent(new byte[32769]);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> fail("Must not bind oversized input"));
        assertThat(response.getStatus()).isEqualTo(413);
        var limiter = new ClientDiagnosticRateLimiter();
        for (int i = 0; i < 30; i++) limiter.acquire("origin");
        assertThatThrownBy(() -> limiter.acquire("origin")).isInstanceOf(ResponseStatusException.class);
    }
}
