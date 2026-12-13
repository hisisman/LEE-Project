package com.otel.reservation;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class Dtos {
    private Dtos() {
    }

    public record CreateReservationRequest(
            @NotNull Long roomId,
            @NotNull @FutureOrPresent(message = "Giriş tarihi bugünden önce olamaz") LocalDate checkIn,
            @NotNull LocalDate checkOut,
            @Min(1) @Max(10) int guests,
            @NotBlank @Pattern(regexp = "\\d{16}", message = "Kart numarası 16 haneli olmalı") String cardNumber) {
    }

    public record SagaEventResponse(String step, String outcome, String message, String correlationId,
                                    Instant createdAt) {
        static SagaEventResponse of(SagaEvent e) {
            return new SagaEventResponse(e.getStep(), e.getOutcome(), e.getMessage(), e.getCorrelationId(),
                    e.getCreatedAt());
        }
    }

    public record ReservationResponse(Long id, Long userId, String userEmail, Long roomId, String roomNumber,
                                      LocalDate checkIn, LocalDate checkOut, int guests, int nights,
                                      BigDecimal totalAmount, String status, String failureReason, Long paymentId,
                                      BigDecimal refundAmount, Integer refundRate, String cardLast4,
                                      Instant createdAt, Instant updatedAt, List<SagaEventResponse> events) {
        static ReservationResponse of(Reservation r, List<SagaEvent> events) {
            return new ReservationResponse(r.getId(), r.getUserId(), r.getUserEmail(), r.getRoomId(),
                    r.getRoomNumber(), r.getCheckIn(), r.getCheckOut(), r.getGuests(), r.getNights(),
                    r.getTotalAmount(), r.getStatus().name(), r.getFailureReason(), r.getPaymentId(),
                    r.getRefundAmount(), r.getRefundRate(), r.getCardLast4(), r.getCreatedAt(), r.getUpdatedAt(),
                    events == null ? null : events.stream().map(SagaEventResponse::of).toList());
        }
    }

    public record CancelResponse(Long reservationId, String status, BigDecimal totalAmount, int refundRate,
                                 BigDecimal refundAmount, long daysBeforeCheckIn, String rule) {
    }

    public record Stats(long total, Map<String, Long> byStatus, BigDecimal confirmedRevenue,
                        BigDecimal refundedTotal) {
    }

    // ---- Diğer servislerden gelen senkron yanıtlar ----
    public record RoomQuote(Long roomId, String roomNumber, boolean available, int nights, BigDecimal pricePerNight,
                            BigDecimal totalPrice, int capacity) {
    }

    public record RefundCalcRequest(Long reservationId, BigDecimal totalAmount, LocalDate checkIn,
                                    LocalDate cancellationDate) {
    }

    public record RefundCalcResponse(Long reservationId, long daysBeforeCheckIn, int refundRate,
                                     BigDecimal refundAmount, String rule) {
    }
}
