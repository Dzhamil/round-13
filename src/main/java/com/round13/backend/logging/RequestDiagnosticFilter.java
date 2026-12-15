package com.round13.backend.logging;

import com.round13.backend.module.adminpanel.errorjournal.capture.CriticalErrorCaptureService;
import com.round13.backend.module.adminpanel.errorjournal.sanitize.ErrorJournalSanitizer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@Import(ErrorJournalSanitizer.class)
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RequiredArgsConstructor
public class RequestDiagnosticFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(RequestDiagnosticFilter.class);
    private final CriticalErrorCaptureService capture;
    private final ErrorJournalSanitizer sanitizer;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var previous = MDC.getCopyOfContextMap();
        long start = System.nanoTime();
        String id = DiagnosticContext.requestId(request.getHeader(DiagnosticContext.HEADER));
        MDC.put(DiagnosticContext.REQUEST_ID, id);
        DiagnosticContext.stage("http_received");
        MDC.remove("errorCode");
        request.setAttribute(DiagnosticContext.REQUEST_ID, id);
        request.setAttribute("diagnosticStartedNanos", start);
        response.setHeader(DiagnosticContext.HEADER, id);
        int status = 500;
        log.info("http_started method={} path={}", request.getMethod(), sanitizer.requestPath(request.getRequestURI()));
        try {
            chain.doFilter(request, response);
            status = response.getStatus();
        } catch (IOException | ServletException | RuntimeException failure) {
            DiagnosticContext.error("UNHANDLED_REQUEST_FAILURE");
            if (request.getAttribute(CriticalErrorCaptureService.CAPTURED_REQUEST_ATTRIBUTE) == null) {
                capture.captureBackendUnhandled(failure, request, HttpStatus.INTERNAL_SERVER_ERROR, "UNHANDLED_REQUEST_FAILURE");
            }
            log.error("http_uncaught type={} stack={}", failure.getClass().getName(), sanitizer.stackTrace(failure));
            if (failure instanceof IOException io) throw io;
            if (response.isCommitted()) throw failure;
            response.resetBuffer();
            response.setStatus(500);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"code\":\"INTERNAL_ERROR\",\"message\":\"Unexpected error\",\"httpStatus\":500}");
        } finally {
            long elapsed = (System.nanoTime() - start) / 1_000_000;
            request.setAttribute("diagnosticDurationMs", elapsed);
            try {
                boolean authRejection = request.getRequestURI().startsWith("/api/auth/") && status >= 400;
                if ((status >= 500 || authRejection)
                        && request.getAttribute(CriticalErrorCaptureService.CAPTURED_REQUEST_ATTRIBUTE) == null) {
                    capture.captureBackendStatus(request, status);
                }
                log.info("http_completed method={} path={} status={} durationMs={} stage={} code={}",
                        request.getMethod(), sanitizer.requestPath(request.getRequestURI()), status, elapsed,
                        MDC.get("diagnosticStage"), MDC.get("errorCode"));
            } finally {
                MDC.clear();
                if (previous != null) MDC.setContextMap(previous);
            }
        }
    }
}
