package com.otel.room;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

interface RoomRepository extends JpaRepository<Room, Long> {
    List<Room> findByActiveTrueOrderByNumber();

    Optional<Room> findByNumber(String number);

    boolean existsByNumber(String number);
}

interface RoomNightRepository extends JpaRepository<RoomNight, Long> {

    /** [checkIn, checkOut) aralığında dolu gece var mı? (çıkış günü dahil değildir) */
    @Query("select count(n) > 0 from RoomNight n where n.roomId = :roomId and n.nightDate >= :from and n.nightDate < :to")
    boolean anyBooked(@Param("roomId") Long roomId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select distinct n.roomId from RoomNight n where n.nightDate >= :from and n.nightDate < :to")
    List<Long> bookedRoomIds(@Param("from") LocalDate from, @Param("to") LocalDate to);

    List<RoomNight> findByReservationId(Long reservationId);

    List<RoomNight> findByRoomIdAndNightDateBetweenOrderByNightDate(Long roomId, LocalDate from, LocalDate to);

    @Modifying
    @Query("delete from RoomNight n where n.reservationId = :reservationId")
    int deleteByReservationId(@Param("reservationId") Long reservationId);
}
