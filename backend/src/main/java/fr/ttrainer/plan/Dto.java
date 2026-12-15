package fr.ttrainer.plan;

import fr.ttrainer.engine.Block;
import fr.ttrainer.engine.FixedActivity;
import fr.ttrainer.engine.Level;
import fr.ttrainer.engine.Priority;
import fr.ttrainer.engine.RaceFormat;
import fr.ttrainer.engine.Sport;
import fr.ttrainer.engine.Week;
import fr.ttrainer.engine.WorkoutType;
import fr.ttrainer.engine.Zone;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

public final class Dto {
    private Dto() {}

    public record ProfileDto(
            @NotNull(message = "Choisis ton niveau.") Level level,
            @NotNull(message = "Indique ton volume actuel.") @Min(value = 30, message = "Indique au moins 30 minutes par semaine.")
            @Max(value = 1800, message = "Le volume actuel ne peut pas dépasser 30 heures.") Integer weeklyMinutes,
            @NotNull(message = "Indique ton temps maximum.") @Max(value = 1800, message = "Le temps maximum ne peut pas dépasser 30 heures.") Integer maxWeeklyMinutes,
            @NotEmpty(message = "Choisis au moins un jour d'entraînement.") Set<@NotNull DayOfWeek> days,
            @NotNull(message = "Choisis le jour de ta séance longue.") DayOfWeek longDay,
            @Min(value = 1500, message = "La distance de référence doit faire au moins 1,5 km.") @Max(value = 50000, message = "La distance de référence ne peut pas dépasser 50 km.") Integer refDistanceM,
            @Min(value = 1, message = "Le temps de référence n'est pas valide.") Integer refTimeSec,
            @Min(value = 60, message = "La FTP doit être entre 60 et 500 W.") @Max(value = 500, message = "La FTP doit être entre 60 et 500 W.") Integer ftp,
            @Min(value = 55, message = "L'allure CSS doit être entre 0:55 et 4:00 aux 100 m.") @Max(value = 240, message = "L'allure CSS doit être entre 0:55 et 4:00 aux 100 m.") Integer cssSec,
            @Min(value = 120, message = "La FC max doit être entre 120 et 230.") @Max(value = 230, message = "La FC max doit être entre 120 et 230.") Integer maxHr,
            Map<Sport, Integer> sessions,
            List<FixedActivity> fixedActivities,
            Map<Sport, Level> levels) {

        static ProfileDto of(Profile p) {
            return new ProfileDto(p.level, p.weeklyMinutes, p.maxWeeklyMinutes, parseDays(p.days), p.longDay,
                    p.refDistanceM, p.refTimeSec, p.ftp, p.cssSec, p.maxHr, p.sessions, p.fixedActivities, p.levels);
        }

        static Set<DayOfWeek> parseDays(String days) {
            return Arrays.stream(days.split(",")).map(DayOfWeek::valueOf).collect(Collectors.toCollection(TreeSet::new));
        }
    }

    public record RaceDto(
            Long id,
            @NotBlank(message = "Donne un nom à ta course.") @Size(max = 100, message = "Le nom est trop long (100 caractères maximum).") String name,
            @NotNull(message = "Choisis la date de la course.") LocalDate date,
            @NotNull(message = "Choisis le format de la course.") RaceFormat format,
            Integer customDistanceM,
            @NotNull(message = "Choisis la priorité de la course.") Priority priority,
            Integer targetSec) {

        static RaceDto of(Race r) { return new RaceDto(r.id, r.name, r.date, r.format, r.customDistanceM, r.priority, r.targetSec); }
    }

    public record WorkoutDto(long id, String slot, LocalDate date, Sport sport, WorkoutType type, String title, String purpose, int durationMin,
                             Integer distanceM, List<Block> blocks, Workout.Status status, Long raceId, Workout.Origin origin,
                             boolean locked, Integer feedbackRpe, Integer feedbackFeel, String feedbackNote) {
        public static WorkoutDto of(Workout w) {
            return new WorkoutDto(w.id, w.slot, w.date, w.sport, w.type, w.title, w.purpose, w.durationMin, w.distanceM, w.blocks, w.status,
                    w.raceId, w.origin, w.locked, w.feedbackRpe, w.feedbackFeel, w.feedbackNote);
        }
    }

    /** Champs absents : inchangés. Le retour (effort ressenti de 1 à 10, forme de 1 à 5, note) se donne sur une séance faite. */
    public record WorkoutPatch(Workout.Status status, LocalDate date, Integer feedbackRpe, Integer feedbackFeel, String feedbackNote) {
        public WorkoutPatch(Workout.Status status, LocalDate date) { this(status, date, null, null, null); }
    }

    /** Une étape d'une séance écrite à la main ou par le coach : durée et zone d'effort. */
    public record StepInput(String label, int minutes, Zone zone) {}

    /** Séance ajoutée à la main ou par le coach. */
    public record NewWorkout(LocalDate date, Sport sport, String title, String purpose, List<StepInput> steps) {}

    public record PlanDto(LocalDate today, List<Week> weeks, List<String> warnings, List<RaceDto> races, List<WorkoutDto> workouts) {}
}
