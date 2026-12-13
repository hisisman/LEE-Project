package com.otel.reservation;

import com.otel.common.messaging.Messages.*;
import com.otel.common.messaging.Messaging;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

/** Saga katılımcılarından gelen sonuç olaylarını dinler ve orkestratöre iletir. */
@Component
public class SagaListener {
    private static final Logger log = LoggerFactory.getLogger(SagaListener.class);
    private final ReservationService service;

    public SagaListener(ReservationService service) {
        this.service = service;
    }

    @RabbitListener(queues = Messaging.Q_RES_ROOM_HOLD_RESULT)
    public void roomHoldResult(RoomHoldResult msg) {
        log.info("Oda tutma sonucu alındı: {}", msg);
        service.onRoomHoldResult(msg);
    }

    @RabbitListener(queues = Messaging.Q_RES_PAYMENT_RESULT)
    public void paymentResult(PaymentResult msg) {
        log.info("Ödeme sonucu alındı: {}", msg);
        service.onPaymentResult(msg);
    }

    @RabbitListener(queues = Messaging.Q_RES_REFUND_RESULT)
    public void refundResult(RefundResult msg) {
        log.info("İade sonucu alındı: {}", msg);
        service.onRefundResult(msg);
    }

    @Configuration
    static class Queues {
        @Bean
        Queue resRoomHoldResultQueue() {
            return QueueBuilder.durable(Messaging.Q_RES_ROOM_HOLD_RESULT).build();
        }

        @Bean
        Queue resPaymentResultQueue() {
            return QueueBuilder.durable(Messaging.Q_RES_PAYMENT_RESULT).build();
        }

        @Bean
        Queue resRefundResultQueue() {
            return QueueBuilder.durable(Messaging.Q_RES_REFUND_RESULT).build();
        }

        @Bean
        Binding resRoomHoldResultBinding(Queue resRoomHoldResultQueue, TopicExchange exchange) {
            return BindingBuilder.bind(resRoomHoldResultQueue).to(exchange).with(Messaging.RK_ROOM_HOLD_RESULT);
        }

        @Bean
        Binding resPaymentResultBinding(Queue resPaymentResultQueue, TopicExchange exchange) {
            return BindingBuilder.bind(resPaymentResultQueue).to(exchange).with(Messaging.RK_PAYMENT_RESULT);
        }

        @Bean
        Binding resRefundResultBinding(Queue resRefundResultQueue, TopicExchange exchange) {
            return BindingBuilder.bind(resRefundResultQueue).to(exchange).with(Messaging.RK_REFUND_RESULT);
        }
    }
}
