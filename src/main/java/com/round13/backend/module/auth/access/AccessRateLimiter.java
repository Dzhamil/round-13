package com.round13.backend.module.auth.access;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;

@Service
@RequiredArgsConstructor
public class AccessRateLimiter {
    private final JdbcClient jdbc;

    public enum Action {
        ENTRY(20, 60), LOGIN(12, 60), ATTEMPT(6, 30), RECOVERY_START(6, 30), RECOVERY_VERIFY(10, 60), SMS_START(6, 20), SMS_VERIFY(15, 60);

        private final int numberLimit;
        private final int originLimit;

        Action(int numberLimit, int originLimit) {
            this.numberLimit = numberLimit;
            this.originLimit = originLimit;
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, noRollbackFor = ResponseStatusException.class)
    public void acquire(Action action, String number, String origin) {
        var window = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.HOURS);
        boolean allowedOrigin = reserve(action.name() + "_ORIGIN", origin, window, action.originLimit);
        if (!allowedOrigin || !reserve(action.name() + "_NUMBER", number, window, action.numberLimit)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Слишком много попыток. Повторите позже.");
        }
    }

    @Scheduled(fixedDelayString = "PT15M")
    public void clean() {
        jdbc.sql("delete from web_access_rate_limits where window_start < now() - interval '2 hours'").update();
        jdbc.sql("delete from web_access_attempts where expires_at < now() - interval '1 day'").update();
        jdbc.sql("""
                update web_access_attempts set pending_password_hash = null, status = 'EXPIRED'
                where expires_at <= now() and status in ('OPEN','VERIFIED')
                """).update();
    }

    private boolean reserve(String scope, String input, OffsetDateTime window, int limit) {
        return jdbc.sql("""
                insert into web_access_rate_limits as bucket (scope, subject_hash, window_start, hits)
                values (:scope, :hash, :window, 1)
                on conflict (scope, subject_hash, window_start) do update
                set hits = bucket.hits + 1 where bucket.hits < :limit
                returning hits
                """).param("scope", scope).param("hash", digest(input))
                .param("window", window).param("limit", limit).query(Integer.class).optional().isPresent();
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 unavailable", unavailable);
        }
    }
}
