package com.round13.backend.module.auth.access;

import com.round13.backend.module.auth.phone.PhoneVerificationGateway.Purpose;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
class AccessAttemptRepository {
    private final JdbcClient jdbc;

    void lockNumber(String phone) {
        jdbc.sql("select 1 from pg_advisory_xact_lock(hashtextextended(:phone, 264630794))")
                .param("phone", phone).query(Integer.class).single();
    }

    Optional<AccessAttempt> withCapabilityForUpdate(UUID id, byte[] hash) {
        return jdbc.sql("select * from web_access_attempts where id = :id and capability_hash = :hash for update")
                .param("id", id).param("hash", hash).query(this::read).optional();
    }

    Optional<AccessAttempt> lock(UUID id) {
        return jdbc.sql("select * from web_access_attempts where id = :id for update")
                .param("id", id).query(this::read).optional();
    }

    List<AccessAttempt> resumable(String phone) {
        return jdbc.sql("""
                select * from web_access_attempts
                where phone = :phone and expires_at > now() and status in ('OPEN', 'VERIFIED')
                order by created_at desc limit 10
                """).param("phone", phone).query(this::read).list();
    }

    void rotateCapability(UUID attempt, byte[] hash) {
        jdbc.sql("update web_access_attempts set capability_hash = :hash where id = :id")
                .param("hash", hash).param("id", attempt).update();
    }

    void insert(AccessAttempt attempt, byte[] hash) {
        jdbc.sql("""
                insert into web_access_attempts (id, binding_id, capability_hash, purpose, user_id,
                    expected_credential_epoch, phone, surname, first_name, patronymic,
                    pending_password_hash, expires_at)
                values (:id, :binding, :hash, :purpose, :user, :epoch, :phone, :surname, :first, :patronymic,
                    :password, :expires)
                """)
                .param("id", attempt.id()).param("binding", attempt.bindingId()).param("hash", hash)
                .param("purpose", attempt.purpose().name()).param("user", attempt.userId())
                .param("epoch", attempt.expectedCredentialEpoch()).param("phone", attempt.phone())
                .param("surname", attempt.name().surname()).param("first", attempt.name().firstName())
                .param("patronymic", attempt.name().patronymic()).param("password", attempt.passwordHash())
                .param("expires", attempt.expiresAt()).update();
    }

    void verify(UUID id, AccessAttempt.Method method, UUID proofId) {
        jdbc.sql("""
                update web_access_attempts
                set status = 'VERIFIED', verification_method = :method, proof_id = :proof, verified_at = now()
                where id = :id
                """).param("id", id).param("method", method.name()).param("proof", proofId).update();
    }

    void complete(UUID id, UUID userId) {
        jdbc.sql("""
                update web_access_attempts
                set status = 'COMPLETED', completed_user_id = :user, pending_password_hash = null
                where id = :id
                """).param("id", id).param("user", userId).update();
    }

    private AccessAttempt read(ResultSet rs, int row) throws SQLException {
        var name = new AccessAttempt.Name(rs.getString("surname"), rs.getString("first_name"),
                rs.getString("patronymic"));
        String method = rs.getString("verification_method");
        return new AccessAttempt(rs.getObject("id", UUID.class), rs.getObject("binding_id", UUID.class),
                Purpose.valueOf(rs.getString("purpose")), rs.getObject("user_id", UUID.class),
                rs.getObject("expected_credential_epoch", Long.class), rs.getString("phone"), name,
                rs.getString("pending_password_hash"), AccessAttempt.Status.valueOf(rs.getString("status")),
                method == null ? null : AccessAttempt.Method.valueOf(method), rs.getObject("proof_id", UUID.class),
                rs.getObject("completed_user_id", UUID.class), rs.getObject("expires_at", OffsetDateTime.class));
    }
}
