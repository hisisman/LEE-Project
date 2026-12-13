package com.otel.reservation;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "reservations")
public class Reservation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @Column(nullable = false)
    private Long userId;
    private String userEmail;

    @Column(nullable = false)
    private Long roomId;
    private String roomNumber;

    @Column(nullable = false)
    private LocalDate checkIn;
    @Column(nullable = false)
    private LocalDate checkOut;
    private int guests;
    private int nights;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ReservationStatus status = ReservationStatus.PENDING;

    private String failureReason;
    private Long paymentId;
    private BigDecimal refundAmount;
    private Integer refundRate;

    /** Ödeme sağlayıcısına iletilecek kart bilgisi (simüle token). Ödeme komutu gönderilince silinir. */
    private String paymentToken;
    private String cardLast4;

    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();

    protected Reservation() {
    }

    public Reservation(Long userId, String userEmail, Long roomId, String roomNumber, LocalDate checkIn,
                       LocalDate checkOut, int guests, int nights, BigDecimal totalAmount, String cardNumber) {
        this.userId = userId;
        this.userEmail = userEmail;
        this.roomId = roomId;
        this.roomNumber = roomNumber;
        this.checkIn = checkIn;
        this.checkOut = checkOut;
        this.guests = guests;
        this.nights = nights;
        this.totalAmount = totalAmount;
        this.paymentToken = cardNumber;
        this.cardLast4 = cardNumber != null && cardNumber.length() >= 4
                ? cardNumber.substring(cardNumber.length() - 4) : cardNumber;
    }

    public void transitionTo(ReservationStatus next) {
        if (!status.canTransitionTo(next)) {
            throw new IllegalStateException("Geçersiz durum geçişi: " + status + " -> " + next);
        }
        this.status = next;
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public String getUserEmail() { return userEmail; }
    public Long getRoomId() { return roomId; }
    public String getRoomNumber() { return roomNumber; }
    public LocalDate getCheckIn() { return checkIn; }
    public LocalDate getCheckOut() { return checkOut; }
    public int getGuests() { return guests; }
    public int getNights() { return nights; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public ReservationStatus getStatus() { return status; }
    public String getFailureReason() { return failureReason; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
    public Long getPaymentId() { return paymentId; }
    public void setPaymentId(Long paymentId) { this.paymentId = paymentId; }
    public BigDecimal getRefundAmount() { return refundAmount; }
    public void setRefundAmount(BigDecimal refundAmount) { this.refundAmount = refundAmount; }
    public Integer getRefundRate() { return refundRate; }
    public void setRefundRate(Integer refundRate) { this.refundRate = refundRate; }
    public String getPaymentToken() { return paymentToken; }
    public void clearPaymentToken() { this.paymentToken = null; }
    public String getCardLast4() { return cardLast4; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
