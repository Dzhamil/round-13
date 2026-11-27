package com.round13.backend.module.members.service;

import com.round13.backend.domain.ProfileEntity;
import com.round13.backend.domain.UserEntity;
import com.round13.backend.domain.UserStatus;
import com.round13.backend.exception.BusinessException;
import com.round13.backend.exception.ErrorCode;
import com.round13.backend.module.members.mapper.UserTrainerLinkMapper;
import com.round13.backend.module.members.repo.UserTrainerLinkRepository;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.user.repo.RoleRepository;
import com.round13.backend.module.user.repo.UserRepository;
import com.round13.backend.shared.phone.RussianPhoneNormalizer;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TrainerStudentRegistration {
    public record Student(@NotBlank @Size(max = 32) String phone,
                          @NotBlank @Size(max = 128) String surname,
                          @NotBlank @Size(max = 128) String firstName,
                          @NotBlank @Size(max = 128) String patronymic) {}
    private final TrainerRosterService roster;
    private final UserRepository users;
    private final RoleRepository roles;
    private final ProfileRepository profiles;
    private final UserTrainerLinkRepository links;
    private final UserTrainerLinkMapper mapper;
    private final RussianPhoneNormalizer numbers;

    @Transactional
    public TrainerRosterService.Person create(UUID trainerId, Student command) {
        roster.lockTrainer(trainerId);
        String phone = numbers.normalize(command.phone())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_PHONE_FORMAT));
        if (users.existsByPhone(phone)) throw new BusinessException(ErrorCode.PHONE_EXISTS);
        String surname = command.surname().strip();
        String firstName = command.firstName().strip();
        String patronymic = command.patronymic().strip();
        String fullName = String.join(" ", surname, firstName, patronymic);
        if (fullName.length() > 256) throw new BusinessException(ErrorCode.INVALID_REQUEST);

        var user = new UserEntity();
        user.setPhone(phone);
        user.setRole(roles.findByCode("ATHLETE").orElseThrow());
        user.setPhoneVerifiedByStaff(true);
        user.setStatus(UserStatus.ACTIVE);
        // An offline pupil has no login credential until their own first-password setup.
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException duplicate) {
            if (duplicate.getCause() instanceof ConstraintViolationException constraint
                    && "users_phone_key".equals(constraint.getConstraintName())) {
                throw new BusinessException(ErrorCode.PHONE_EXISTS);
            }
            throw duplicate;
        }
        var profile = new ProfileEntity();
        profile.setUser(user);
        profile.setSurname(surname);
        profile.setFirstName(firstName);
        profile.setPatronymic(patronymic);
        profile.setFullName(fullName);
        profile.setProfileCompleted(true);
        profiles.save(profile);
        links.save(mapper.create(trainerId, user.getId()));
        return new TrainerRosterService.Person(user.getId(), fullName, true);
    }
}
