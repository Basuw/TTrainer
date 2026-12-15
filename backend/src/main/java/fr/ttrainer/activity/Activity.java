package fr.ttrainer.activity;

import fr.ttrainer.engine.Sport;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

import java.time.Instant;

@Entity
public class Activity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    public Instant startTime;
    @Enumerated(EnumType.STRING)
    public Sport sport;
    public int durationSec;
    @Column(name = "distance_m")
    public Integer distanceM;
    @Column(name = "ascent_m")
    public Integer ascentM;
    public Integer avgHr;
    public Integer maxHr;
    public Integer avgPower;
    @Column(name = "best_5k_sec")
    public Integer best5kSec;
    @Column(name = "best_10k_sec")
    public Integer best10kSec;
    @Column(name = "best_20min_w")
    public Integer best20minW;
}
