package fr.ttrainer.engine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static java.time.DayOfWeek.*;
import static org.junit.jupiter.api.Assertions.*;

class PlanEngineTest {
    private static final LocalDate START = LocalDate.of(2027, 1, 4); // lundi
    private static final List<Set<DayOfWeek>> AVAILABILITIES = List.of(
            EnumSet.of(SUNDAY), EnumSet.of(WEDNESDAY, SUNDAY), EnumSet.of(TUESDAY, THURSDAY, SUNDAY),
            EnumSet.of(TUESDAY, WEDNESDAY, FRIDAY, SATURDAY, SUNDAY), EnumSet.allOf(DayOfWeek.class));

    private static Athlete athlete(Level level, int weekly, int max, Set<DayOfWeek> days) {
        return new Athlete(level, weekly, max, days, SUNDAY, 10000, 3000, 220, 115, 190, Map.of(), List.of());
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
        Athlete a = new Athlete(Level.BEGINNER, 120, 240, AVAILABILITIES.get(2), SUNDAY, null, null, null, null, null, Map.of(), List.of());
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

    private static long count(Plan plan, Week week, Sport sport, WorkoutType... types) {
        List<WorkoutType> wanted = List.of(types);
        return plan.workouts().stream().filter(w -> PlanEngine.monday(w.date()).equals(week.start()) && w.sport() == sport
                && (wanted.isEmpty() || wanted.contains(w.type()))).count();
    }

    @Test
    void seancesFixesNombreParDisciplineEtMuscu() {
        List<FixedActivity> fixed = List.of(new FixedActivity(TUESDAY, Sport.RUN, "Club", 60, Intensity.HARD),
                new FixedActivity(WEDNESDAY, Sport.OTHER, "Foot", 90, Intensity.HARD));
        Athlete a = new Athlete(Level.INTERMEDIATE, 300, 480, AVAILABILITIES.get(4), SUNDAY, 10000, 3000, null, null, 190,
                Map.of(Sport.RUN, 4, Sport.STRENGTH, 2), fixed);
        Goal race = goal(1, RaceFormat.HALF_MARATHON, START.plusDays(83), Priority.A);
        Plan plan = PlanEngine.generate(a, List.of(race), START);

        for (Week week : plan.weeks()) {
            if (week.phase() == Phase.RACE) continue;
            String context = week.toString();
            assertEquals(1, count(plan, week, Sport.RUN, WorkoutType.FIXED), context);
            assertEquals(1, count(plan, week, Sport.OTHER), context);
            assertEquals(3, count(plan, week, Sport.RUN, WorkoutType.LONG, WorkoutType.QUALITY, WorkoutType.EASY), context);
            // Le club du mardi est intense : il remplace l'unique séance de qualité.
            assertEquals(0, count(plan, week, Sport.RUN, WorkoutType.QUALITY), context);
            assertEquals(week.phase() == Phase.TAPER ? 1 : 2, count(plan, week, Sport.STRENGTH), context);
        }
        for (PlannedWorkout w : plan.workouts()) {
            boolean generatedRun = w.sport() == Sport.RUN && w.type() != WorkoutType.FIXED && w.type() != WorkoutType.RACE;
            assertFalse(generatedRun && w.date().getDayOfWeek() == WEDNESDAY, "pas de course le jour du foot : " + w);
            assertFalse(generatedRun && w.date().getDayOfWeek() == TUESDAY, "pas de seconde course le jour du club : " + w);
        }
        assertTrue(plan.workouts().stream().noneMatch(w -> w.sport() == Sport.STRENGTH && w.date().isAfter(race.date().minusDays(7))));
    }

    @Test
    void nombreDeSeancesParDisciplineEnTriathlon() {
        Athlete a = new Athlete(Level.INTERMEDIATE, 400, 600, AVAILABILITIES.get(4), SUNDAY, 10000, 3000, 220, 115, 190,
                Map.of(Sport.SWIM, 3, Sport.BIKE, 2, Sport.RUN, 2), List.of());
        Plan plan = PlanEngine.generate(a, List.of(goal(1, RaceFormat.TRI_M, START.plusDays(111), Priority.A)), START);
        for (Week week : plan.weeks()) {
            if (week.phase() == Phase.RACE) continue;
            assertEquals(3, count(plan, week, Sport.SWIM), week.toString());
            assertEquals(2, count(plan, week, Sport.BIKE), week.toString());
            assertEquals(2, count(plan, week, Sport.RUN, WorkoutType.LONG, WorkoutType.QUALITY, WorkoutType.EASY), week.toString());
        }
    }

    @Test
    void natationEtVeloEnComplementPourUnCoureur() {
        Athlete a = new Athlete(Level.INTERMEDIATE, 300, 480, AVAILABILITIES.get(4), SUNDAY, 10000, 3000, null, null, 190,
                Map.of(Sport.RUN, 3, Sport.SWIM, 2, Sport.BIKE, 1), List.of());
        Goal race = goal(1, RaceFormat.RUN_10K, START.plusDays(69), Priority.A);
        Plan plan = PlanEngine.generate(a, List.of(race), START);
        for (Week week : plan.weeks()) {
            int expectedSwim = switch (week.phase()) { case RACE -> 0; case TAPER, RECOVERY -> 1; default -> 2; };
            assertEquals(expectedSwim, count(plan, week, Sport.SWIM), week.toString());
            assertEquals(week.phase() == Phase.RACE ? 0 : 1, count(plan, week, Sport.BIKE), week.toString());
        }
        // La natation alterne technique et endurance.
        assertTrue(plan.workouts().stream().anyMatch(w -> w.sport() == Sport.SWIM && w.title().contains("Technique")));
        assertTrue(plan.workouts().stream().anyMatch(w -> w.sport() == Sport.SWIM && w.title().contains("Endurance")));
    }

    private static Phase phaseOf(Plan plan, LocalDate date) {
        LocalDate monday = PlanEngine.monday(date);
        return plan.weeks().stream().filter(w -> w.start().equals(monday)).findFirst().orElseThrow().phase();
    }

    private static Set<String> titles(Plan plan, Sport sport, WorkoutType type, Phase phase) {
        Set<String> titles = new HashSet<>();
        for (PlannedWorkout w : plan.workouts()) {
            if (w.sport() == sport && w.type() == type && phaseOf(plan, w.date()) == phase) titles.add(w.title());
        }
        return titles;
    }

    /** Temps passé en Z3 et au-dessus, hors échauffement et retour au calme. */
    private static int hardSec(PlannedWorkout w) {
        return w.blocks().stream().mapToInt(b -> b.repeat() * b.steps().stream()
                .filter(s -> s.zone().ordinal() >= Zone.Z3.ordinal()).mapToInt(Step::durationSec).sum()).sum();
    }

    @Test
    void lesSeancesClesChangentAvecLaPhase() {
        Athlete a = athlete(Level.INTERMEDIATE, 300, 480, AVAILABILITIES.get(4));
        Plan plan = PlanEngine.generate(a, List.of(goal(1, RaceFormat.HALF_MARATHON, START.plusWeeks(16).plusDays(6), Priority.A)), START);
        Set<String> base = titles(plan, Sport.RUN, WorkoutType.QUALITY, Phase.BASE);
        Set<String> build = titles(plan, Sport.RUN, WorkoutType.QUALITY, Phase.BUILD);
        Set<String> specific = titles(plan, Sport.RUN, WorkoutType.QUALITY, Phase.SPECIFIC);
        Set<String> taper = titles(plan, Sport.RUN, WorkoutType.QUALITY, Phase.TAPER);
        Set<String> race = titles(plan, Sport.RUN, WorkoutType.QUALITY, Phase.RACE);
        assertTrue(base.containsAll(Set.of("Fartlek pyramide", "Côtes courtes")), base.toString());
        assertTrue(build.containsAll(Set.of("Seuil", "Intervalles longs")), build.toString());
        assertTrue(specific.contains("Allure course"), specific.toString());
        assertTrue(taper.contains("Rappel d'allure course"), taper.toString());
        assertEquals(Set.of("Rappel d'allure, court"), race);
        // Pas de séance de développement en foncier, ni de foncier en spécifique.
        assertFalse(base.contains("Seuil") || specific.contains("Fartlek pyramide"));
        // Les footings varient aussi.
        assertTrue(titles(plan, Sport.RUN, WorkoutType.EASY, Phase.BUILD).size() >= 2);
        // Le renforcement change entre foncier et développement.
        assertTrue(titles(plan, Sport.STRENGTH, WorkoutType.STRENGTH, Phase.BASE).isEmpty()
                || !titles(plan, Sport.STRENGTH, WorkoutType.STRENGTH, Phase.BASE).equals(titles(plan, Sport.STRENGTH, WorkoutType.STRENGTH, Phase.BUILD)));
    }

    @Test
    void uneSeanceProgresseDansSaPhase() {
        Athlete a = athlete(Level.INTERMEDIATE, 300, 600, AVAILABILITIES.get(4));
        Plan plan = PlanEngine.generate(a, List.of(goal(1, RaceFormat.HALF_MARATHON, START.plusWeeks(20).plusDays(6), Priority.A)), START);
        List<PlannedWorkout> racePace = plan.workouts().stream()
                .filter(w -> w.title().equals("Allure course") && phaseOf(plan, w.date()) == Phase.SPECIFIC).toList();
        assertTrue(racePace.size() >= 2, racePace.toString());
        assertTrue(hardSec(racePace.getLast()) > hardSec(racePace.getFirst()), "le travail à allure course s'allonge");
    }

    @Test
    void niveauIndependantParSport() {
        Map<Sport, Level> levels = Map.of(Sport.RUN, Level.ADVANCED, Sport.SWIM, Level.BEGINNER, Sport.BIKE, Level.INTERMEDIATE);
        Athlete a = new Athlete(Level.INTERMEDIATE, 480, 660, AVAILABILITIES.get(4), SUNDAY, 10000, 2400, 250, 130, 190, Map.of(), List.of(), levels);
        Plan plan = PlanEngine.generate(a, List.of(goal(1, RaceFormat.TRI_M, START.plusWeeks(16).plusDays(6), Priority.A)), START);
        // Natation débutant : éducatifs sur 25 m et séries courtes.
        PlannedWorkout technique = plan.workouts().stream().filter(w -> w.title().equals("Technique en natation")).findFirst().orElseThrow();
        assertTrue(technique.blocks().stream().flatMap(b -> b.steps().stream()).anyMatch(s -> s.label().startsWith("Éducatif") && s.distanceM() == 25));
        plan.workouts().stream().filter(w -> w.sport() == Sport.SWIM && w.title().equals("Natation au seuil"))
                .forEach(w -> assertTrue(w.blocks().stream().flatMap(b -> b.steps().stream())
                        .filter(s -> s.zone() == Zone.Z4).allMatch(s -> s.distanceM() == 50), w.toString()));
        // Course confirmé : séance mixte disponible en développement pour un format court.
        Athlete runner = new Athlete(Level.BEGINNER, 360, 480, AVAILABILITIES.get(4), SUNDAY, 10000, 2400, null, null, 190,
                Map.of(Sport.RUN, 5), List.of(), Map.of(Sport.RUN, Level.ADVANCED));
        Plan tenK = PlanEngine.generate(runner, List.of(goal(2, RaceFormat.RUN_10K, START.plusWeeks(16).plusDays(6), Priority.A)), START);
        assertTrue(titles(tenK, Sport.RUN, WorkoutType.QUALITY, Phase.BUILD).contains("Seuil puis vitesse"));
        // Débutant en course : une seule séance clé par semaine.
        Athlete beginner = new Athlete(Level.ADVANCED, 360, 480, AVAILABILITIES.get(4), SUNDAY, null, null, null, null, null,
                Map.of(Sport.RUN, 5), List.of(), Map.of(Sport.RUN, Level.BEGINNER));
        Plan easy = PlanEngine.generate(beginner, List.of(goal(3, RaceFormat.RUN_10K, START.plusWeeks(16).plusDays(6), Priority.A)), START);
        for (Week w : easy.weeks()) {
            long qualities = easy.workouts().stream().filter(x -> x.type() == WorkoutType.QUALITY && PlanEngine.monday(x.date()).equals(w.start())).count();
            assertTrue(qualities <= 1, w.toString());
        }
    }

    @Test
    void formeActuelleBasseAllongeLeFoncier() {
        LocalDate race = START.plusWeeks(16).plusDays(6);
        Plan low = PlanEngine.generate(athlete(Level.INTERMEDIATE, 120, 480, AVAILABILITIES.get(4)), List.of(goal(1, RaceFormat.HALF_MARATHON, race, Priority.A)), START);
        Plan high = PlanEngine.generate(athlete(Level.INTERMEDIATE, 320, 480, AVAILABILITIES.get(4)), List.of(goal(1, RaceFormat.HALF_MARATHON, race, Priority.A)), START);
        long lowBase = low.weeks().stream().filter(w -> w.phase() == Phase.BASE).count();
        long highBase = high.weeks().stream().filter(w -> w.phase() == Phase.BASE).count();
        assertTrue(lowBase > highBase, lowBase + " / " + highBase);
    }

    @Test
    void echelleEtRaccourcissement() {
        assertEquals(0, new Stage(Phase.BUILD, 0, 4, false).rung(4));
        assertEquals(3, new Stage(Phase.BUILD, 3, 4, false).rung(4));
        assertEquals(2, new Stage(Phase.BUILD, 3, 4, true).rung(4));
        var parts = List.of(new SessionLibrary.Part(6, List.of(new SessionLibrary.Piece("x", Zone.Z4, 600), new SessionLibrary.Piece("r", Zone.Z1, 120))));
        int total = WorkoutFactory.fit(parts, 1800).stream().mapToInt(SessionLibrary.Part::totalSec).sum();
        assertTrue(total <= 1800 * 1.25, String.valueOf(total));
    }
}
