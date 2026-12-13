package com.otel.room;

import jakarta.persistence.*;

import java.time.LocalDate;

/**
 * Bir odanın tek bir gecesinin bir rezervasyona ayrılması.
 * (room_id, night_date) üzerindeki UNIQUE kısıt, eşzamanlı isteklerde bile
 * çakışan tarih aralıklarının aynı odaya iki kez satılmasını veritabanı seviyesinde engeller.
 */
@Entity
@Table(name = "room_nights",
        uniqueConstraints = @UniqueConstraint(name = "uk_room_night", columnNames = {"room_id", "night_date"}),
        indexes = @Index(name = "ix_room_night_reservation", columnList = "reservation_id"))
public class RoomNight {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "room_id", nullable = false)
    private Long roomId;

    @Column(name = "night_date", nullable = false)
    private LocalDate nightDate;

    @Column(name = "reservation_id", nullable = false)
    private Long reservationId;

    protected RoomNight() {
    }

    public RoomNight(Long roomId, LocalDate nightDate, Long reservationId) {
        this.roomId = roomId;
        this.nightDate = nightDate;
        this.reservationId = reservationId;
    }

    public Long getId() { return id; }
    public Long getRoomId() { return roomId; }
    public LocalDate getNightDate() { return nightDate; }
    public Long getReservationId() { return reservationId; }
}
