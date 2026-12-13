package com.otel.reservation;

import com.otel.common.web.ApiException;
import com.otel.reservation.Dtos.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.LocalDate;

/**
 * Senkron servis çağrıları. Kullanıcıya anında yanıt verilmesi gereken iki durumda senkron iletişim seçilmiştir:
 *  1) Rezervasyon oluştururken fiyat/müsaitlik teklifi (room-service),
 *  2) İptalde iade tutarının hesaplanması (refund-function, serverless).
 * Korelasyon ID'si RestClientCustomizer ile otomatik eklenir.
 */
@Component
public class Clients {
    private final RestClient room;
    private final RestClient refund;

    public Clients(RestClient.Builder builder,
                   @Value("${app.services.room-url}") String roomUrl,
                   @Value("${app.services.refund-function-url}") String refundUrl) {
        this.room = builder.clone().baseUrl(roomUrl).build();
        this.refund = builder.clone().baseUrl(refundUrl).build();
    }

    public RoomQuote quote(Long roomId, LocalDate checkIn, LocalDate checkOut) {
        try {
            return room.get().uri("/internal/rooms/{id}/quote?checkIn={in}&checkOut={out}", roomId, checkIn, checkOut)
                    .retrieve().body(RoomQuote.class);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                throw ApiException.notFound("Oda");
            }
            if (e.getStatusCode().value() == 400) {
                throw ApiException.badRequest("INVALID_DATE_RANGE", "Tarih aralığı geçersiz");
            }
            throw unavailable("room-service");
        } catch (RestClientException e) {
            throw unavailable("room-service");
        }
    }

    public RefundCalcResponse calculateRefund(RefundCalcRequest req) {
        try {
            return refund.post().uri("/calculateRefund").contentType(MediaType.APPLICATION_JSON).body(req)
                    .retrieve().body(RefundCalcResponse.class);
        } catch (RestClientException e) {
            throw unavailable("refund-function");
        }
    }

    private static ApiException unavailable(String name) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                name + " şu anda yanıt vermiyor, lütfen tekrar deneyin");
    }
}
