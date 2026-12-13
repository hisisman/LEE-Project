package com.otel.room;

import com.otel.common.web.ApiException;
import com.otel.room.Dtos.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Service
public class RoomService {
    private static final Logger log = LoggerFactory.getLogger(RoomService.class);
    public static final int MAX_NIGHTS = 30;

    private final RoomRepository rooms;
    private final RoomNightRepository nights;

    public RoomService(RoomRepository rooms, RoomNightRepository nights) {
        this.rooms = rooms;
        this.nights = nights;
    }

    public static void validateRange(LocalDate checkIn, LocalDate checkOut) {
        if (checkIn == null || checkOut == null) {
            throw ApiException.badRequest("INVALID_DATE_RANGE", "Giriş ve çıkış tarihi birlikte verilmeli");
        }
        if (!checkOut.isAfter(checkIn)) {
            throw ApiException.badRequest("INVALID_DATE_RANGE", "Çıkış tarihi giriş tarihinden sonra olmalı");
        }
        if (ChronoUnit.DAYS.between(checkIn, checkOut) > MAX_NIGHTS) {
            throw ApiException.badRequest("INVALID_DATE_RANGE", "En fazla " + MAX_NIGHTS + " gece rezerve edilebilir");
        }
    }

    public Room get(Long id) {
        return rooms.findById(id).orElseThrow(() -> ApiException.notFound("Oda"));
    }

    public List<Room> activeRooms() {
        return rooms.findByActiveTrueOrderByNumber();
    }

    public List<Long> bookedRoomIds(LocalDate checkIn, LocalDate checkOut) {
        return nights.bookedRoomIds(checkIn, checkOut);
    }

    public Quote quote(Long roomId, LocalDate checkIn, LocalDate checkOut) {
        validateRange(checkIn, checkOut);
        Room room = get(roomId);
        int n = (int) ChronoUnit.DAYS.between(checkIn, checkOut);
        boolean available = room.isActive() && !nights.anyBooked(roomId, checkIn, checkOut);
        return new Quote(room.getId(), room.getNumber(), available, n, room.getPricePerNight(),
                room.getPricePerNight().multiply(BigDecimal.valueOf(n)), room.getCapacity());
    }

    /**
     * Saga adımı: tarih aralığındaki her geceyi rezervasyona ayırır. Aynı rezervasyon için tekrar
     * gelirse (mesaj tekrarı) idempotent davranır. Çakışma varsa UNIQUE kısıt ihlali fırlatılır.
     */
    @Transactional
    public void hold(Long reservationId, Long roomId, LocalDate checkIn, LocalDate checkOut) {
        if (!nights.findByReservationId(reservationId).isEmpty()) {
            log.info("Rezervasyon {} için geceler zaten tutulmuş (idempotent)", reservationId);
            return;
        }
        Room room = get(roomId);
        if (!room.isActive()) {
            throw ApiException.conflict("ROOM_INACTIVE", "Oda satışa kapalı");
        }
        if (nights.anyBooked(roomId, checkIn, checkOut)) {
            throw ApiException.conflict("ROOM_NOT_AVAILABLE", "Seçilen tarihlerde oda dolu");
        }
        List<RoomNight> list = new ArrayList<>();
        for (LocalDate d = checkIn; d.isBefore(checkOut); d = d.plusDays(1)) {
            list.add(new RoomNight(roomId, d, reservationId));
        }
        nights.saveAllAndFlush(list);
        log.info("Oda {} için {} gece rezervasyon {} adına tutuldu", room.getNumber(), list.size(), reservationId);
    }

    /** Telafi adımı: rezervasyona ait tüm geceleri serbest bırakır. */
    @Transactional
    public int release(Long reservationId) {
        int count = nights.deleteByReservationId(reservationId);
        log.info("Rezervasyon {} için {} gece serbest bırakıldı", reservationId, count);
        return count;
    }

    public List<NightInfo> occupancy(Long roomId, LocalDate from, LocalDate to) {
        get(roomId);
        return nights.findByRoomIdAndNightDateBetweenOrderByNightDate(roomId, from, to).stream()
                .map(n -> new NightInfo(n.getNightDate(), n.getReservationId())).toList();
    }

    @Transactional
    public Room create(RoomRequest req) {
        if (rooms.existsByNumber(req.number())) {
            throw ApiException.conflict("ROOM_NUMBER_EXISTS", "Bu numarada bir oda zaten var");
        }
        return rooms.save(new Room(req.number(), req.type(), req.capacity(), req.pricePerNight(), req.description()));
    }

    @Transactional
    public Room update(Long id, RoomRequest req) {
        Room room = get(id);
        rooms.findByNumber(req.number()).filter(r -> !r.getId().equals(id)).ifPresent(r -> {
            throw ApiException.conflict("ROOM_NUMBER_EXISTS", "Bu numarada bir oda zaten var");
        });
        room.setNumber(req.number());
        room.setType(req.type());
        room.setCapacity(req.capacity());
        room.setPricePerNight(req.pricePerNight());
        room.setDescription(req.description());
        room.setActive(true);
        return rooms.save(room);
    }

    @Transactional
    public void deactivate(Long id) {
        Room room = get(id);
        room.setActive(false);
        rooms.save(room);
    }
}
