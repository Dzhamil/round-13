package com.round13.backend.module.auth.phone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static com.round13.backend.module.auth.phone.PhoneVerificationException.Reason;

final class HttpPhoneVerificationGateway implements PhoneVerificationGateway {
    private static final String VERIFICATIONS = "/v1/verifications";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(2);

    private final HttpClient client;
    private final URI endpoint;
    private final ObjectMapper json;

    HttpPhoneVerificationGateway(HttpClient client, URI endpoint, ObjectMapper json) {
        this.client = client;
        this.endpoint = endpoint;
        this.json = json;
    }

    @Override
    public Challenge start(Binding binding, Instant operationExpiresAt, UUID idempotencyKey) {
        var body = fields(binding);
        var operationExpiry = operationExpiresAt.truncatedTo(ChronoUnit.MICROS);
        body.put("operationExpiresAt", operationExpiry.toString());
        var response = post(VERIFICATIONS, idempotencyKey, body, 202);
        try {
            requireBinding(response, binding, "PENDING");
            var expiresAt = Instant.parse(field(response, "expiresAt"));
            if (expiresAt.isAfter(operationExpiry)) {
                throw new IllegalArgumentException();
            }
            return new Challenge(uuid(response, "verificationId"), expiresAt,
                    Instant.parse(field(response, "resendAvailableAt")));
        } catch (RuntimeException invalidResponse) {
            throw unavailable();
        }
    }

    @Override
    public Proof verify(Binding binding, UUID verificationId, String code, UUID idempotencyKey) {
        var body = fields(binding);
        body.put("code", code);
        var response = post(VERIFICATIONS + "/" + verificationId + "/verify", idempotencyKey, body, 200);
        try {
            requireBinding(response, binding, "VERIFIED");
            if (!verificationId.equals(uuid(response, "verificationId"))) {
                throw new IllegalArgumentException();
            }
            var proof = new Proof(verificationId, uuid(response, "proofId"),
                    Instant.parse(field(response, "verifiedAt")), Instant.parse(field(response, "proofExpiresAt")));
            if (!proof.proofExpiresAt().isAfter(proof.verifiedAt())) {
                throw new IllegalArgumentException();
            }
            return proof;
        } catch (RuntimeException invalidResponse) {
            throw unavailable();
        }
    }

    private JsonNode post(String path, UUID key, Map<String, String> body, int expectedStatus) {
        try {
            var request = HttpRequest.newBuilder(endpoint.resolve(path))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header("Idempotency-Key", key.toString())
                    .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body)))
                    .build();
            var response = send(request);
            if (response.statusCode() == 503) {
                throw unavailable();
            }
            var payload = json.readTree(response.body());
            if (response.statusCode() != expectedStatus) {
                throw translate(response.statusCode(), payload.path("code").asText());
            }
            return payload;
        } catch (IOException invalidOrUnavailable) {
            throw unavailable();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw unavailable();
        }
    }

    private HttpResponse<byte[]> send(HttpRequest request) throws IOException, InterruptedException {
        try {
            var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 503 || response.headers().firstValue("Retry-After").isPresent()) {
                return response;
            }
        } catch (IOException ignored) {
            // The stable request key makes an ambiguous response safe to replay.
        }
        Thread.sleep(ThreadLocalRandom.current().nextLong(40, 121));
        return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
    }

    private static PhoneVerificationException translate(int status, String code) {
        var reason = switch (status) {
            case 409 -> Reason.CONFLICT;
            case 410 -> Reason.EXPIRED;
            case 422 -> "INVALID_CODE".equals(code) ? Reason.INVALID_CODE : Reason.UNAVAILABLE;
            case 429 -> "ATTEMPTS_EXHAUSTED".equals(code) ? Reason.ATTEMPTS_EXHAUSTED : Reason.RATE_LIMITED;
            default -> Reason.UNAVAILABLE;
        };
        return new PhoneVerificationException(reason);
    }

    private static Map<String, String> fields(Binding binding) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("operationId", binding.operationId().toString());
        body.put("bindingId", binding.bindingId().toString());
        body.put("phone", binding.phone());
        body.put("purpose", binding.purpose().name());
        return body;
    }

    private static void requireBinding(JsonNode response, Binding binding, String status) {
        fields(binding).forEach((key, value) -> {
            if (!value.equals(field(response, key))) {
                throw new IllegalArgumentException();
            }
        });
        if (!status.equals(field(response, "status"))) {
            throw new IllegalArgumentException();
        }
    }

    private static UUID uuid(JsonNode response, String key) {
        String raw = field(response, key);
        UUID id = UUID.fromString(raw);
        if (!id.toString().equals(raw)) {
            throw new IllegalArgumentException();
        }
        return id;
    }

    private static String field(JsonNode response, String key) {
        var value = response.path(key);
        if (!value.isTextual()) {
            throw new IllegalArgumentException();
        }
        return value.textValue();
    }

    private static PhoneVerificationException unavailable() {
        return new PhoneVerificationException(Reason.UNAVAILABLE);
    }
}
