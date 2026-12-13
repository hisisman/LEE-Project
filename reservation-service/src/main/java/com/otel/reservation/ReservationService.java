package com.otel.reservation;

import com.otel.common.messaging.Messages.*;
import com.otel.common.messaging.Messaging;
import com.otel.common.security.CurrentUser;
import com.otel.common.web.ApiException;
import com.otel.common.web.CorrelationId;
import com.otel.reservation.Dtos.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Rezervasyon Saga'sının orkestratörü.
 *
 * Rezervasyon oluşturma (asenkron):
 *   1. PENDING kaydı oluştur  -> room.hold komutu
 *   2. room.hold.result başarılı -> ROOM_HELD, payment.charge komutu
 *      başarısız             -> REJECTED (geri alınacak adım yok)
 *   3. payment.result başarılı  -> CONFIRMED
 *      başarısız             -> TELAFİ: room.release komutu, PAYMENT_FAILED
 *
 * İptal (asenkron):
 *   1. refund-function ile iade tutarını hesapla (senkron), CANCELLATION_PENDING -> payment.refund komutu
 *   2. payment.refund.result başarılı -> room.release, CANCELLED
 *      başarısız                 -> CONFIRMED'a geri dön
 */
@Service
public class ReservationService {
    private static final Logger log = LoggerFactory.getLogger(ReservationService.class);

    private final ReservationRepository reservations;
    private final SagaEventRepository events;
    private final Clients clients;
    private final RabbitTemplate rabbit;

    public ReservationService(ReservationRepository reservations, SagaEventRepository events, Clients clients,
                              RabbitTemplate rabbit) {
        this.reservations = reservations;
        this.events = events;
        this.clients = clients;
        this.rabbit = rabbit;
    }

    // ------------------------------------------------------------------ Komutlar (HTTP)

    public Reservation create(CreateReservationRequest req, CurrentUser user) {
        if (!req.checkOut().isAfter(req.checkIn())) {
            throw ApiException.badRequest("INVALID_DATE_RANGE", "Çıkış tarihi giriş tarihinden sonra olmalı");
        }
        if (ChronoUnit.DAYS.between(req.checkIn(), req.checkOut()) > 30) {
            throw ApiException.badRequest("INVALID_DATE_RANGE", "En fazla 30 gece rezerve edilebilir");
        }
        RoomQuote quote = clients.quote(req.roomId(), req.checkIn(), req.checkOut());
        if (req.guests() > quote.capacity()) {
            throw ApiException.badRequest("CAPACITY_EXCEEDED",
                    "Oda kapasitesi " + quote.capacity() + " kişidir");
        }
        if (!quote.available()) {
            throw ApiException.conflict("ROOM_NOT_AVAILABLE", "Seçilen tarih aralığında oda dolu");
        }
        Reservation r = reservations.save(new Reservation(user.id(), user.email(), req.roomId(), quote.roomNumber(),
                req.checkIn(), req.checkOut(), req.guests(), quote.nights(), quote.totalPrice(), req.cardNumber()));
        record(r.getId(), "RESERVATION_CREATED", "OK",
                "Rezervasyon oluşturuldu, toplam " + quote.totalPrice() + " TL (" + quote.nights() + " gece)");
        publish(Messaging.RK_ROOM_HOLD,
                new RoomHoldCommand(r.getId(), r.getRoomId(), r.getCheckIn(), r.getCheckOut()));
        record(r.getId(), "ROOM_HOLD_REQUESTED", "SENT", "room-service'e oda tutma komutu gönderildi");
        log.info("Saga başladı: rezervasyon={} oda={} {}..{}", r.getId(), r.getRoomNumber(), r.getCheckIn(),
                r.getCheckOut());
        return r;
    }

    public CancelResponse cancel(Long id, CurrentUser user) {
        Reservation r = getAuthorized(id, user);
        if (r.getStatus() != ReservationStatus.CONFIRMED) {
            throw ApiException.conflict("INVALID_STATE",
                    "Yalnızca onaylanmış rezervasyonlar iptal edilebilir (mevcut durum: " + r.getStatus() + ")");
        }
        if (LocalDate.now().isAfter(r.getCheckIn())) {
            throw ApiException.conflict("ALREADY_STARTED", "Konaklama başladıktan sonra iptal yapılamaz");
        }
        RefundCalcResponse calc = clients.calculateRefund(
                new RefundCalcRequest(r.getId(), r.getTotalAmount(), r.getCheckIn(), LocalDate.now()));
        r.transitionTo(ReservationStatus.CANCELLATION_PENDING);
        r.setRefundRate(calc.refundRate());
        r.setRefundAmount(calc.refundAmount());
        reservations.save(r);
        record(r.getId(), "REFUND_CALCULATED", "OK", "Serverless fonksiyon: %" + calc.refundRate() + " iade = "
                + calc.refundAmount() + " TL (" + calc.rule() + ")");
        publish(Messaging.RK_PAYMENT_REFUND,
                new RefundCommand(r.getId(), calc.refundAmount(), "Müşteri iptali"));
        record(r.getId(), "REFUND_REQUESTED", "SENT", "payment-service'e iade komutu gönderildi");
        return new CancelResponse(r.getId(), r.getStatus().name(), r.getTotalAmount(), calc.refundRate(),
                calc.refundAmount(), calc.daysBeforeCheckIn(), calc.rule());
    }

    @Transactional
    public Reservation complete(Long id) {
        Reservation r = reservations.findById(id).orElseThrow(() -> ApiException.notFound("Rezervasyon"));
        if (!r.getStatus().canTransitionTo(ReservationStatus.COMPLETED)) {
            throw ApiException.conflict("INVALID_STATE", "Yalnızca onaylanmış rezervasyon tamamlanabilir");
        }
        r.transitionTo(ReservationStatus.COMPLETED);
        record(r.getId(), "CHECKED_OUT", "OK", "Konaklama tamamlandı (yönetici)");
        return reservations.save(r);
    }

    // ------------------------------------------------------------------ Saga olay işleyicileri (RabbitMQ)

    @Transactional
    public void onRoomHoldResult(RoomHoldResult msg) {
        Reservation r = find(msg.reservationId());
        if (r == null || r.getStatus() != ReservationStatus.PENDING) {
            log.warn("Beklenmeyen/tekrarlanan oda sonucu yok sayıldı: {}", msg);
            return;
        }
        if (!msg.success()) {
            r.transitionTo(ReservationStatus.REJECTED);
            r.setFailureReason(msg.reason());
            r.clearPaymentToken();
            record(r.getId(), "ROOM_HOLD", "FAILED", msg.reason());
            log.warn("Saga sonlandı (REJECTED): rezervasyon={} sebep={}", r.getId(), msg.reason());
            return;
        }
        r.transitionTo(ReservationStatus.ROOM_HELD);
        record(r.getId(), "ROOM_HOLD", "OK", "Oda " + r.getRoomNumber() + " için geceler tutuldu");
        publish(Messaging.RK_PAYMENT_CHARGE,
                new PaymentChargeCommand(r.getId(), r.getUserId(), r.getTotalAmount(), r.getPaymentToken()));
        r.clearPaymentToken();
        record(r.getId(), "PAYMENT_REQUESTED", "SENT", "payment-service'e ödeme komutu gönderildi");
    }

    @Transactional
    public void onPaymentResult(PaymentResult msg) {
        Reservation r = find(msg.reservationId());
        if (r == null || r.getStatus() != ReservationStatus.ROOM_HELD) {
            log.warn("Beklenmeyen/tekrarlanan ödeme sonucu yok sayıldı: {}", msg);
            return;
        }
        r.setPaymentId(msg.paymentId());
        if (msg.success()) {
            r.transitionTo(ReservationStatus.CONFIRMED);
            record(r.getId(), "PAYMENT", "OK", "Ödeme alındı (ödeme #" + msg.paymentId() + ")");
            record(r.getId(), "RESERVATION_CONFIRMED", "OK", "Rezervasyon onaylandı");
            log.info("Saga tamamlandı (CONFIRMED): rezervasyon={}", r.getId());
            return;
        }
        // ---- TELAFİ (compensation): önceki adım olan oda tutmayı geri al ----
        record(r.getId(), "PAYMENT", "FAILED", msg.reason());
        publish(Messaging.RK_ROOM_RELEASE,
                new RoomReleaseCommand(r.getId(), "Ödeme başarısız: " + msg.reason()));
        record(r.getId(), "COMPENSATION_ROOM_RELEASE", "COMPENSATED",
                "Telafi: tutulan geceler serbest bırakıldı");
        r.transitionTo(ReservationStatus.PAYMENT_FAILED);
        r.setFailureReason(msg.reason());
        log.warn("Saga geri alındı (PAYMENT_FAILED): rezervasyon={} sebep={}", r.getId(), msg.reason());
    }

    @Transactional
    public void onRefundResult(RefundResult msg) {
        Reservation r = find(msg.reservationId());
        if (r == null || r.getStatus() != ReservationStatus.CANCELLATION_PENDING) {
            log.warn("Beklenmeyen/tekrarlanan iade sonucu yok sayıldı: {}", msg);
            return;
        }
        if (!msg.success()) {
            r.transitionTo(ReservationStatus.CONFIRMED);
            record(r.getId(), "REFUND", "FAILED", "İade yapılamadı, rezervasyon geçerliliğini koruyor: " + msg.reason());
            return;
        }
        r.setRefundAmount(msg.refundedAmount());
        record(r.getId(), "REFUND", "OK", msg.refundedAmount() + " TL iade edildi");
        publish(Messaging.RK_ROOM_RELEASE,
                new RoomReleaseCommand(r.getId(), "Rezervasyon iptal edildi"));
        record(r.getId(), "ROOM_RELEASE", "SENT", "Oda geceleri serbest bırakıldı");
        r.transitionTo(ReservationStatus.CANCELLED);
        record(r.getId(), "RESERVATION_CANCELLED", "OK", "Rezervasyon iptal edildi");
    }

    // ------------------------------------------------------------------ Sorgular

    public Reservation getAuthorized(Long id, CurrentUser user) {
        Reservation r = reservations.findById(id).orElseThrow(() -> ApiException.notFound("Rezervasyon"));
        if (!user.isAdmin() && !r.getUserId().equals(user.id())) {
            throw ApiException.forbidden("Bu rezervasyona erişim yetkiniz yok");
        }
        return r;
    }

    public List<SagaEvent> events(Long reservationId) {
        return events.findByReservationIdOrderByIdAsc(reservationId);
    }

    public List<Reservation> list(CurrentUser user, ReservationStatus status) {
        List<Reservation> list = user.isAdmin()
                ? (status == null ? reservations.findAllByOrderByIdDesc() : reservations.findByStatusOrderByIdDesc(status))
                : reservations.findByUserIdOrderByIdDesc(user.id());
        if (!user.isAdmin() && status != null) {
            list = list.stream().filter(r -> r.getStatus() == status).toList();
        }
        return list;
    }

    public Stats stats() {
        List<Reservation> all = reservations.findAll();
        Map<String, Long> byStatus = new TreeMap<>();
        for (ReservationStatus s : ReservationStatus.values()) {
            byStatus.put(s.name(), 0L);
        }
        BigDecimal revenue = BigDecimal.ZERO;
        BigDecimal refunded = BigDecimal.ZERO;
        for (Reservation r : all) {
            byStatus.merge(r.getStatus().name(), 1L, Long::sum);
            if (r.getStatus() == ReservationStatus.CONFIRMED || r.getStatus() == ReservationStatus.COMPLETED) {
                revenue = revenue.add(r.getTotalAmount());
            }
            if (r.getStatus() == ReservationStatus.CANCELLED && r.getRefundAmount() != null) {
                revenue = revenue.add(r.getTotalAmount().subtract(r.getRefundAmount()));
                refunded = refunded.add(r.getRefundAmount());
            }
        }
        return new Stats(all.size(), byStatus, revenue, refunded);
    }

    /**
     * Mesajı DB işlemi commit edildikten sonra yayınlar. Aksi halde bir sonraki adımın yanıtı,
     * bu adımın durum değişikliği henüz görünmeden gelebilir (yarış durumu).
     */
    private void publish(String routingKey, Object message) {
        String cid = CorrelationId.current();
        Runnable send = () -> {
            CorrelationId.set(cid);
            rabbit.convertAndSend(Messaging.EXCHANGE, routingKey, message);
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }

    private Reservation find(Long id) {
        return reservations.findById(id).orElse(null);
    }

    private void record(Long reservationId, String step, String outcome, String message) {
        events.save(new SagaEvent(reservationId, step, outcome, message, CorrelationId.current()));
    }
}
