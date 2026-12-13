package com.otel.common.messaging;

/** RabbitMQ exchange, routing key ve kuyruk adları: servisler arası asenkron sözleşme. */
public final class Messaging {
    public static final String EXCHANGE = "otel.exchange";

    // Komutlar (reservation-service -> diğerleri)
    public static final String RK_ROOM_HOLD = "room.hold";
    public static final String RK_ROOM_RELEASE = "room.release";
    public static final String RK_PAYMENT_CHARGE = "payment.charge";
    public static final String RK_PAYMENT_REFUND = "payment.refund";

    // Sonuç olayları (diğerleri -> reservation-service)
    public static final String RK_ROOM_HOLD_RESULT = "room.hold.result";
    public static final String RK_PAYMENT_RESULT = "payment.result";
    public static final String RK_REFUND_RESULT = "payment.refund.result";

    public static final String Q_ROOM_HOLD = "room-service.room.hold";
    public static final String Q_ROOM_RELEASE = "room-service.room.release";
    public static final String Q_PAYMENT_CHARGE = "payment-service.payment.charge";
    public static final String Q_PAYMENT_REFUND = "payment-service.payment.refund";
    public static final String Q_RES_ROOM_HOLD_RESULT = "reservation-service.room.hold.result";
    public static final String Q_RES_PAYMENT_RESULT = "reservation-service.payment.result";
    public static final String Q_RES_REFUND_RESULT = "reservation-service.refund.result";

    private Messaging() {
    }
}
