package com.otel.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Simüle ödeme sağlayıcısı. Kurallar (demo / test için):
 *  - 4000000000000002 numaralı kart her zaman reddedilir (yetersiz bakiye),
 *  - 16 haneli olmayan kart numarası reddedilir,
 *  - tek işlemde limit (varsayılan 50.000 TL) aşılırsa reddedilir.
 */
@Service
public class PaymentService {
    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    public static final String DECLINED_CARD = "4000000000000002";

    private final PaymentRepository payments;
    private final BigDecimal limit;

    public PaymentService(PaymentRepository payments, @Value("${app.payment.limit:50000}") BigDecimal limit) {
        this.payments = payments;
        this.limit = limit;
    }

    @Transactional
    public Payment charge(Long reservationId, Long userId, BigDecimal amount, String cardNumber) {
        var existing = payments.findByReservationId(reservationId);
        if (existing.isPresent()) {
            log.info("Rezervasyon {} için ödeme zaten işlenmiş (idempotent), durum={}", reservationId,
                    existing.get().getStatus());
            return existing.get();
        }
        String card = cardNumber == null ? "" : cardNumber.replaceAll("\\s", "");
        String last4 = card.length() >= 4 ? card.substring(card.length() - 4) : card;
        Payment p = new Payment(reservationId, userId, amount, last4);
        String reason = declineReason(card, amount);
        if (reason == null) {
            p.complete();
            log.info("Ödeme alındı: rezervasyon={} tutar={} kart=****{}", reservationId, amount, last4);
        } else {
            p.fail(reason);
            log.warn("Ödeme reddedildi: rezervasyon={} tutar={} sebep={}", reservationId, amount, reason);
        }
        return payments.save(p);
    }

    String declineReason(String card, BigDecimal amount) {
        if (!card.matches("\\d{16}")) {
            return "Geçersiz kart numarası";
        }
        if (DECLINED_CARD.equals(card)) {
            return "Kart reddedildi: yetersiz bakiye";
        }
        if (amount.compareTo(limit) > 0) {
            return "Tek işlem limiti aşıldı";
        }
        return null;
    }

    /** İade: iptal politikasına göre hesaplanan tutar kadar (kısmi olabilir). */
    @Transactional
    public BigDecimal refund(Long reservationId, BigDecimal amount) {
        Payment p = payments.findByReservationId(reservationId)
                .orElseThrow(() -> new IllegalStateException("Rezervasyon için ödeme kaydı yok"));
        if (p.getStatus() == Payment.Status.FAILED) {
            throw new IllegalStateException("Başarısız ödeme iade edilemez");
        }
        BigDecimal refundable = p.getAmount().subtract(p.getRefundedAmount());
        BigDecimal value = amount.min(refundable).max(BigDecimal.ZERO);
        p.refund(value);
        log.info("İade yapıldı: rezervasyon={} iade={} toplam iade={}", reservationId, value, p.getRefundedAmount());
        payments.save(p);
        return value;
    }
}
