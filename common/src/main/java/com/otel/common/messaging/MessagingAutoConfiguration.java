package com.otel.common.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.otel.common.web.CorrelationId;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.ContainerCustomizer;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.amqp.RabbitTemplateCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * RabbitMQ ortak ayarları: JSON mesaj dönüştürücü, ortak topic exchange ve
 * korelasyon ID'sinin mesaj başlığı olarak taşınması (yayınlarken ekle, tüketirken MDC'ye koy).
 */
@AutoConfiguration(after = RabbitAutoConfiguration.class)
@ConditionalOnClass(ConnectionFactory.class)
@ConditionalOnBean(ConnectionFactory.class)
public class MessagingAutoConfiguration {

    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter(objectMapper);
        converter.setAlwaysConvertToInferredType(true);
        return converter;
    }

    @Bean
    public TopicExchange otelExchange() {
        return new TopicExchange(Messaging.EXCHANGE, true, false);
    }

    @Bean
    public RabbitTemplateCustomizer correlationRabbitTemplateCustomizer() {
        return template -> template.addBeforePublishPostProcessors(message -> {
            message.getMessageProperties().setHeader(CorrelationId.HEADER, CorrelationId.currentOrNew());
            return message;
        });
    }

    /** Boot'un listener container fabrikasına uygulanır: mesaj başlığındaki korelasyon ID'sini MDC'ye koyar. */
    @Bean
    public ContainerCustomizer<SimpleMessageListenerContainer> correlationContainerCustomizer() {
        return container -> container.setAfterReceivePostProcessors(message -> {
            Object id = message.getMessageProperties().getHeaders().get(CorrelationId.HEADER);
            CorrelationId.set(id != null ? id.toString() : null);
            return message;
        });
    }
}
