package com.round13.backend.module.auth.access;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
class TrainerAccessRequestRepository {
    enum Status { PENDING, APPROVED, REJECTED, SUPERSEDED, CLOSED_BY_SMS, EXPIRED }
    record Request(UUID id, UUID attemptId, UUID trainerId, Status status) {}

    private final JdbcClient jdbc;

    boolean hasRecoveryRequest(UUID userId, UUID trainerId, long epoch) {
        return jdbc.sql("""
                select exists(select 1 from web_access_attempts a
                join web_access_trainer_requests r on r.attempt_id = a.id
                where a.user_id = :user and a.expected_credential_epoch = :epoch and r.trainer_id = :trainer
                  and a.purpose = 'RESET_PASSWORD' and a.expires_at > now()
                  and ((a.status = 'OPEN' and r.status = 'PENDING') or (a.status = 'VERIFIED' and r.status = 'APPROVED')))
                """).param("user", userId).param("trainer", trainerId).param("epoch", epoch).query(Boolean.class).single();
    }

    List<Request> history(UUID attemptId) {
        return jdbc.sql("""
                select * from web_access_trainer_requests
                where attempt_id = :attempt order by created_at desc, id
                """).param("attempt", attemptId).query(this::read).list();
    }

    Optional<Request> addressed(UUID request, UUID trainer) {
        return jdbc.sql("""
                select * from web_access_trainer_requests where id = :id and trainer_id = :trainer
                """).param("id", request).param("trainer", trainer).query(this::read).optional();
    }

    List<TrainerAccessService.Review> incoming(UUID trainer) {
        return jdbc.sql("""
                select r.id, r.status, a.phone, a.surname, a.first_name, a.patronymic, a.purpose
                from web_access_trainer_requests r join web_access_attempts a on a.id = r.attempt_id
                where r.trainer_id = :trainer and a.expires_at > now()
                  and ((r.status = 'PENDING' and a.status = 'OPEN')
                    or (r.status = 'APPROVED' and a.status = 'VERIFIED' and a.purpose = 'RESET_PASSWORD'))
                  and (a.user_id is null or exists(select 1 from users u where u.id = a.user_id
                    and u.credential_epoch = a.expected_credential_epoch and u.phone = a.phone
                    and u.status not in ('BLOCKED', 'DELETED') and u.deleted_at is null))
                order by r.created_at desc, r.id
                """).param("trainer", trainer).query((rs, row) -> new TrainerAccessService.Review(
                rs.getObject("id", UUID.class), rs.getString("surname"), rs.getString("first_name"),
                rs.getString("patronymic"), rs.getString("phone"), rs.getString("purpose"), rs.getString("status"))).list();
    }

    void insert(UUID id, UUID attemptId, UUID trainerId) {
        jdbc.sql("""
                insert into web_access_trainer_requests (id, attempt_id, trainer_id)
                values (:id, :attempt, :trainer)
                """).param("id", id).param("attempt", attemptId).param("trainer", trainerId).update();
    }

    void resolvePending(UUID attemptId, Status status) {
        jdbc.sql("""
                update web_access_trainer_requests set status = :status, resolved_at = now()
                where attempt_id = :attempt and status = 'PENDING'
                """).param("status", status.name()).param("attempt", attemptId).update();
    }

    private Request read(ResultSet rs, int row) throws SQLException {
        return new Request(rs.getObject("id", UUID.class), rs.getObject("attempt_id", UUID.class),
                rs.getObject("trainer_id", UUID.class), Status.valueOf(rs.getString("status")));
    }
}
