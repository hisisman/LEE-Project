package com.otel.room;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Demo için başlangıç odaları. */
@Component
public class DataSeeder implements CommandLineRunner {
    private final RoomRepository rooms;

    public DataSeeder(RoomRepository rooms) {
        this.rooms = rooms;
    }

    @Override
    public void run(String... args) {
        if (rooms.count() > 0) {
            return;
        }
        rooms.save(new Room("101", Room.RoomType.SINGLE, 1, new BigDecimal("1200.00"), "Tek kişilik, bahçe manzaralı"));
        rooms.save(new Room("102", Room.RoomType.DOUBLE, 2, new BigDecimal("1800.00"), "Çift kişilik, balkonlu"));
        rooms.save(new Room("103", Room.RoomType.DOUBLE, 2, new BigDecimal("1950.00"), "Çift kişilik, deniz manzaralı"));
        rooms.save(new Room("201", Room.RoomType.FAMILY, 4, new BigDecimal("2800.00"), "Aile odası, iki yatak odası"));
        rooms.save(new Room("301", Room.RoomType.SUITE, 3, new BigDecimal("4500.00"), "Süit, jakuzili"));
    }
}
