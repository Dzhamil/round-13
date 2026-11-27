package com.round13.backend.module.members.repo;

import com.round13.backend.domain.*;
import com.round13.backend.module.members.dto.MemberListItemRow;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TrainerIdentityQueryTest {
    @Test
    void coachesQueryUsesIdentityAndExcludesDeletedUsers() throws Exception {
        try (var factory = new Configuration()
                .addAnnotatedClass(UserEntity.class).addAnnotatedClass(RoleEntity.class)
                .addAnnotatedClass(ProfileEntity.class).addAnnotatedClass(UserStatsEntity.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:trainer-query;MODE=PostgreSQL")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop").buildSessionFactory();
             var session = factory.openSession()) {
            session.beginTransaction();
            for (String code : List.of("ATHLETE", "COACH", "ADMIN")) {
                RoleEntity role = new RoleEntity();
                role.setCode(code);
                session.persist(role);
                UserEntity user = new UserEntity();
                user.setNickname(code);
                user.setRole(role);
                user.setStatus(UserStatus.ACTIVE);
                session.persist(user);
                if (code.equals("ADMIN")) {
                    for (UserStatus status : List.of(UserStatus.ACTIVE, UserStatus.DELETED)) {
                        UserEntity trainer = new UserEntity();
                        trainer.setNickname("admin-trainer-" + status);
                        trainer.setRole(role);
                        trainer.setTrainer(true);
                        trainer.setStatus(status);
                        session.persist(trainer);
                    }
                }
            }
            session.flush();
            session.clear();
            String hql = MembersReadRepository.class.getMethod("findCoaches").getAnnotation(Query.class).value();
            assertThat(session.createQuery(hql, MemberListItemRow.class).getResultList())
                    .extracting(MemberListItemRow::nickname).containsExactlyInAnyOrder("COACH", "admin-trainer-ACTIVE");
            String mirrorQuery = com.round13.backend.module.user.repo.UserRepository.class
                    .getMethod("findTrainerMirrorCandidates").getAnnotation(Query.class).value();
            assertThat(session.createQuery(mirrorQuery, UserEntity.class).getResultList())
                    .extracting(UserEntity::getNickname)
                    .containsExactlyInAnyOrder("COACH", "admin-trainer-ACTIVE", "admin-trainer-DELETED");
            session.getTransaction().rollback();
        }
    }

}
