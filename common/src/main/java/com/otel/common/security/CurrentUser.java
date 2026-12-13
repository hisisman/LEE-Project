package com.otel.common.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** JWT içindeki kullanıcı bilgisine erişim. */
public record CurrentUser(Long id, String email, String role) {

    public boolean isAdmin() {
        return "ADMIN".equals(role);
    }

    public static CurrentUser get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Jwt jwt)) {
            return null;
        }
        return new CurrentUser(Long.valueOf(jwt.getSubject()), jwt.getClaimAsString("email"),
                jwt.getClaimAsString("role"));
    }
}
