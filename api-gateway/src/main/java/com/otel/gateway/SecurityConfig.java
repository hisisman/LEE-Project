package com.otel.gateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * Gateway seviyesinde kimlik doğrulama: herkese açık uç noktalar dışında geçerli JWT zorunludur.
 * Rol bazlı yetkilendirme ilgili servis tarafından (@PreAuthorize) yapılır.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public ReactiveJwtDecoder jwtDecoder(@Value("${app.jwt.secret}") String secret) {
        SecretKeySpec key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        return NimbusReactiveJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    public SecurityWebFilterChain filterChain(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .cors(c -> {
                })
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .authorizeExchange(a -> a
                        .pathMatchers(HttpMethod.OPTIONS).permitAll()
                        .pathMatchers("/actuator/health/**", "/actuator/health", "/actuator/info").permitAll()
                        .pathMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/register").permitAll()
                        .pathMatchers(HttpMethod.GET, "/api/v1/rooms", "/api/v1/rooms/*", "/api/v1/rooms/*/quote",
                                "/api/v2/rooms", "/api/v1/refunds/policy").permitAll()
                        .anyExchange().authenticated())
                .oauth2ResourceServer(o -> o.jwt(j -> {
                }).authenticationEntryPoint((exchange, ex) -> writeError(exchange, HttpStatus.UNAUTHORIZED,
                        "UNAUTHORIZED", "Geçerli bir JWT gerekli")))
                .exceptionHandling(e -> e.accessDeniedHandler((exchange, ex) -> writeError(exchange,
                        HttpStatus.FORBIDDEN, "FORBIDDEN", "Bu işlem için yetkiniz yok")))
                .build();
    }

    static Mono<Void> writeError(ServerWebExchange exchange, HttpStatus status, String code, String detail) {
        String cid = String.valueOf(exchange.getAttributes().getOrDefault(CorrelationIdGlobalFilter.ATTR, ""));
        String body = """
                {"type":"https://otel.local/errors/%s","title":"%s","status":%d,"detail":"%s","instance":"%s","code":"%s","correlationId":"%s","timestamp":"%s"}"""
                .formatted(code.toLowerCase(), status.getReasonPhrase(), status.value(), detail,
                        exchange.getRequest().getPath().value(), code, cid, Instant.now());
        var response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }
}
