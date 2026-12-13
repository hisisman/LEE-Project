package com.otel.refund;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Serverless fonksiyon. İş mantığı durumsuz {@link Function} bean'leri olarak yazılmıştır:
 *  - Docker Compose içinde spring-cloud-function-web ile HTTP üzerinden (POST /calculateRefund),
 *  - AWS Lambda'da ise aynı jar, handler olarak
 *    org.springframework.cloud.function.adapter.aws.FunctionInvoker verilerek çalıştırılır.
 */
@SpringBootApplication
public class RefundFunctionApplication {
    private static final Logger log = LoggerFactory.getLogger(RefundFunctionApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(RefundFunctionApplication.class, args);
    }

    @Bean
    public Function<Message<RefundPolicy.RefundRequest>, Message<RefundPolicy.RefundResponse>> calculateRefund() {
        return message -> {
            message.getHeaders().forEach((k, v) -> {
                if ("x-correlation-id".equalsIgnoreCase(k) && v != null) {
                    MDC.put("correlationId", v.toString());
                }
            });
            try {
                RefundPolicy.RefundResponse response = RefundPolicy.calculate(message.getPayload());
                log.info("İade hesaplandı: {} -> {}", message.getPayload(), response);
                return MessageBuilder.withPayload(response).build();
            } finally {
                MDC.remove("correlationId");
            }
        };
    }

    @Bean
    public Supplier<List<RefundPolicy.Tier>> refundPolicy() {
        return () -> RefundPolicy.TIERS;
    }
}
