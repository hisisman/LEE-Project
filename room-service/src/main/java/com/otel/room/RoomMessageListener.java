package com.otel.room;

import com.otel.common.messaging.Messages.*;
import com.otel.common.messaging.Messaging;
import com.otel.common.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/** Saga katılımcısı: oda tutma ve (telafi) serbest bırakma komutlarını tüketir. */
@Component
public class RoomMessageListener {
    private static final Logger log = LoggerFactory.getLogger(RoomMessageListener.class);

    private final RoomService service;
    private final RabbitTemplate rabbit;

    public RoomMessageListener(RoomService service, RabbitTemplate rabbit) {
        this.service = service;
        this.rabbit = rabbit;
    }

    @RabbitListener(queues = Messaging.Q_ROOM_HOLD)
    public void onHold(RoomHoldCommand cmd) {
        log.info("Oda tutma komutu alındı: {}", cmd);
        RoomHoldResult result;
        try {
            service.hold(cmd.reservationId(), cmd.roomId(), cmd.checkIn(), cmd.checkOut());
            result = new RoomHoldResult(cmd.reservationId(), true, null);
        } catch (DataIntegrityViolationException e) {
            log.warn("Eşzamanlı çakışma: rezervasyon {} için oda tutulamadı", cmd.reservationId());
            result = new RoomHoldResult(cmd.reservationId(), false, "Seçilen tarihlerde oda dolu (eşzamanlı istek)");
        } catch (ApiException e) {
            log.warn("Oda tutulamadı: rezervasyon {} - {}", cmd.reservationId(), e.getMessage());
            result = new RoomHoldResult(cmd.reservationId(), false, e.getMessage());
        }
        rabbit.convertAndSend(Messaging.EXCHANGE, Messaging.RK_ROOM_HOLD_RESULT, result);
    }

    @RabbitListener(queues = Messaging.Q_ROOM_RELEASE)
    public void onRelease(RoomReleaseCommand cmd) {
        log.info("TELAFİ: oda serbest bırakma komutu alındı: {}", cmd);
        service.release(cmd.reservationId());
    }

    @Configuration
    static class Queues {
        @Bean
        Queue roomHoldQueue() {
            return QueueBuilder.durable(Messaging.Q_ROOM_HOLD).build();
        }

        @Bean
        Queue roomReleaseQueue() {
            return QueueBuilder.durable(Messaging.Q_ROOM_RELEASE).build();
        }

        @Bean
        Binding roomHoldBinding(Queue roomHoldQueue, TopicExchange exchange) {
            return BindingBuilder.bind(roomHoldQueue).to(exchange).with(Messaging.RK_ROOM_HOLD);
        }

        @Bean
        Binding roomReleaseBinding(Queue roomReleaseQueue, TopicExchange exchange) {
            return BindingBuilder.bind(roomReleaseQueue).to(exchange).with(Messaging.RK_ROOM_RELEASE);
        }
    }
}
