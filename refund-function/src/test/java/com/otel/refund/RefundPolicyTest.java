package com.otel.refund;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RefundPolicyTest {
    private static final LocalDate CHECK_IN = LocalDate.of(2027, 1, 20);

    private RefundPolicy.RefundResponse calc(LocalDate cancel) {
        return RefundPolicy.calculate(new RefundPolicy.RefundRequest(1L, new BigDecimal("1000.00"), CHECK_IN, cancel));
    }

    @Test
    void fullRefundWhenSevenOrMoreDays() {
        var r = calc(CHECK_IN.minusDays(7));
        assertThat(r.refundRate()).isEqualTo(100);
        assertThat(r.refundAmount()).isEqualByComparingTo("1000.00");
    }

    @Test
    void halfRefundBetweenThreeAndSixDays() {
        assertThat(calc(CHECK_IN.minusDays(6)).refundAmount()).isEqualByComparingTo("500.00");
        assertThat(calc(CHECK_IN.minusDays(3)).refundRate()).isEqualTo(50);
    }

    @Test
    void noRefundWhenLessThanThreeDays() {
        assertThat(calc(CHECK_IN.minusDays(2)).refundAmount()).isEqualByComparingTo("0.00");
        assertThat(calc(CHECK_IN).refundRate()).isZero();
    }

    @Test
    void rejectsMissingAmount() {
        assertThatThrownBy(() -> RefundPolicy.calculate(new RefundPolicy.RefundRequest(1L, null, CHECK_IN, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
