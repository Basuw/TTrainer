package fr.ttrainer.plan;

import fr.ttrainer.engine.Level;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;

import java.time.DayOfWeek;
import java.time.LocalDate;

@Entity
public class Profile {
    @Id
    public Long userId;
    @Enumerated(EnumType.STRING)
    public Level level;
    public int weeklyMinutes;
    public int maxWeeklyMinutes;
    /** Jours séparés par des virgules. */
    public String days;
    @Enumerated(EnumType.STRING)
    public DayOfWeek longDay;
    @Column(name = "ref_distance_m")
    public Integer refDistanceM;
    public Integer refTimeSec;
    public Integer ftp;
    public Integer cssSec;
    public Integer maxHr;
    /** Début de la préparation en cours : le volume déclaré vaut à cette date. */
    public LocalDate planStart;
}
