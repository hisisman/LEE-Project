package com.otel.reservation;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Rezervasyonun durum makinesi. İzin verilen geçişler burada tanımlıdır;
 * izin verilmeyen bir geçiş denemesi IllegalStateException fırlatır.
 *
 * PENDING --oda tutuldu--> ROOM_HELD --ödeme alındı--> CONFIRMED --çıkış--> COMPLETED
 * PENDING --oda dolu--> REJECTED
 * ROOM_HELD --ödeme başarısız / telafi: oda serbest--> PAYMENT_FAILED
 * CONFIRMED --iptal talebi--> CANCELLATION_PENDING --iade + oda serbest--> CANCELLED
 * CANCELLATION_PENDING --iade başarısız--> CONFIRMED
 */
public enum ReservationStatus {
    PENDING, ROOM_HELD, CONFIRMED, REJECTED, PAYMENT_FAILED, CANCELLATION_PENDING, CANCELLED, COMPLETED;

    private static final Map<ReservationStatus, Set<ReservationStatus>> TRANSITIONS = Map.of(
            PENDING, EnumSet.of(ROOM_HELD, REJECTED),
            ROOM_HELD, EnumSet.of(CONFIRMED, PAYMENT_FAILED),
            CONFIRMED, EnumSet.of(CANCELLATION_PENDING, COMPLETED),
            CANCELLATION_PENDING, EnumSet.of(CANCELLED, CONFIRMED),
            REJECTED, EnumSet.noneOf(ReservationStatus.class),
            PAYMENT_FAILED, EnumSet.noneOf(ReservationStatus.class),
            CANCELLED, EnumSet.noneOf(ReservationStatus.class),
            COMPLETED, EnumSet.noneOf(ReservationStatus.class));

    public boolean canTransitionTo(ReservationStatus next) {
        return TRANSITIONS.get(this).contains(next);
    }

    public boolean isFinal() {
        return TRANSITIONS.get(this).isEmpty();
    }
}
