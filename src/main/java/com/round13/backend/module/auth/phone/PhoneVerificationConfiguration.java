package com.round13.backend.module.auth.phone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
class PhoneVerificationConfiguration {
    @Bean
    @ConditionalOnProperty("app.phone-verification.endpoint")
    PhoneVerificationGateway phoneVerificationGateway(
            @Value("${app.phone-verification.endpoint}") URI endpoint,
            @Value("${app.phone-verification.ssl-bundle:phone-verification}") String bundle,
            SslBundles sslBundles,
            ObjectMapper json
    ) {
        if (!"https".equals(endpoint.getScheme()) || endpoint.getHost() == null || endpoint.getUserInfo() != null) {
            throw new IllegalArgumentException("Phone verification requires a private HTTPS endpoint");
        }
        var client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(700))
                .sslContext(sslBundles.getBundle(bundle).createSslContext())
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        return new HttpPhoneVerificationGateway(client, endpoint, json);
    }
}
