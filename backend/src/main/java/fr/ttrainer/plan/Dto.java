package fr.ttrainer.plan;

import fr.ttrainer.engine.Block;
import fr.ttrainer.engine.Feasibility;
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
                             boolean locked, Integer feedbackRpe, Integer feedbackFeel, String feedbackNote, Integer feedbackPain, String feedbackPainArea,
                             WorkoutLog log, Integer elevationM) {
        public static WorkoutDto of(Workout w) {
            return new WorkoutDto(w.id, w.slot, w.date, w.sport, w.type, w.title, w.purpose, w.durationMin, w.distanceM, w.blocks, w.status,
                    w.raceId, w.origin, w.locked, w.feedbackRpe, w.feedbackFeel, w.feedbackNote, w.feedbackPain, w.feedbackPainArea, w.log, w.elevationM);
        }
    }

    /**
     * Champs absents : inchangés. Le retour (effort ressenti de 1 à 10, forme de 1 à 5, note, douleur de 0 à 10 et sa zone)
     * se donne sur une séance faite.
     */
    public record WorkoutPatch(Workout.Status status, LocalDate date, Integer feedbackRpe, Integer feedbackFeel, String feedbackNote,
                               Integer feedbackPain, String feedbackPainArea) {
        public WorkoutPatch(Workout.Status status, LocalDate date) { this(status, date, null, null, null, null, null); }
    }

    /**
     * Une étape d'une séance écrite à la main ou par le coach : zone d'effort, et sa durée ({@code minutes} ou {@code seconds})
     * ou sa distance ({@code meters}, course, vélo ou natation).
     */
    public record StepInput(String label, Integer minutes, Zone zone, Integer seconds, Integer meters) {
        public StepInput(String label, int minutes, Zone zone) { this(label, minutes, zone, null, null); }
    }

    /** Un bloc répété : {@code repeat} fois la suite d'étapes (ex. 6 × 400 m Z5 + 1 min Z1). */
    public record BlockInput(Integer repeat, List<StepInput> steps) {}

    /** Zones choisies par l'athlète (null : aucune) et zones calculées depuis ses repères (null là où un repère manque). */
    public record ZonesDto(fr.ttrainer.engine.Zones custom, fr.ttrainer.engine.Zones computed) {}

    /**
     * Séance ajoutée à la main ou par le coach. {@code done} : activité déjà faite (date passée permise), avec sa distance
     * réelle, son D+ ({@code elevationM}, course et vélo) et son détail facultatif. {@code blocks} (blocs répétés) remplace {@code steps} quand il est donné.
     */
    public record NewWorkout(LocalDate date, Sport sport, String title, String purpose, List<StepInput> steps,
                             Boolean done, Integer distanceM, WorkoutLog log, List<BlockInput> blocks, Integer elevationM) {
        public boolean isDone() { return Boolean.TRUE.equals(done); }

        public NewWorkout(LocalDate date, Sport sport, String title, String purpose, List<StepInput> steps,
                          Boolean done, Integer distanceM, WorkoutLog log) {
            this(date, sport, title, purpose, steps, done, distanceM, log, null, null);
        }

        public NewWorkout(LocalDate date, Sport sport, String title, String purpose, List<StepInput> steps) {
            this(date, sport, title, purpose, steps, false, null, null);
        }
    }

    /** Détail d'une activité, extensible : muscles travaillés (ids de la base d'exercices), exercices et séries. */
    public record WorkoutLog(List<String> muscles, List<ExerciseLog> exercises) {}

    public record ExerciseLog(String exercise, List<SetLog> sets) {}

    /** Une série. Tout est facultatif : répétitions, charge en kg, durée en secondes (gainage). */
    public record SetLog(Integer reps, Double weightKg, Integer seconds) {}

    /** {@code form} : null sans profil. {@code advice} : conseil du jour selon la forme, par séance à faire aujourd'hui. */
    public record PlanDto(LocalDate today, List<Week> weeks, List<String> warnings, List<RaceDto> races, List<WorkoutDto> workouts,
                          Map<Long, Feasibility.Check> feasibility, fr.ttrainer.engine.Form form, Map<Long, String> advice) {}

    /** Douleur notée après une séance faite. */
    public record PainDto(long workoutId, LocalDate date, String title, Sport sport, int pain, String area, String note) {}

    /**
     * Santé : forme du moment, dernière douleur notée dans les 3 derniers jours (0 : plus de douleur), et les douleurs
     * des 90 derniers jours, la plus récente d'abord.
     */
    public record HealthDto(fr.ttrainer.engine.Form form, Integer pain, String painArea, List<PainDto> pains) {}

    /** Temps minimum par semaine pour les séances voulues, et le format de course qui le fixe. */
    public record ProfileCheck(int minimumWeekMinutes, RaceFormat format) {}

    /** Bilan de la semaine passée. {@code weekStart} : lundi de la semaine réglée. {@code message} : null s'il n'y avait rien à juger. */
    public record WeekReviewDto(LocalDate weekStart, int plannedMin, int doneMin, int sessionsPlanned, int sessionsDone, Double feel,
                                fr.ttrainer.engine.Adjust adjust, String message) {
        static WeekReviewDto of(WeekReview r) {
            return new WeekReviewDto(r.weekStart, r.plannedMin, r.doneMin, r.sessionsPlanned, r.sessionsDone, r.feel, r.adjust, r.message);
        }
    }

    /** {@code created} : le bilan vient d'être fait (le plan a pu changer). */
    public record ReviewResult(WeekReviewDto review, boolean created) {}
}
