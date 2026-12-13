package com.otel.refund;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * İptal politikası (giriş tarihine kalan gün sayısına göre):
 *  - 7 gün ve fazlası : %100 iade
 *  - 3 - 6 gün        : %50 iade
 *  - 0 - 2 gün        : iade yok
 */
public final class RefundPolicy {

    public record RefundRequest(Long reservationId, BigDecimal totalAmount, LocalDate checkIn,
                                LocalDate cancellationDate) {
    }

    public record RefundResponse(Long reservationId, long daysBeforeCheckIn, int refundRate,
                                 BigDecimal refundAmount, String rule) {
    }

    public record Tier(int minDaysBefore, int refundRate, String description) {
    }

    public static final List<Tier> TIERS = List.of(
            new Tier(7, 100, "Girişe 7 gün veya daha fazla varsa tam iade"),
            new Tier(3, 50, "Girişe 3-6 gün varsa %50 iade"),
            new Tier(0, 0, "Girişe 3 günden az varsa iade yapılmaz"));

    private RefundPolicy() {
    }

    public static RefundResponse calculate(RefundRequest req) {
        if (req == null || req.totalAmount() == null || req.checkIn() == null) {
            throw new IllegalArgumentException("totalAmount ve checkIn zorunludur");
        }
        if (req.totalAmount().signum() < 0) {
            throw new IllegalArgumentException("totalAmount negatif olamaz");
        }
        LocalDate cancelDate = req.cancellationDate() != null ? req.cancellationDate() : LocalDate.now();
        long days = ChronoUnit.DAYS.between(cancelDate, req.checkIn());
        Tier tier = TIERS.stream().filter(t -> days >= t.minDaysBefore()).findFirst()
                .orElse(TIERS.get(TIERS.size() - 1));
        BigDecimal amount = req.totalAmount().multiply(BigDecimal.valueOf(tier.refundRate()))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return new RefundResponse(req.reservationId(), days, tier.refundRate(), amount, tier.description());
    }
}
