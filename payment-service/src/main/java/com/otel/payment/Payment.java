package com.otel.payment;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "payments")
public class Payment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Bir rezervasyon için tek ödeme kaydı: tekrar gelen mesajlarda çift tahsilatı engeller (idempotency). */
    @Column(nullable = false, unique = true)
    private Long reservationId;

    private Long userId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal refundedAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    private String cardLast4;
    private String failureReason;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();

    public enum Status { COMPLETED, FAILED, PARTIALLY_REFUNDED, REFUNDED }

    protected Payment() {
    }

    public Payment(Long reservationId, Long userId, BigDecimal amount, String cardLast4) {
        this.reservationId = reservationId;
        this.userId = userId;
        this.amount = amount;
        this.cardLast4 = cardLast4;
    }

    public void complete() {
        this.status = Status.COMPLETED;
        this.updatedAt = Instant.now();
    }

    public void fail(String reason) {
        this.status = Status.FAILED;
        this.failureReason = reason;
        this.updatedAt = Instant.now();
    }

    public void refund(BigDecimal value) {
        this.refundedAmount = this.refundedAmount.add(value);
        this.status = refundedAmount.compareTo(amount) >= 0 ? Status.REFUNDED
                : refundedAmount.signum() > 0 ? Status.PARTIALLY_REFUNDED : Status.COMPLETED;
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getReservationId() { return reservationId; }
    public Long getUserId() { return userId; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getRefundedAmount() { return refundedAmount; }
    public Status getStatus() { return status; }
    public String getCardLast4() { return cardLast4; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
