package fr.ttrainer.plan;

import fr.ttrainer.engine.Adjust;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

import java.time.Instant;
import java.time.LocalDate;

/** Bilan d'une semaine et réglage de la suivante (voir {@link PlanService#reviewWeek}). */
@Entity
public class WeekReview {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    public LocalDate weekStart;
    public int plannedMin;
    public int doneMin;
    public int sessionsPlanned;
    public int sessionsDone;
    public Double feel;
    @Enumerated(EnumType.STRING)
    public Adjust adjust;
    public String message;
    public Instant createdAt;
}
