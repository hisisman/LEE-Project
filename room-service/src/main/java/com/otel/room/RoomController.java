package com.otel.room;

import com.otel.room.Dtos.*;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@RestController
public class RoomController {
    private final RoomService service;

    public RoomController(RoomService service) {
        this.service = service;
    }

    // ---------- v1: sade oda listesi ----------
    @GetMapping("/api/v1/rooms")
    public List<RoomV1> listV1() {
        return service.activeRooms().stream().map(RoomV1::of).toList();
    }

    // ---------- v2: sayfalama + tarih aralığına göre müsaitlik + toplam fiyat ----------
    @GetMapping("/api/v2/rooms")
    public PageV2<RoomV2> listV2(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkIn,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOut,
            @RequestParam(required = false) Integer guests,
            @RequestParam(defaultValue = "false") boolean onlyAvailable,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        boolean hasRange = checkIn != null || checkOut != null;
        if (hasRange) {
            RoomService.validateRange(checkIn, checkOut);
        }
        if (page < 0 || size < 1 || size > 100) {
            throw com.otel.common.web.ApiException.badRequest("INVALID_PAGE", "page >= 0 ve 1 <= size <= 100 olmalı");
        }
        Set<Long> booked = hasRange ? new HashSet<>(service.bookedRoomIds(checkIn, checkOut)) : Set.of();
        Integer nights = hasRange ? (int) ChronoUnit.DAYS.between(checkIn, checkOut) : null;

        List<RoomV2> all = service.activeRooms().stream()
                .filter(r -> guests == null || r.getCapacity() >= guests)
                .map(r -> new RoomV2(r.getId(), r.getNumber(), r.getType().name(), r.getCapacity(), r.getDescription(),
                        new Price(r.getPricePerNight(), "TRY", nights,
                                nights == null ? null : r.getPricePerNight().multiply(BigDecimal.valueOf(nights))),
                        new Availability(checkIn, checkOut, hasRange ? !booked.contains(r.getId()) : null)))
                .filter(r -> !onlyAvailable || !Boolean.FALSE.equals(r.availability().available()))
                .toList();
        int from = Math.min(page * size, all.size());
        int to = Math.min(from + size, all.size());
        return new PageV2<>(all.subList(from, to), page, size, all.size(), (int) Math.ceil(all.size() / (double) size));
    }

    @GetMapping("/api/v1/rooms/{id}")
    public RoomDetail get(@PathVariable Long id) {
        return RoomDetail.of(service.get(id));
    }

    @GetMapping("/api/v1/rooms/{id}/quote")
    public Quote quote(@PathVariable Long id,
                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkIn,
                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOut) {
        return service.quote(id, checkIn, checkOut);
    }

    // ---------- Yönetici uç noktaları ----------
    @PostMapping("/api/v1/rooms")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<RoomDetail> create(@Valid @RequestBody RoomRequest req) {
        Room room = service.create(req);
        return ResponseEntity.created(URI.create("/api/v1/rooms/" + room.getId())).body(RoomDetail.of(room));
    }

    @PutMapping("/api/v1/rooms/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public RoomDetail update(@PathVariable Long id, @Valid @RequestBody RoomRequest req) {
        return RoomDetail.of(service.update(id, req));
    }

    @DeleteMapping("/api/v1/rooms/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.deactivate(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/v1/rooms/{id}/occupancy")
    @PreAuthorize("hasRole('ADMIN')")
    public List<NightInfo> occupancy(@PathVariable Long id,
                                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.occupancy(id, from, to);
    }

    // ---------- Servisler arası (senkron, gateway'e açık değil) ----------
    @GetMapping("/internal/rooms/{id}/quote")
    public Quote internalQuote(@PathVariable Long id,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkIn,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOut) {
        return service.quote(id, checkIn, checkOut);
    }
}
