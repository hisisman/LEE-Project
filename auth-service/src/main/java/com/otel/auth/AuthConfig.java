package com.otel.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class AuthConfig {
    private static final Logger log = LoggerFactory.getLogger(AuthConfig.class);

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** Demo için başlangıç kullanıcıları. */
    @Bean
    public CommandLineRunner seedUsers(UserRepository users, PasswordEncoder encoder) {
        return args -> {
            if (!users.existsByEmailIgnoreCase("admin@otel.com")) {
                users.save(new User("admin@otel.com", encoder.encode("Admin123!"), "Otel Yöneticisi", User.Role.ADMIN));
                log.info("Varsayılan yönetici oluşturuldu: admin@otel.com");
            }
            if (!users.existsByEmailIgnoreCase("musteri@otel.com")) {
                users.save(new User("musteri@otel.com", encoder.encode("Musteri123!"), "Demo Müşteri", User.Role.CUSTOMER));
            }
        };
    }
}
