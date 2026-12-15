package fr.ttrainer.engine;

import java.time.LocalDate;
import java.util.List;

public record PlannedWorkout(LocalDate date, Sport sport, WorkoutType type, String title, String purpose,
                             int durationMin, Integer distanceM, List<Block> blocks, Long raceId) {
    public boolean hard() {
        return switch (type) {
            case LONG, QUALITY, RACE -> true;
            case FIXED -> blocks.stream().flatMap(b -> b.steps().stream()).anyMatch(s -> s.zone() == Zone.Z4 || s.zone() == Zone.Z5);
            default -> false;
        };
    }
}
