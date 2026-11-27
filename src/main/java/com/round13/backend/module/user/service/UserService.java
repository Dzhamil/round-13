package com.round13.backend.module.user.service;

import com.round13.backend.domain.ProfileEntity;
import com.round13.backend.domain.UserEntity;
import com.round13.backend.domain.UserStatsEntity;
import com.round13.backend.exception.BusinessException;
import com.round13.backend.exception.ErrorCode;
import com.round13.backend.module.members.service.MemberPointsCacheService;
import com.round13.backend.module.user.dto.UserProfileBundle;
import com.round13.backend.module.user.dto.UserProfileResponse;
import com.round13.backend.module.user.mapper.UserProfileResponseMapper;
import com.round13.backend.module.user.repo.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final UserProfileResponseMapper userProfileResponseMapper;
    private final MemberPointsCacheService memberPointsCacheService;

    @Transactional
    public UserProfileResponse getUserProfile(UUID targetUserId) {
        if (targetUserId == null) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        memberPointsCacheService.recalcForUser(targetUserId);
        UserProfileBundle bundle = userRepository.findUserProfileBundle(targetUserId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        UserStatsEntity stats = bundle.stats();
        ProfileEntity profile = bundle.profile();
        UserEntity user = bundle.user();
        if (profile == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
        if (stats == null) {
            return userProfileResponseMapper.toResponseWithoutStats(user, profile);
        }
        return userProfileResponseMapper.toResponse(user, profile, stats);
    }
}
