package fr.ttrainer.progress;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

import java.time.LocalDate;

/** Un résultat de course à pied : saisi à la main, ou le temps d'une course du plan. */
@Entity
public class Performance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    public LocalDate date;
    public String name;
    @Column(name = "distance_m")
    public int distanceM;
    public int timeSec;
    public Long raceId;
}
