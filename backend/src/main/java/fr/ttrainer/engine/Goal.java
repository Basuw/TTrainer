package fr.ttrainer.engine;

import java.time.LocalDate;

public record Goal(long id, String name, LocalDate date, RaceFormat format, Integer customDistanceM,
                   Priority priority, Integer targetSec) {

    public int distanceM() { return format == RaceFormat.RUN_OTHER ? customDistanceM : format.distanceM; }

    /** Format dont on suit la méthode d'entraînement. */
    public RaceFormat method() { return format == RaceFormat.RUN_OTHER ? RaceFormat.closestRun(customDistanceM) : format; }
}
