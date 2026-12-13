package com.otel.reservation;

import com.otel.common.security.CurrentUser;
import com.otel.reservation.Dtos.*;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/v1/reservations")
public class ReservationController {
    private final ReservationService service;

    public ReservationController(ReservationService service) {
        this.service = service;
    }

    /** Saga'yı başlatır. İşlem asenkron sürdüğü için 202 Accepted döner; durum GET ile izlenir. */
    @PostMapping
    @PreAuthorize("hasAnyRole('CUSTOMER','ADMIN')")
    public ResponseEntity<ReservationResponse> create(@Valid @RequestBody CreateReservationRequest req) {
        Reservation r = service.create(req, CurrentUser.get());
        return ResponseEntity.accepted().location(URI.create("/api/v1/reservations/" + r.getId()))
                .body(ReservationResponse.of(r, service.events(r.getId())));
    }

    @GetMapping
    public List<ReservationResponse> list(@RequestParam(required = false) ReservationStatus status) {
        return service.list(CurrentUser.get(), status).stream().map(r -> ReservationResponse.of(r, null)).toList();
    }

    @GetMapping("/{id}")
    public ReservationResponse get(@PathVariable Long id) {
        Reservation r = service.getAuthorized(id, CurrentUser.get());
        return ReservationResponse.of(r, service.events(id));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<CancelResponse> cancel(@PathVariable Long id) {
        return ResponseEntity.accepted().body(service.cancel(id, CurrentUser.get()));
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize("hasRole('ADMIN')")
    public ReservationResponse complete(@PathVariable Long id) {
        Reservation r = service.complete(id);
        return ReservationResponse.of(r, service.events(id));
    }

    @GetMapping("/stats")
    @PreAuthorize("hasRole('ADMIN')")
    public Stats stats() {
        return service.stats();
    }
}
