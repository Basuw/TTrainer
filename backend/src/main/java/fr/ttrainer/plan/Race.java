package fr.ttrainer.plan;

import fr.ttrainer.engine.Priority;
import fr.ttrainer.engine.RaceFormat;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

import java.time.LocalDate;

@Entity
public class Race {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    public String name;
    public LocalDate date;
    @Enumerated(EnumType.STRING)
    public RaceFormat format;
    @Column(name = "custom_distance_m")
    public Integer customDistanceM;
    @Enumerated(EnumType.STRING)
    public Priority priority;
    public Integer targetSec;
}
