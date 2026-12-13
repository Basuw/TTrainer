package fr.ttrainer.engine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static java.time.DayOfWeek.*;
import static org.junit.jupiter.api.Assertions.*;

class PlanEngineTest {
    private static final LocalDate START = LocalDate.of(2027, 1, 4); // lundi
    private static final List<Set<DayOfWeek>> AVAILABILITIES = List.of(
            EnumSet.of(SUNDAY), EnumSet.of(WEDNESDAY, SUNDAY), EnumSet.of(TUESDAY, THURSDAY, SUNDAY),
            EnumSet.of(TUESDAY, WEDNESDAY, FRIDAY, SATURDAY, SUNDAY), EnumSet.allOf(DayOfWeek.class));

    private static Athlete athlete(Level level, int weekly, int max, Set<DayOfWeek> days) {
        return new Athlete(level, weekly, max, days, SUNDAY, 10000, 3000, 220, 115, 190);
    }

    private static Goal goal(long id, RaceFormat format, LocalDate date, Priority priority) {
        return new Goal(id, "Course " + id, date, format, format == RaceFormat.RUN_OTHER ? 16000 : null, priority, null);
    }

    private static List<PlannedWorkout> on(Plan plan, LocalDate date) {
        return plan.workouts().stream().filter(w -> w.date().equals(date)).toList();
    }

    @ParameterizedTest
    @EnumSource(RaceFormat.class)
    void respecteLesContraintesPourTousLesProfils(RaceFormat format) {
        for (Level level : Level.values())
            for (Set<DayOfWeek> days : AVAILABILITIES)
                for (int weekly : new int[]{60, 200, 420})
                    for (int raceDay : new int[]{0, 5, 6, 40, 103, 104, 180}) {
                        LocalDate race = START.plusDays(raceDay);
                        Athlete a = athlete(level, weekly, Math.max(weekly, 480), days);
                        Plan plan = PlanEngine.generate(a, List.of(goal(1, format, race, Priority.A)), START);
                        String context = format + " " + level + " " + days + " " + weekly + " J+" + raceDay;

                        assertEquals(1, on(plan, race).size(), context);
                        assertEquals(WorkoutType.RACE, on(plan, race).getFirst().type(), context);
                        assertTrue(on(plan, race.minusDays(2)).isEmpty(), context);
                        Set<String> unique = new HashSet<>();
                        for (PlannedWorkout w : plan.workouts()) {
                            assertFalse(w.date().isAfter(race), context);
                            assertTrue(unique.add(w.date() + "" + w.sport() + w.type()), context);
                            if (w.type() == WorkoutType.RACE) continue;
                            assertTrue(days.contains(w.date().getDayOfWeek()), context);
                            assertTrue(w.durationMin() >= 10 && w.durationMin() <= 330, context + " " + w);
                            for (Block b : w.blocks()) for (Step s : b.steps()) {
                                assertTrue(s.durationSec() > 0, context + " " + w);
                                if (s.low() != null) assertTrue(s.low() <= s.high(), context + " " + s);
                            }
                            if (w.hard()) assertTrue(w.date().isBefore(race.minusDays(3)), context + " " + w);
                        }
                        for (LocalDate d = START; d.isBefore(race); d = d.plusDays(1)) {
                            int max = !format.triathlon() ? 1 : on(plan, d).stream().anyMatch(w -> w.type() == WorkoutType.BRICK) ? 3 : 2;
                            assertTrue(on(plan, d).size() <= max, context + " " + on(plan, d));
                        }
                    }
    }

    @Test
    void laChargeProgresseSansBondPuisBaisseAvantLaCourse() {
        for (RaceFormat format : List.of(RaceFormat.RUN_10K, RaceFormat.MARATHON, RaceFormat.TRI_M, RaceFormat.TRI_XL)) {
            Athlete a = athlete(Level.INTERMEDIATE, 240, 600, AVAILABILITIES.get(3));
            Plan plan = PlanEngine.generate(a, List.of(goal(1, format, START.plusDays(139), Priority.A)), START);
            int best = 240; // volume déjà encaissé avant le plan
            for (Week w : plan.weeks()) {
                if (w.phase() == Phase.RACE) continue;
                assertTrue(w.plannedMinutes() <= 600 * 1.1, format + " " + w);
                assertTrue(w.plannedMinutes() <= best * 1.2, format + " " + best + " -> " + w);
                best = Math.max(best, w.plannedMinutes());
            }
            assertTrue(best > 240, format + " doit progresser");
            int lastWeek = plan.workouts().stream()
                    .filter(w -> w.type() != WorkoutType.RACE && !w.date().isBefore(plan.weeks().getLast().start()))
                    .mapToInt(PlannedWorkout::durationMin).sum();
            assertTrue(lastWeek < best * .6, format + " affûtage : " + lastWeek + " / " + best);
        }
    }

    @Test
    void plusieursCoursesAvecPriorites() {
        Goal half = goal(1, RaceFormat.HALF_MARATHON, START.plusDays(48), Priority.B);
        Goal marathon = goal(2, RaceFormat.MARATHON, START.plusDays(97), Priority.A);
        Goal ten = goal(3, RaceFormat.RUN_10K, START.plusDays(160), Priority.B);
        Plan plan = PlanEngine.generate(athlete(Level.ADVANCED, 300, 480, AVAILABILITIES.get(4)), List.of(ten, marathon, half), START);

        assertEquals(3, plan.workouts().stream().filter(w -> w.type() == WorkoutType.RACE).count());
        assertTrue(on(plan, half.date().minusDays(1)).isEmpty());
        assertTrue(on(plan, marathon.date().plusDays(1)).isEmpty());
        assertEquals(Phase.RECOVERY, plan.weeks().get(14).phase());
        assertEquals(Phase.RACE, plan.weeks().getLast().phase()); // le 10 km devient l'objectif final
        for (int i = 0; i < plan.weeks().size(); i++) assertEquals(START.plusWeeks(i), plan.weeks().get(i).start());
    }

    @Test
    void deuxObjectifsLaMemeSemaine() {
        Plan plan = PlanEngine.generate(athlete(Level.INTERMEDIATE, 300, 400, AVAILABILITIES.get(4)),
                List.of(goal(1, RaceFormat.RUN_5K, START.plusDays(40), Priority.A), goal(2, RaceFormat.RUN_10K, START.plusDays(41), Priority.A)), START);
        assertEquals(2, plan.workouts().stream().filter(w -> w.type() == WorkoutType.RACE).count());
        assertEquals(6, plan.weeks().size());
    }

    @Test
    void fonctionneSansReperes() {
        Athlete a = new Athlete(Level.BEGINNER, 120, 240, AVAILABILITIES.get(2), SUNDAY, null, null, null, null, null);
        Plan plan = PlanEngine.generate(a, List.of(goal(1, RaceFormat.TRI_S, START.plusDays(83), Priority.A)), START);
        assertTrue(plan.workouts().stream().flatMap(w -> w.blocks().stream()).flatMap(b -> b.steps().stream()).allMatch(s -> s.low() == null));
    }

    @Test
    void objectifIrrealisteSignaleEtIgnorePourLesAllures() {
        Athlete a = athlete(Level.INTERMEDIATE, 200, 300, AVAILABILITIES.get(2));
        Goal dream = new Goal(1, "Rêve", START.plusDays(69), RaceFormat.RUN_10K, null, Priority.A, 2100);
        Plan plan = PlanEngine.generate(a, List.of(dream), START);
        assertTrue(plan.warnings().stream().anyMatch(w -> w.contains("nettement plus rapide")));
        plan.workouts().stream().flatMap(w -> w.blocks().stream()).flatMap(b -> b.steps().stream())
                .filter(s -> s.zone() == Zone.RACE).forEach(s -> assertEquals(300, (s.low() + s.high()) / 2, 2));
    }

    /** Valeurs de référence des tables VDOT de Daniels pour un 10 km en 50:00 (VDOT 40). */
    @Test
    void alluresConformesAuxTables() {
        double vdot = Paces.vdot(10000, 3003);
        assertEquals(40, vdot, .2);
        assertEquals(3 * 3600 + 49 * 60 + 45, Paces.predictSec(vdot, 42195), 60);
        assertEquals(24 * 60 + 8, Paces.predictSec(vdot, 5000), 10);
    }
}
