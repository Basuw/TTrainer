package fr.ttrainer.engine;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Les repères (performance, FTP, CSS, FC max) sont facultatifs : sans eux, les séances se règlent au ressenti.
 *
 * @param level    niveau général, utilisé pour un sport sans niveau propre
 * @param sessions séances voulues par semaine et par discipline, séances fixes comprises ; absente = calculée
 * @param levels   niveau par sport ; un sport absent prend le niveau général
 * @param zones    zones choisies par l'athlète, prioritaires sur le calcul depuis les repères
 */
public record Athlete(Level level, int weeklyMinutes, int maxWeeklyMinutes, Set<DayOfWeek> days, DayOfWeek longDay,
                      Integer refDistanceM, Integer refTimeSec, Integer ftp, Integer cssSec, Integer maxHr,
                      Map<Sport, Integer> sessions, List<FixedActivity> fixed, Map<Sport, Level> levels, Zones zones) {

    public Athlete(Level level, int weeklyMinutes, int maxWeeklyMinutes, Set<DayOfWeek> days, DayOfWeek longDay,
                   Integer refDistanceM, Integer refTimeSec, Integer ftp, Integer cssSec, Integer maxHr,
                   Map<Sport, Integer> sessions, List<FixedActivity> fixed, Map<Sport, Level> levels) {
        this(level, weeklyMinutes, maxWeeklyMinutes, days, longDay, refDistanceM, refTimeSec, ftp, cssSec, maxHr, sessions, fixed, levels, Zones.NONE);
    }

    public Athlete(Level level, int weeklyMinutes, int maxWeeklyMinutes, Set<DayOfWeek> days, DayOfWeek longDay,
                   Integer refDistanceM, Integer refTimeSec, Integer ftp, Integer cssSec, Integer maxHr,
                   Map<Sport, Integer> sessions, List<FixedActivity> fixed) {
        this(level, weeklyMinutes, maxWeeklyMinutes, days, longDay, refDistanceM, refTimeSec, ftp, cssSec, maxHr, sessions, fixed, Map.of());
    }

    public Level level(Sport sport) { return levels.getOrDefault(sport, level); }

    /** Niveau d'un triathlète : la moyenne des trois sports, arrondie vers le bas. */
    public Level triathlonLevel() {
        int sum = level(Sport.SWIM).ordinal() + level(Sport.BIKE).ordinal() + level(Sport.RUN).ordinal();
        return Level.values()[sum / 3];
    }
}
