package com.round13.backend.module.adminpanel.errorjournal.capture;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.IOException;

@Component
@Import(ClientDiagnosticRateLimiter.class)
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
@RequiredArgsConstructor
public class ClientDiagnosticAdmissionFilter extends OncePerRequestFilter {
    private static final int MAX_BYTES = 32768;
    private final ClientDiagnosticRateLimiter limiter;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().equals("/api/diagnostics/client-events") || !request.getMethod().equals("POST");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            limiter.acquire(request.getRemoteAddr());
        } catch (ResponseStatusException limited) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            return;
        }
        byte[] body = request.getInputStream().readNBytes(MAX_BYTES + 1);
        if (body.length > MAX_BYTES) { response.setStatus(413); return; }
        var buffer = new ByteArrayInputStream(body);
        chain.doFilter(new HttpServletRequestWrapper(request) {
            @Override public ServletInputStream getInputStream() {
                return new ServletInputStream() {
                    @Override public int read() { return buffer.read(); }
                    @Override public int read(byte[] b, int off, int len) { return buffer.read(b, off, len); }
                    @Override public boolean isFinished() { return buffer.available() == 0; }
                    @Override public boolean isReady() { return true; }
                    @Override public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException(); }
                };
            }
        }, response);
    }
}
