package com.otel.auth;

import com.otel.auth.Dtos.*;
import com.otel.common.security.CurrentUser;
import com.otel.common.web.ApiException;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class AuthController {
    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final TokenService tokens;

    public AuthController(UserRepository users, PasswordEncoder encoder, TokenService tokens) {
        this.users = users;
        this.encoder = encoder;
        this.tokens = tokens;
    }

    @PostMapping("/auth/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest req) {
        if (users.existsByEmailIgnoreCase(req.email())) {
            throw ApiException.conflict("EMAIL_EXISTS", "Bu e-posta ile kayıtlı bir kullanıcı var");
        }
        User user = users.save(new User(req.email().toLowerCase(), encoder.encode(req.password()),
                req.fullName(), User.Role.CUSTOMER));
        log.info("Yeni kullanıcı kaydı: id={} email={}", user.getId(), user.getEmail());
        return ResponseEntity.created(URI.create("/api/v1/users/" + user.getId())).body(UserResponse.of(user));
    }

    @PostMapping("/auth/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest req) {
        User user = users.findByEmailIgnoreCase(req.email())
                .filter(u -> encoder.matches(req.password(), u.getPasswordHash()))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                        "E-posta veya şifre hatalı"));
        log.info("Giriş başarılı: id={} role={}", user.getId(), user.getRole());
        return new TokenResponse(tokens.issue(user), "Bearer", tokens.ttlSeconds(), UserResponse.of(user));
    }

    @GetMapping("/auth/me")
    public UserResponse me() {
        CurrentUser cu = CurrentUser.get();
        return users.findById(cu.id()).map(UserResponse::of).orElseThrow(() -> ApiException.notFound("Kullanıcı"));
    }

    @GetMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    public List<UserResponse> list() {
        return users.findAll().stream().map(UserResponse::of).toList();
    }

    @PatchMapping("/users/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse updateRole(@PathVariable Long id, @Valid @RequestBody RoleUpdateRequest req) {
        User user = users.findById(id).orElseThrow(() -> ApiException.notFound("Kullanıcı"));
        user.setRole(req.role());
        log.info("Kullanıcı rolü değişti: id={} role={}", id, req.role());
        return UserResponse.of(users.save(user));
    }
}
