package com.round13.backend.module.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.round13.backend.module.auth.access.WebAccessService;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Ответ успешной аутентификации с парой токенов.
 */
@Schema(description = "Ответ успешной аутентификации")
@Getter
@Setter
@NoArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AuthTokensResponse {

    public AuthTokensResponse(String accessToken, String refreshToken) {
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
    }

    public static AuthTokensResponse pending(WebAccessService.Started registration) {
        var result = new AuthTokensResponse();
        result.registration = registration;
        return result;
    }

    private WebAccessService.Started registration;

    /**
     * JWT access token.
     */
    @Schema(description = "JWT access token", example = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...")
    private String accessToken;

    /**
     * Refresh token.
     */
    @Schema(description = "JWT refresh token", example = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...")
    private String refreshToken;
}
