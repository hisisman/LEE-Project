package com.otel.payment;

import com.otel.common.security.CurrentUser;
import com.otel.common.web.ApiException;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {
    private final PaymentRepository payments;

    public PaymentController(PaymentRepository payments) {
        this.payments = payments;
    }

    public record PaymentResponse(Long id, Long reservationId, Long userId, BigDecimal amount,
                                  BigDecimal refundedAmount, String status, String cardLast4,
                                  String failureReason, Instant createdAt, Instant updatedAt) {
        static PaymentResponse of(Payment p) {
            return new PaymentResponse(p.getId(), p.getReservationId(), p.getUserId(), p.getAmount(),
                    p.getRefundedAmount(), p.getStatus().name(), p.getCardLast4(), p.getFailureReason(),
                    p.getCreatedAt(), p.getUpdatedAt());
        }
    }

    /** Yönetici tüm ödemeleri, müşteri yalnızca kendi ödemelerini görür. */
    @GetMapping
    public List<PaymentResponse> list() {
        CurrentUser user = CurrentUser.get();
        List<Payment> list = user.isAdmin() ? payments.findAllByOrderByIdDesc()
                : payments.findByUserIdOrderByIdDesc(user.id());
        return list.stream().map(PaymentResponse::of).toList();
    }

    @GetMapping("/{id}")
    public PaymentResponse get(@PathVariable Long id) {
        return checkOwner(payments.findById(id).orElseThrow(() -> ApiException.notFound("Ödeme")));
    }

    @GetMapping("/by-reservation/{reservationId}")
    public PaymentResponse byReservation(@PathVariable Long reservationId) {
        return checkOwner(payments.findByReservationId(reservationId)
                .orElseThrow(() -> ApiException.notFound("Ödeme")));
    }

    private PaymentResponse checkOwner(Payment p) {
        CurrentUser user = CurrentUser.get();
        if (!user.isAdmin() && !user.id().equals(p.getUserId())) {
            throw ApiException.forbidden("Bu ödemeyi görüntüleme yetkiniz yok");
        }
        return PaymentResponse.of(p);
    }
}
