package com.round13.backend.module.auth.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Сервис хэширования чувствительных токенов (refresh-token).
 *
 * Храним в БД только хэш, raw-токен клиенту.
 */
@Service
public class TokenHashService {

    private final String algorithm;

    public TokenHashService(
            @Value("${security.refresh-token.hash-algorithm:SHA-256}") String algorithm
    ) {
        try {
            MessageDigest.getInstance(algorithm);
            this.algorithm = algorithm;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Invalid hash algorithm for refresh tokens", e);
        }
    }

    /**
     * Хэширует raw-токен.
     */
    public String hash(String rawToken) {
        try {
            byte[] bytes = MessageDigest.getInstance(algorithm).digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException invalidAlgorithm) {
            throw new IllegalStateException("Refresh token hash algorithm unavailable", invalidAlgorithm);
        }
    }

}
