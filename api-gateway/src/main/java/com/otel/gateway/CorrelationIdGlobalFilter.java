package com.otel.gateway;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * Her isteğe korelasyon ID'si atar (istemci göndermişse onu kullanır), arka servislere başlık olarak iletir,
 * yanıta ekler ve isteği loglar. WebFilter olarak güvenlik filtresinden önce çalışır; böylece 401 yanıtları da ID taşır.
 */
@Component
public class CorrelationIdGlobalFilter implements WebFilter, Ordered {
    public static final String HEADER = "X-Correlation-Id";
    public static final String ATTR = "correlationId";
    private static final Logger log = LoggerFactory.getLogger(CorrelationIdGlobalFilter.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String incoming = exchange.getRequest().getHeaders().getFirst(HEADER);
        String cid = (incoming == null || incoming.isBlank()) ? UUID.randomUUID().toString() : incoming;
        ServerHttpRequest request = exchange.getRequest().mutate().headers(h -> h.set(HEADER, cid)).build();
        ServerWebExchange mutated = exchange.mutate().request(request).build();
        mutated.getAttributes().put(ATTR, cid);
        mutated.getResponse().getHeaders().set(HEADER, cid);
        long start = System.currentTimeMillis();
        return chain.filter(mutated).doFinally(signal -> {
            MDC.put(ATTR, cid);
            try {
                if (!request.getPath().value().startsWith("/actuator")) {
                    log.info("{} {} -> {} ({} ms)", request.getMethod(), request.getPath().value(),
                            mutated.getResponse().getStatusCode(), System.currentTimeMillis() - start);
                }
            } finally {
                MDC.remove(ATTR);
            }
        });
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

}
