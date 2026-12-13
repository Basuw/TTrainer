package fr.ttrainer.engine;

import fr.ttrainer.engine.WorkoutFactory.SwimKind;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Construit un plan périodisé jusqu'à la dernière course. Déterministe et sans accès aux données :
 * les mêmes entrées donnent toujours le même plan.
 */
public final class PlanEngine {
    private static final double WEEKLY_GROWTH = 1.07;
    private static final double LIGHT_WEEK = .70;
    private static final double[] TAPER_FACTORS = {.45, .60, .78}; // semaine de course, puis en remontant
    private static final double[] RECOVERY_FACTORS = {.35, .55, .70};

    private enum Slot {
        LONG_RUN(Sport.RUN, true), RUN_QUALITY(Sport.RUN, true), RUN_EASY(Sport.RUN, false),
        LONG_BIKE(Sport.BIKE, true), BIKE_QUALITY(Sport.BIKE, true), BIKE_EASY(Sport.BIKE, false),
        SWIM_QUALITY(Sport.SWIM, true), SWIM_TECHNIQUE(Sport.SWIM, false), SWIM_ENDURANCE(Sport.SWIM, false);

        final Sport sport;
        final boolean hard;

        Slot(Sport sport, boolean hard) {
            this.sport = sport;
            this.hard = hard;
        }

        Slot easier() {
            if (!hard) return this;
            return switch (sport) { case RUN -> RUN_EASY; case BIKE -> BIKE_EASY; default -> SWIM_TECHNIQUE; };
        }
    }

    /** Séances d'une semaine de triathlon, de la plus utile à la moins utile. */
    private static final List<Slot> TRI_ORDER = List.of(Slot.LONG_BIKE, Slot.RUN_QUALITY, Slot.SWIM_TECHNIQUE, Slot.LONG_RUN,
            Slot.BIKE_QUALITY, Slot.SWIM_QUALITY, Slot.RUN_EASY, Slot.SWIM_ENDURANCE, Slot.BIKE_EASY);

    private final Athlete athlete;
    private final WorkoutFactory factory;
    private final List<Goal> goals;
    private final List<PlannedWorkout> workouts = new ArrayList<>();
    private final List<Week> weeks = new ArrayList<>();
    private final Set<String> warnings = new LinkedHashSet<>();
    private final Set<LocalDate> blocked = new HashSet<>();
    private final Set<LocalDate> noHard = new HashSet<>();

    private PlanEngine(Athlete athlete, List<Goal> goals) {
        this.athlete = athlete;
        this.factory = new WorkoutFactory(athlete);
        this.goals = goals.stream().sorted(Comparator.comparing(Goal::date)).toList();
    }

    /** @param anchor début de la préparation ; le plan commence le lundi de cette semaine */
    public static Plan generate(Athlete athlete, List<Goal> goals, LocalDate anchor) {
        return new PlanEngine(athlete, goals).run(monday(anchor));
    }

    public static LocalDate monday(LocalDate date) { return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)); }

    private Plan run(LocalDate start) {
        List<Goal> mains = mainGoals();
        goals.forEach(g -> protect(g, mains.contains(g)));

        double load = Math.min(athlete.weeklyMinutes(), athlete.maxWeeklyMinutes());
        Goal previous = null;
        for (Goal main : mains) {
            LocalDate raceWeek = monday(main.date());
            if (raceWeek.isBefore(start)) {
                warnings.add("« " + main.name() + " » tombe la même semaine qu'un autre objectif : les deux partagent la même préparation.");
                continue;
            }
            load = cycle(main, previous, start, raceWeek, load);
            previous = main;
            start = raceWeek.plusWeeks(1);
        }
        goals.stream().filter(factory::tooAmbitious).forEach(g -> warnings.add(
                "Le temps visé sur « " + g.name() + " » est nettement plus rapide que ton niveau actuel. Les séances sont calées sur ton niveau actuel."));
        workouts.sort(Comparator.comparing(PlannedWorkout::date));
        return new Plan(List.copyOf(weeks), List.copyOf(workouts), List.copyOf(warnings));
    }

    /** Les courses A structurent le plan. Après la dernière, la course restante la plus importante prend ce rôle. */
    private List<Goal> mainGoals() {
        List<Goal> mains = new ArrayList<>(goals.stream().filter(g -> g.priority() == Priority.A).toList());
        while (true) {
            LocalDate last = mains.isEmpty() ? LocalDate.MIN : mains.getLast().date();
            List<Goal> rest = goals.stream().filter(g -> g.date().isAfter(last)).toList();
            if (rest.isEmpty()) return mains;
            Priority best = rest.stream().map(Goal::priority).min(Comparator.naturalOrder()).orElseThrow();
            mains.add(rest.stream().filter(g -> g.priority() == best).toList().getLast());
        }
    }

    /** Réserve les jours de repos et les jours sans effort autour d'une course. */
    private void protect(Goal g, boolean main) {
        LocalDate d = g.date();
        blocked.add(d);
        if (main) {
            blocked.add(d.minusDays(2));
            blocked.add(d.plusDays(1));
            blocked.add(d.plusDays(2));
            for (int i = -3; i <= 6; i++) noHard.add(d.plusDays(i));
        } else if (g.priority() != Priority.C) {
            blocked.add(d.minusDays(1));
            blocked.add(d.plusDays(1));
            for (int i = -2; i <= 2; i++) noHard.add(d.plusDays(i));
        } else {
            noHard.add(d.minusDays(1));
            noHard.add(d.plusDays(1));
        }
    }

    /** Planifie les semaines jusqu'à un objectif et renvoie la charge à reprendre ensuite. */
    private double cycle(Goal goal, Goal previous, LocalDate start, LocalDate raceWeek, double startLoad) {
        RaceFormat format = goal.method();
        int total = (int) ChronoUnit.WEEKS.between(start, raceWeek) + 1;
        int recovery = previous == null ? 0 : Math.min(previous.method().recoveryWeeks, total - 1);
        int taper = Math.min(format.taperWeeks, total - recovery);
        int training = total - recovery - taper;
        int base = training <= 3 ? 0 : (int) Math.round(training * .4);
        int build = training <= 3 ? 0 : (int) Math.round(training * .3);

        double load = startLoad;
        double peak = Math.min(athlete.maxWeeklyMinutes(), Math.max(startLoad, format.peakMinutes(athlete.level())));
        warn(goal, format, total, previous, load);

        for (int i = 0; i < total; i++) {
            int step = i - recovery;
            int toRace = total - 1 - i;
            boolean lighter = false;
            double weekLoad;
            Phase phase;
            if (i < recovery) {
                phase = Phase.RECOVERY;
                weekLoad = load * RECOVERY_FACTORS[i];
            } else if (toRace < taper) {
                phase = toRace == 0 ? Phase.RACE : Phase.TAPER;
                weekLoad = load * TAPER_FACTORS[toRace];
            } else {
                phase = step < base ? Phase.BASE : step < base + build ? Phase.BUILD : Phase.SPECIFIC;
                // Une semaine allégée sur quatre, sauf juste avant l'affûtage, qui allège déjà.
                lighter = step % 4 == 3 && toRace > taper;
                if (!lighter && step > 0) load = Math.min(peak, load * WEEKLY_GROWTH);
                weekLoad = lighter ? load * LIGHT_WEEK : load;
            }
            planWeek(start.plusWeeks(i), phase, lighter, weekLoad, goal, i);
        }
        return load * .85;
    }

    private void warn(Goal goal, RaceFormat format, int weeks, Goal previous, double load) {
        String name = "« " + goal.name() + " »";
        int beginnerPeak = format.peakMinutes(Level.BEGINNER);
        if (previous == null && weeks < format.recommendedWeeks) {
            warnings.add("Il reste " + weeks + " semaine" + (weeks > 1 ? "s" : "") + " de préparation pour " + name + " ; il en faudrait plutôt "
                    + format.recommendedWeeks + ". Vise surtout à finir en forme.");
        }
        if (previous != null && weeks <= previous.method().recoveryWeeks + format.taperWeeks) {
            warnings.add(name + " est très proche de « " + previous.name() + " » : le plan privilégie la récupération.");
        }
        if (athlete.maxWeeklyMinutes() < beginnerPeak * .75) {
            warnings.add("Ton temps maximum par semaine est faible pour préparer " + name + ". Ajoute du temps si tu peux.");
        }
        if (load < beginnerPeak * .4) {
            warnings.add("Ton volume actuel est bas pour " + name + " : la progression reste volontairement lente pour limiter le risque de blessure.");
        }
        if (format.triathlon() && athlete.days().size() < 3) {
            warnings.add("Avec moins de 3 jours disponibles, il est difficile de travailler les trois sports pour " + name + ".");
        }
    }

    private void planWeek(LocalDate week, Phase phase, boolean lighter, double load, Goal goal, int index) {
        List<PlannedWorkout> planned = new ArrayList<>();
        boolean raceThisWeek = false;
        for (Goal g : goals) {
            if (!monday(g.date()).equals(week)) continue;
            PlannedWorkout race = factory.race(g);
            planned.add(race);
            raceThisWeek = true;
            if (phase != Phase.RACE) {
                double before = g.priority() == Priority.C ? load : load * .8;
                load = Math.max(load * .4, before - race.durationMin());
            }
        }
        LocalDate lastDay = week.plusDays(6);
        if (phase == Phase.RACE) {
            LocalDate eve = goal.date().minusDays(1);
            lastDay = eve.minusDays(1);
            // Course un lundi : la veille appartient à la semaine précédente, déjà allégée.
            if (!eve.isBefore(week) && athlete.days().contains(eve.getDayOfWeek()) && !blocked.contains(eve)) {
                planned.add(factory.opener(eve, goal));
            }
        }
        List<LocalDate> dates = new ArrayList<>();
        for (LocalDate d = week; !d.isAfter(lastDay); d = d.plusDays(1)) {
            if (athlete.days().contains(d.getDayOfWeek()) && !blocked.contains(d)) dates.add(d);
        }
        if (!dates.isEmpty()) {
            boolean gentle = lighter || phase == Phase.RECOVERY;
            if (goal.method().triathlon()) triathlonWeek(planned, dates, phase, gentle, raceThisWeek, load, goal, index);
            else runWeek(planned, dates, phase, gentle, raceThisWeek, load, goal, index);
        }
        workouts.addAll(planned);
        weeks.add(new Week(week, phase, lighter, planned.stream().mapToInt(PlannedWorkout::durationMin).sum(), goal.id()));
    }

    private void runWeek(List<PlannedWorkout> planned, List<LocalDate> dates, Phase phase, boolean gentle, boolean noLong,
                         double load, Goal goal, int index) {
        int cap = switch (athlete.level()) { case BEGINNER -> 4; case INTERMEDIATE -> 5; case ADVANCED -> 6; };
        int count = Math.min(dates.size(), Math.clamp(Math.round(load / 45), 2, cap));
        List<Slot> slots = new ArrayList<>();
        if (!noLong) slots.add(Slot.LONG_RUN);
        if (!gentle && count >= 3) slots.add(Slot.RUN_QUALITY);
        if (!gentle && !noLong && count >= 5 && (phase == Phase.BUILD || phase == Phase.SPECIFIC)) slots.add(Slot.RUN_QUALITY);
        while (slots.size() < count) slots.add(Slot.RUN_EASY);

        double share = switch (count) { case 1 -> 1; case 2 -> .55; case 3 -> .42; case 4 -> .35; default -> .30; };
        if (goal.method() == RaceFormat.MARATHON && count > 2) share *= 1.25; // la sortie longue y compte davantage
        int longCap = athlete.level() == Level.BEGINNER ? Math.min(150, goal.method().longRunCap) : goal.method().longRunCap;
        int longMinutes = bounded(load * share, 30, longCap);
        int qualityMinutes = bounded(load * .24, 35, 75);
        double rest = load;
        int easyCount = 0;
        for (Slot s : slots) {
            if (s == Slot.LONG_RUN) rest -= longMinutes;
            else if (s == Slot.RUN_QUALITY) rest -= qualityMinutes;
            else easyCount++;
        }
        int easyMinutes = easyCount == 0 ? 30 : bounded(rest / easyCount, 20, phase == Phase.RACE ? 45 : athlete.level() == Level.ADVANCED ? 80 : 65);
        int rotation = phase == Phase.RACE ? 0 : index; // dernière séance rythmée à l'allure de course
        boolean strides = phase != Phase.RECOVERY;
        for (Slot wanted : slots) {
            Slot slot = wanted;
            LocalDate day = pick(planned, dates, slot, 1);
            if (day == null) { // aucun jour ne convient à un effort : on garde le volume en facile
                slot = slot.easier();
                day = pick(planned, dates, slot, 1);
            }
            if (day == null) continue;
            switch (slot) {
                case LONG_RUN -> planned.add(factory.longSession(day, Sport.RUN, longMinutes, raceLong(phase, gentle, index, goal), goal));
                case RUN_QUALITY -> planned.add(factory.quality(day, Sport.RUN, qualityMinutes, phase, rotation++, goal));
                default -> {
                    planned.add(factory.easy(day, Sport.RUN, easyMinutes, strides, goal));
                    strides = false;
                }
            }
        }
    }

    private void triathlonWeek(List<PlannedWorkout> planned, List<LocalDate> dates, Phase phase, boolean gentle, boolean noLong,
                               double load, Goal goal, int index) {
        RaceFormat format = goal.method();
        int cap = switch (athlete.level()) { case BEGINNER -> 6; case INTERMEDIATE -> 8; case ADVANCED -> 9; };
        int count = Math.min(dates.size() * 2, Math.clamp(Math.round(load / 55), 3, cap));
        List<Slot> slots = new ArrayList<>(TRI_ORDER.subList(0, count));
        if (noLong) slots.replaceAll(s -> s == Slot.LONG_BIKE || s == Slot.LONG_RUN ? s.easier() : s);
        if (gentle) slots.replaceAll(s -> s == Slot.LONG_BIKE || s == Slot.LONG_RUN ? s : s.easier());

        double swim = load * format.swimShare, bike = load * format.bikeShare, run = load - swim - bike;
        int swims = count(slots, Sport.SWIM), bikes = count(slots, Sport.BIKE), runs = count(slots, Sport.RUN);
        boolean brick = slots.contains(Slot.LONG_BIKE) && !gentle && (phase == Phase.BUILD || phase == Phase.SPECIFIC)
                && index % 2 == 0 && load >= 180;
        int brickMinutes = brick ? bounded(run * .18, 10, 40) : 0;
        run -= brickMinutes;
        int swimMinutes = bounded(swim / Math.max(1, swims), 30, 75);
        int rotation = phase == Phase.RACE ? 0 : index;
        int longBike = bounded(bike * (bikes == 1 ? .8 : .6), 40, format.longBikeCap);
        int otherBike = bounded(!slots.contains(Slot.LONG_BIKE) ? bike / bikes : (bike - longBike) / Math.max(1, bikes - 1), 30, phase == Phase.RACE ? 60 : 100);
        int longRun = bounded(run * (runs == 2 ? .58 : .45), 30, format.longRunCap);
        int otherRun = bounded(!slots.contains(Slot.LONG_RUN) ? run / Math.max(1, runs) : (run - longRun) / Math.max(1, runs - 1), 20, phase == Phase.RACE ? 40 : 55);

        for (Slot wanted : slots) {
            Slot slot = wanted;
            LocalDate day = pick(planned, dates, slot, 2);
            if (day == null) {
                slot = slot.easier();
                day = pick(planned, dates, slot, 2);
            }
            if (day == null) continue;
            Sport sport = slot.sport;
            planned.add(switch (slot) {
                case LONG_BIKE -> factory.longSession(day, sport, longBike, raceLong(phase, gentle, index, goal), goal);
                case LONG_RUN -> factory.longSession(day, sport, longRun, false, goal);
                case BIKE_QUALITY -> factory.quality(day, sport, Math.max(40, otherBike), phase, rotation, goal);
                case RUN_QUALITY -> factory.quality(day, sport, Math.max(35, otherRun), phase, rotation, goal);
                case BIKE_EASY -> factory.easy(day, sport, otherBike, false, goal);
                case RUN_EASY -> factory.easy(day, sport, otherRun, phase != Phase.RECOVERY, goal);
                case SWIM_TECHNIQUE -> factory.swim(day, swimMinutes, SwimKind.TECHNIQUE, phase, goal);
                case SWIM_QUALITY -> factory.swim(day, swimMinutes, SwimKind.QUALITY, phase, goal);
                case SWIM_ENDURANCE -> factory.swim(day, swimMinutes, SwimKind.ENDURANCE, phase, goal);
            });
            if (slot == Slot.LONG_BIKE && brick) planned.add(factory.brick(day, brickMinutes, goal));
        }
    }

    private static int count(List<Slot> slots, Sport sport) { return (int) slots.stream().filter(s -> s.sport == sport).count(); }

    /** De l'allure course dans la sortie longue, une semaine sur deux, pour les formats longs. */
    private static boolean raceLong(Phase phase, boolean gentle, int index, Goal goal) {
        RaceFormat f = goal.method();
        boolean suits = f == RaceFormat.HALF_MARATHON || f == RaceFormat.MARATHON || f.triathlon() && f != RaceFormat.TRI_S;
        return suits && phase == Phase.SPECIFIC && !gentle && index % 2 == 1;
    }

    /** Choisit le jour qui espace le mieux les efforts. Renvoie null si aucun jour ne convient. */
    private LocalDate pick(List<PlannedWorkout> planned, List<LocalDate> dates, Slot slot, int perDay) {
        boolean weekLong = slot == Slot.LONG_BIKE || slot == Slot.LONG_RUN && perDay == 1;
        LocalDate best = null;
        int bestScore = Integer.MAX_VALUE;
        for (LocalDate day : dates) {
            if (slot.hard && noHard.contains(day)) continue;
            int score = 0, sameDay = 0;
            boolean clash = false;
            for (List<PlannedWorkout> list : List.of(planned, workouts)) {
                for (PlannedWorkout w : list) {
                    long gap = Math.abs(ChronoUnit.DAYS.between(w.date(), day));
                    if (gap > 1) continue;
                    if (gap == 0) {
                        sameDay++;
                        clash |= w.sport() == slot.sport;
                        score += slot.hard && w.hard() ? 60 : 12;
                    } else {
                        score += slot.hard && w.hard() ? 20 : 1;
                        if (w.sport() == slot.sport) score += 3;
                    }
                }
            }
            if (clash || sameDay >= perDay) continue;
            if (weekLong && day.getDayOfWeek() == athlete.longDay()) return day;
            if (score < bestScore) {
                bestScore = score;
                best = day;
            }
        }
        return best;
    }

    private static int bounded(double minutes, int min, int max) {
        return Math.clamp(Math.round(minutes / 5) * 5, min, max);
    }
}
