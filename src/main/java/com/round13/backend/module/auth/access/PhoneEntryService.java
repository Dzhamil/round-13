package com.round13.backend.module.auth.access;

import com.round13.backend.exception.BusinessException;
import com.round13.backend.logging.DiagnosticContext;
import com.round13.backend.exception.ErrorCode;
import com.round13.backend.module.user.repo.UserRepository;
import com.round13.backend.shared.phone.RussianPhoneNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PhoneEntryService {
    public enum Step { PASSWORD, FIRST_PASSWORD, REGISTER }

    private final UserRepository users;
    private final RussianPhoneNormalizer phones;
    private final AccessAttemptRepository attempts;
    private final AccessRateLimiter limiter;
    @Value("${app.auth.first-password.enabled:false}")
    private boolean firstPasswordEnabled;

    @Transactional(readOnly = true)
    public Step entry(String rawPhone, String origin) {
        DiagnosticContext.stage("phone_normalization");
        String phone = phones.normalize(rawPhone)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_PHONE_FORMAT));
        DiagnosticContext.stage("phone_entry_rate_limit");
        limiter.acquire(AccessRateLimiter.Action.ENTRY, phone, origin);
        DiagnosticContext.stage("phone_account_lookup");
        var user = users.findByPhoneWithRole(phone);
        if (user.isPresent()) {
            var account = user.get();
            if (firstPasswordEnabled && !account.isBlocked() && !account.isDeleted()
                    && (account.getPasswordHash() == null || account.getPasswordHash().isBlank())) {
                DiagnosticContext.stage("phone_entry_first_password");
                return Step.FIRST_PASSWORD;
            }
            DiagnosticContext.stage("phone_entry_password");
            return Step.PASSWORD;
        }
        DiagnosticContext.stage("phone_registration_lookup");
        Step step = attempts.resumable(phone).isEmpty() ? Step.REGISTER : Step.PASSWORD;
        DiagnosticContext.stage("phone_entry_" + step.name().toLowerCase(java.util.Locale.ROOT));
        return step;
    }
}
