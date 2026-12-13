package com.otel.reservation;

import org.junit.jupiter.api.Test;

import static com.otel.reservation.ReservationStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

class ReservationStatusTest {

    @Test
    void happyPathTransitionsAreAllowed() {
        assertThat(PENDING.canTransitionTo(ROOM_HELD)).isTrue();
        assertThat(ROOM_HELD.canTransitionTo(CONFIRMED)).isTrue();
        assertThat(CONFIRMED.canTransitionTo(CANCELLATION_PENDING)).isTrue();
        assertThat(CANCELLATION_PENDING.canTransitionTo(CANCELLED)).isTrue();
        assertThat(CONFIRMED.canTransitionTo(COMPLETED)).isTrue();
    }

    @Test
    void compensationPathIsAllowed() {
        assertThat(ROOM_HELD.canTransitionTo(PAYMENT_FAILED)).isTrue();
        assertThat(PENDING.canTransitionTo(REJECTED)).isTrue();
    }

    @Test
    void illegalTransitionsAreRejected() {
        assertThat(PENDING.canTransitionTo(CONFIRMED)).isFalse();
        assertThat(CANCELLED.canTransitionTo(CONFIRMED)).isFalse();
        assertThat(PAYMENT_FAILED.isFinal()).isTrue();
        assertThat(COMPLETED.canTransitionTo(CANCELLATION_PENDING)).isFalse();
    }
}
