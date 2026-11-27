package com.round13.backend.module.auth.access;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
class RecoveryCodeRepository {
    record Reference(UUID requestId, UUID attemptId, byte[] credentialHash) {}
    private final JdbcClient jdbc;

    void issue(UUID requestId, byte[] hash, byte[] credentialHash, OffsetDateTime expiresAt) {
        jdbc.sql("""
                insert into web_access_recovery_codes (request_id, secret_hash, credential_hash, expires_at)
                values (:request, :hash, :credential, :expires)
                on conflict (request_id) do update
                set secret_hash = excluded.secret_hash, credential_hash = excluded.credential_hash,
                    expires_at = excluded.expires_at, used_at = null
                """).param("request", requestId).param("hash", hash).param("credential", credentialHash).param("expires", expiresAt).update();
    }

    Optional<Reference> find(String phone, byte[] hash) {
        return jdbc.sql("""
                select c.request_id, r.attempt_id, c.credential_hash
                from web_access_recovery_codes c
                join web_access_trainer_requests r on r.id = c.request_id
                join web_access_attempts a on a.id = r.attempt_id
                where a.phone = :phone and a.purpose = 'RESET_PASSWORD' and a.status = 'VERIFIED'
                  and a.proof_id = r.id and a.expires_at > now() and r.status = 'APPROVED'
                  and c.secret_hash = :hash and c.used_at is null and c.expires_at > now()
                """).param("phone", phone).param("hash", hash).query((rs, row) ->
                new Reference(rs.getObject("request_id", UUID.class), rs.getObject("attempt_id", UUID.class),
                        rs.getBytes("credential_hash"))).optional();
    }

    boolean consume(UUID requestId, byte[] hash) {
        return jdbc.sql("""
                update web_access_recovery_codes set used_at = now()
                where request_id = :request and secret_hash = :hash and used_at is null and expires_at > now()
                """).param("request", requestId).param("hash", hash).update() == 1;
    }
}
