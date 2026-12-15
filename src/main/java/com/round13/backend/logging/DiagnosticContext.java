package com.round13.backend.logging;

import org.slf4j.MDC;
import org.slf4j.LoggerFactory;

import java.util.UUID;
import java.util.regex.Pattern;

/** Request-scoped diagnostic labels, never request bodies or credentials. */
public final class DiagnosticContext {
    public static final String REQUEST_ID = "requestId";
    public static final String HEADER = "X-Request-Id";
    private static final Pattern ID = Pattern.compile("[a-fA-F0-9]{32}|[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}");

    private DiagnosticContext() {}

    public static String requestId(String candidate) {
        return candidate != null && ID.matcher(candidate).matches() ? candidate : UUID.randomUUID().toString();
    }

    public static void stage(String stage) {
        MDC.put("diagnosticStage", stage);
        if (MDC.get(REQUEST_ID) != null) LoggerFactory.getLogger(DiagnosticContext.class).info("request_stage stage={}", stage);
    }
    public static void error(String code) {
        MDC.put("errorCode", code);
        if (MDC.get(REQUEST_ID) != null) LoggerFactory.getLogger(DiagnosticContext.class).warn("request_rejected code={} stage={}", code, MDC.get("diagnosticStage"));
    }
}
