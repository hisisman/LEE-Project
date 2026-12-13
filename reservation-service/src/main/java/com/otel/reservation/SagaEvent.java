package com.otel.reservation;

import jakarta.persistence.*;

import java.time.Instant;

/** Saga günlüğü: her adım ve telafi işlemi kayıt altına alınır, arayüzde zaman çizelgesi olarak gösterilir. */
@Entity
@Table(name = "saga_events", indexes = @Index(name = "ix_saga_reservation", columnList = "reservationId"))
public class SagaEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long reservationId;
    private String step;
    private String outcome;
    @Column(length = 500)
    private String message;
    private String correlationId;
    private Instant createdAt = Instant.now();

    protected SagaEvent() {
    }

    public SagaEvent(Long reservationId, String step, String outcome, String message, String correlationId) {
        this.reservationId = reservationId;
        this.step = step;
        this.outcome = outcome;
        this.message = message;
        this.correlationId = correlationId;
    }

    public Long getId() { return id; }
    public Long getReservationId() { return reservationId; }
    public String getStep() { return step; }
    public String getOutcome() { return outcome; }
    public String getMessage() { return message; }
    public String getCorrelationId() { return correlationId; }
    public Instant getCreatedAt() { return createdAt; }
}
