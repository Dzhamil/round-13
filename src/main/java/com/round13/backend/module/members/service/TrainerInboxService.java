package com.round13.backend.module.members.service;

import com.round13.backend.module.auth.access.PasswordRecoveryService;
import com.round13.backend.module.auth.access.TrainerAccessService;
import com.round13.backend.domain.VerificationStatus;
import com.round13.backend.domain.ProfileEntity;
import com.round13.backend.domain.UserEntity;
import com.round13.backend.module.profile.service.ProfileDisplayName;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.user.repo.UserRepository;
import com.round13.backend.module.verification.dto.VerificationDtos.ReviewRequest;
import com.round13.backend.module.verification.repo.StudentVerificationRequestRepository;
import com.round13.backend.module.verification.service.StudentVerificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TrainerInboxService {
    private final TrainerAccessService access;
    private final StudentVerificationService verification;
    private final StudentVerificationRequestRepository relationshipRequests;
    private final UserRepository users;
    private final ProfileRepository profiles;

    @Transactional(readOnly = true)
    public List<TrainerAccessService.Review> incoming(UUID trainerId) {
        var result = new ArrayList<>(access.incoming(trainerId));
        var pending = relationshipRequests.findByTrainerIdAndStatusOrderByCreatedAtAsc(trainerId, VerificationStatus.PENDING);
        if (pending.isEmpty()) return result;
        var ids = pending.stream().map(request -> request.getStudentId()).distinct().toList();
        Map<UUID, UserEntity> accounts = users.findAllById(ids).stream()
                .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
        Map<UUID, ProfileEntity> names = profiles.findByUserIdIn(ids).stream()
                .collect(Collectors.toMap(profile -> profile.getUser().getId(), Function.identity()));
        for (var request : pending) {
            var user = accounts.get(request.getStudentId());
            if (user == null || user.isBlocked() || user.isDeleted()) continue;
            var profile = names.get(user.getId());
            String surname = profile == null ? ProfileDisplayName.resolve(null, user.getNickname(), user.getPhone()) : profile.getSurname();
            result.add(new TrainerAccessService.Review(request.getId(), surname,
                    profile == null ? null : profile.getFirstName(), profile == null ? null : profile.getPatronymic(),
                    user.getPhone(), "PROFILE_CONFIRMATION", request.getStatus().name()));
        }
        return result;
    }

    @Transactional
    public PasswordRecoveryService.Delivery review(UUID trainerId, UUID requestId, boolean approve) {
        if (relationshipRequests.existsById(requestId)) {
            verification.review(trainerId, requestId, new ReviewRequest(approve, approve));
            return PasswordRecoveryService.Delivery.none();
        }
        return access.review(trainerId, requestId, approve);
    }
}
