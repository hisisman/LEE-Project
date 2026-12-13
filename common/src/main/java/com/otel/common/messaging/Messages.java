package com.otel.common.messaging;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Saga adımlarında taşınan mesajlar. */
public final class Messages {
    private Messages() {
    }

    /** Oda için tarih aralığındaki gecelerin tutulması komutu. */
    public record RoomHoldCommand(Long reservationId, Long roomId, LocalDate checkIn, LocalDate checkOut) {
    }

    public record RoomHoldResult(Long reservationId, boolean success, String reason) {
    }

    /** Telafi (compensation): tutulan gecelerin serbest bırakılması. */
    public record RoomReleaseCommand(Long reservationId, String reason) {
    }

    public record PaymentChargeCommand(Long reservationId, Long userId, BigDecimal amount, String cardNumber) {
    }

    public record PaymentResult(Long reservationId, boolean success, Long paymentId, String reason) {
    }

    /** Telafi / iptal: ödemenin tamamen veya kısmen iadesi. */
    public record RefundCommand(Long reservationId, BigDecimal amount, String reason) {
    }

    public record RefundResult(Long reservationId, boolean success, BigDecimal refundedAmount, String reason) {
    }
}
