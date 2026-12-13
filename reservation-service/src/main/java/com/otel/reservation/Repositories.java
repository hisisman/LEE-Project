package com.otel.reservation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

interface ReservationRepository extends JpaRepository<Reservation, Long> {
    List<Reservation> findByUserIdOrderByIdDesc(Long userId);

    List<Reservation> findAllByOrderByIdDesc();

    List<Reservation> findByStatusOrderByIdDesc(ReservationStatus status);
}

interface SagaEventRepository extends JpaRepository<SagaEvent, Long> {
    List<SagaEvent> findByReservationIdOrderByIdAsc(Long reservationId);
}
