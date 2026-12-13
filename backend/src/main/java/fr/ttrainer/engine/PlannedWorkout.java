package fr.ttrainer.engine;

import java.time.LocalDate;
import java.util.List;

public record PlannedWorkout(LocalDate date, Sport sport, WorkoutType type, String title, String purpose,
                             int durationMin, Integer distanceM, List<Block> blocks, Long raceId) {
    public boolean hard() { return type == WorkoutType.LONG || type == WorkoutType.QUALITY || type == WorkoutType.RACE; }
}
