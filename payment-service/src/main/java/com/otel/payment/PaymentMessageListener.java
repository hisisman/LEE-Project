package com.otel.payment;

import com.otel.common.messaging.Messages.*;
import com.otel.common.messaging.Messaging;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Saga katılımcısı: ödeme alma ve iade komutlarını tüketir, sonucu olay olarak yayınlar. */
@Component
public class PaymentMessageListener {
    private static final Logger log = LoggerFactory.getLogger(PaymentMessageListener.class);

    private final PaymentService service;
    private final RabbitTemplate rabbit;

    public PaymentMessageListener(PaymentService service, RabbitTemplate rabbit) {
        this.service = service;
        this.rabbit = rabbit;
    }

    @RabbitListener(queues = Messaging.Q_PAYMENT_CHARGE)
    public void onCharge(PaymentChargeCommand cmd) {
        log.info("Ödeme komutu alındı: rezervasyon={} tutar={}", cmd.reservationId(), cmd.amount());
        Payment p = service.charge(cmd.reservationId(), cmd.userId(), cmd.amount(), cmd.cardNumber());
        boolean ok = p.getStatus() != Payment.Status.FAILED;
        rabbit.convertAndSend(Messaging.EXCHANGE, Messaging.RK_PAYMENT_RESULT,
                new PaymentResult(cmd.reservationId(), ok, p.getId(), ok ? null : p.getFailureReason()));
    }

    @RabbitListener(queues = Messaging.Q_PAYMENT_REFUND)
    public void onRefund(RefundCommand cmd) {
        log.info("İade komutu alındı: rezervasyon={} tutar={}", cmd.reservationId(), cmd.amount());
        RefundResult result;
        try {
            BigDecimal refunded = service.refund(cmd.reservationId(), cmd.amount());
            result = new RefundResult(cmd.reservationId(), true, refunded, null);
        } catch (IllegalStateException e) {
            log.warn("İade yapılamadı: rezervasyon={} sebep={}", cmd.reservationId(), e.getMessage());
            result = new RefundResult(cmd.reservationId(), false, BigDecimal.ZERO, e.getMessage());
        }
        rabbit.convertAndSend(Messaging.EXCHANGE, Messaging.RK_REFUND_RESULT, result);
    }

    @Configuration
    static class Queues {
        @Bean
        Queue paymentChargeQueue() {
            return QueueBuilder.durable(Messaging.Q_PAYMENT_CHARGE).build();
        }

        @Bean
        Queue paymentRefundQueue() {
            return QueueBuilder.durable(Messaging.Q_PAYMENT_REFUND).build();
        }

        @Bean
        Binding paymentChargeBinding(Queue paymentChargeQueue, TopicExchange exchange) {
            return BindingBuilder.bind(paymentChargeQueue).to(exchange).with(Messaging.RK_PAYMENT_CHARGE);
        }

        @Bean
        Binding paymentRefundBinding(Queue paymentRefundQueue, TopicExchange exchange) {
            return BindingBuilder.bind(paymentRefundQueue).to(exchange).with(Messaging.RK_PAYMENT_REFUND);
        }
    }
}
