package com.otel.room;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class Dtos {
    private Dtos() {
    }

    /** v1 oda gösterimi: sade liste. */
    public record RoomV1(Long id, String number, String type, int capacity, BigDecimal pricePerNight) {
        static RoomV1 of(Room r) {
            return new RoomV1(r.getId(), r.getNumber(), r.getType().name(), r.getCapacity(), r.getPricePerNight());
        }
    }

    /** v2 oda gösterimi: açıklama, istenen tarih aralığında müsaitlik ve toplam fiyat. */
    public record RoomV2(Long id, String number, String type, int capacity, String description,
                         Price price, Availability availability) {
    }

    public record Price(BigDecimal perNight, String currency, Integer nights, BigDecimal total) {
    }

    public record Availability(LocalDate checkIn, LocalDate checkOut, Boolean available) {
    }

    public record PageV2<T>(List<T> items, int page, int size, long totalItems, int totalPages) {
    }

    public record RoomRequest(
            @NotBlank @Size(max = 10) String number,
            @NotNull Room.RoomType type,
            @Min(1) @Max(10) int capacity,
            @NotNull @DecimalMin(value = "1.00") BigDecimal pricePerNight,
            @Size(max = 255) String description) {
    }

    public record RoomDetail(Long id, String number, String type, int capacity, BigDecimal pricePerNight,
                             String description, boolean active) {
        static RoomDetail of(Room r) {
            return new RoomDetail(r.getId(), r.getNumber(), r.getType().name(), r.getCapacity(),
                    r.getPricePerNight(), r.getDescription(), r.isActive());
        }
    }

    public record Quote(Long roomId, String roomNumber, boolean available, int nights, BigDecimal pricePerNight,
                        BigDecimal totalPrice, int capacity) {
    }

    public record NightInfo(LocalDate date, Long reservationId) {
    }
}
