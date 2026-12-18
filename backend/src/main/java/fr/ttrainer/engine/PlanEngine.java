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
import java.util.Map;
import java.util.Set;

/**
 * Construit un plan périodisé jusqu'à la dernière course. Déterministe et sans accès aux données :
 * les mêmes entrées donnent toujours le même plan.
 */
public final class PlanEngine {
    private static final double WEEKLY_GROWTH = 1.07;
    private static final double LIGHT_WEEK = .70;
    private static final double EASED_WEEK = .80;
    private static final double[] TAPER_FACTORS = {.45, .60, .78}; // semaine de course, puis en remontant
    private static final double[] RECOVERY_FACTORS = {.35, .55, .70};

    private enum Slot {
        LONG_RUN(Sport.RUN, true), RUN_QUALITY(Sport.RUN, true), RUN_EASY(Sport.RUN, false),
        LONG_BIKE(Sport.BIKE, true), BIKE_QUALITY(Sport.BIKE, true), BIKE_EASY(Sport.BIKE, false),
        SWIM_QUALITY(Sport.SWIM, true), SWIM_TECHNIQUE(Sport.SWIM, false), SWIM_ENDURANCE(Sport.SWIM, false),
        STRENGTH(Sport.STRENGTH, false);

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
    private final Map<LocalDate, Adjust> adjustments;

    /** Séance ajoutée hors du calcul du plan. La zone RACE n'est pas permise : elle dépend d'une course. */
    public static PlannedWorkout custom(Athlete athlete, LocalDate date, Sport sport, String title, String purpose, List<CustomBlock> blocks) {
        if (blocks.stream().flatMap(b -> b.steps().stream()).anyMatch(s -> s.zone() == Zone.RACE)) throw new IllegalArgumentException("zone RACE");
        return new WorkoutFactory(athlete).custom(date, sport, title, purpose, blocks);
    }

    /** Zones calculées depuis les repères du profil. */
    public static Zones computedZones(Athlete athlete) { return WorkoutFactory.computed(athlete); }

    private PlanEngine(Athlete athlete, List<Goal> goals, Map<LocalDate, Adjust> adjustments) {
        this.adjustments = adjustments;
        this.athlete = athlete;
        this.factory = new WorkoutFactory(athlete);
        this.goals = goals.stream().sorted(Comparator.comparing(Goal::date)).toList();
    }

    /** @param anchor début de la préparation ; le plan commence le lundi de cette semaine */
    public static Plan generate(Athlete athlete, List<Goal> goals, LocalDate anchor) {
        return generate(athlete, goals, anchor, Map.of());
    }

    /** @param adjustments réglages décidés par les bilans de semaine, par lundi */
    public static Plan generate(Athlete athlete, List<Goal> goals, LocalDate anchor, Map<LocalDate, Adjust> adjustments) {
        return new PlanEngine(athlete, goals, adjustments).run(monday(anchor));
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
        double load = startLoad;
        double peak = Math.min(athlete.maxWeeklyMinutes(), Math.max(startLoad, format.peakMinutes(level(format))));
        // Forme actuelle : plus le volume de départ est loin du pic visé, plus le foncier dure et plus le travail intense attend.
        int[] split = split(training, startLoad / Math.max(1, peak), format);
        int base = split[0], build = split[1], specific = split[2];
        warn(goal, format, total, previous, load);

        Phase current = null;
        int turn = 0;
        for (int i = 0; i < total; i++) {
            int step = i - recovery;
            int toRace = total - 1 - i;
            boolean lighter = false;
            double weekLoad;
            Phase phase;
            int rank, length;
            if (i < recovery) {
                phase = Phase.RECOVERY;
                rank = i;
                length = recovery;
                weekLoad = load * RECOVERY_FACTORS[i];
            } else if (toRace < taper) {
                phase = toRace == 0 ? Phase.RACE : Phase.TAPER;
                rank = taper - 1 - toRace;
                length = phase == Phase.RACE ? 1 : taper - 1;
                weekLoad = load * TAPER_FACTORS[toRace];
            } else {
                phase = step < base ? Phase.BASE : step < base + build ? Phase.BUILD : Phase.SPECIFIC;
                rank = phase == Phase.BASE ? step : phase == Phase.BUILD ? step - base : step - base - build;
                length = phase == Phase.BASE ? base : phase == Phase.BUILD ? build : specific;
                // Une semaine allégée sur quatre, sauf juste avant l'affûtage, qui allège déjà.
                lighter = step % 4 == 3 && toRace > taper;
                Adjust adjust = adjustments.get(start.plusWeeks(i));
                if (!lighter && step > 0 && adjust == null) load = Math.min(peak, load * WEEKLY_GROWTH);
                weekLoad = lighter ? load * LIGHT_WEEK : adjust == Adjust.EASE ? load * EASED_WEEK : load;
            }
            if (phase != current) {
                current = phase;
                turn = 0;
            }
            planWeek(start.plusWeeks(i), new Stage(phase, rank, length, lighter, turn), weekLoad, goal, i);
            if (!lighter) turn++;
        }
        return load * .85;
    }

    /**
     * Semaines de foncier, développement et spécifique selon la durée de préparation et la forme actuelle
     * (volume de départ / pic visé). Méthode : docs/methode-entrainement.md, 1.8.
     */
    static int[] split(int training, double form, RaceFormat format) {
        if (training <= 3) return new int[]{0, 0, training};
        if (training < 8) {
            int base = form >= .6 ? 0 : 1;
            int specific = Math.max(2, (training - base) * 2 / 5);
            return new int[]{base, training - base - specific, specific};
        }
        double baseShare = form < .6 ? .5 : form > .85 ? .3 : .4;
        int base = (int) Math.round(training * baseShare);
        int build = (int) Math.round(training * .3);
        // Sur une longue préparation, le spécifique est plafonné : le surplus va au foncier.
        int cap = SessionLibrary.group(format) == SessionLibrary.Group.SHORT ? 6 : 8;
        int specific = Math.min(cap, training - base - build);
        return new int[]{training - build - specific, build, specific};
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

    /** Niveau qui règle le volume d'un cycle : celui de la course à pied, ou la moyenne des trois sports en triathlon. */
    private Level level(RaceFormat format) { return format.triathlon() ? athlete.triathlonLevel() : athlete.level(Sport.RUN); }

    private void planWeek(LocalDate week, Stage stage, double load, Goal goal, int index) {
        Phase phase = stage.phase();
        boolean lighter = stage.lighter();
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
        Fixed fixed = fixedSessions(planned, week, lastDay);
        if (!dates.isEmpty()) {
            boolean triathlon = goal.method().triathlon();
            // Le temps de la semaine couvre tout : le renforcement, puis la natation et le vélo d'un coureur, en prennent au plus un quart.
            double room = load * .25;
            int strengthMinutes = factory.strength(week, stage).durationMin(), strengths = 0;
            while (strengths < strengthWanted(stage, fixed) && room >= strengthMinutes) {
                strengths++;
                room -= strengthMinutes;
            }
            int[] cross = new int[2];
            if (!triathlon) {
                for (int i = 0; i < 2; i++) {
                    Sport sport = i == 0 ? Sport.SWIM : Sport.BIKE;
                    int minutes = crossMinutes(sport, stage);
                    while (cross[i] < crossWanted(sport, stage, fixed) && room >= minutes) {
                        cross[i]++;
                        room -= minutes;
                    }
                }
            }
            double endurance = load * .75 + room;
            if (triathlon) triathlonWeek(planned, dates, stage, raceThisWeek, endurance, goal, index, fixed);
            else {
                runWeek(planned, dates, stage, raceThisWeek, endurance, goal, index, fixed);
                crossWeek(planned, dates, stage, goal, cross);
            }
            strengthWeek(planned, dates, stage, strengths);
        }
        workouts.addAll(planned);
        weeks.add(new Week(week, phase, lighter, planned.stream().mapToInt(PlannedWorkout::durationMin).sum(), goal.id()));
    }

    /** Séances de course voulues dans la semaine, de la plus utile à la moins utile. */
    private List<Slot> runSlots(Stage stage, boolean noLong, double load, Fixed fixed, int days) {
        Phase phase = stage.phase();
        boolean gentle = stage.gentle();
        Level level = athlete.level(Sport.RUN);
        int cap = switch (level) { case BEGINNER -> 4; case INTERMEDIATE -> 5; case ADVANCED -> 6; };
        Integer runs = athlete.sessions().get(Sport.RUN);
        int total = runs != null ? runs : Math.clamp(Math.round(load / 45), 2, cap);
        int count = Math.min(days, Math.max(0, total - fixed.count(Sport.RUN)));
        // Une séance fixe intense remplace une séance de qualité. Un débutant n'a qu'une séance clé par semaine.
        int qualities = (!gentle && total >= 3 ? 1 : 0)
                + (!gentle && !noLong && total >= 5 && level != Level.BEGINNER && (phase == Phase.BUILD || phase == Phase.SPECIFIC) ? 1 : 0)
                - fixed.hard(Sport.RUN);
        List<Slot> slots = new ArrayList<>();
        if (!noLong) slots.add(Slot.LONG_RUN);
        for (int i = 0; i < qualities; i++) slots.add(Slot.RUN_QUALITY);
        while (slots.size() < count) slots.add(Slot.RUN_EASY);
        while (slots.size() > count) slots.removeLast();
        return slots;
    }

    private void runWeek(List<PlannedWorkout> planned, List<LocalDate> dates, Stage stage, boolean noLong,
                         double load, Goal goal, int index, Fixed fixed) {
        Phase phase = stage.phase();
        Level level = athlete.level(Sport.RUN);
        List<Slot> slots = runSlots(stage, noLong, load, fixed, dates.size());
        load = Math.max(0, load - fixed.minutes(Sport.RUN));
        boolean light = light(stage);
        fit(slots, load, light);
        if (slots.isEmpty()) return;
        int qualities = (int) slots.stream().filter(s -> s == Slot.RUN_QUALITY).count();
        int total = slots.size() + fixed.count(Sport.RUN);

        double share = switch (total) { case 1 -> 1; case 2 -> .55; case 3 -> .42; case 4 -> .35; default -> .30; };
        if (goal.method() == RaceFormat.MARATHON && total > 2) share *= 1.25; // la sortie longue y compte davantage
        int longCap = level == Level.BEGINNER ? Math.min(150, goal.method().longRunCap) : goal.method().longRunCap;
        int minLong = minimum(Slot.LONG_RUN, light);
        int others = sumMin(slots, light) - (slots.contains(Slot.LONG_RUN) ? minLong : 0);
        int longMinutes = bounded(Math.min(load * share, load - others), minLong, longCap);
        boolean longRace = goal.method() == RaceFormat.HALF_MARATHON || goal.method() == RaceFormat.MARATHON;
        int qualityMinutes = bounded(load * .24, minimum(Slot.RUN_QUALITY, light), phase == Phase.SPECIFIC && longRace ? 95 : 75);
        double rest = load;
        int easyCount = 0;
        for (Slot s : slots) {
            if (s == Slot.LONG_RUN) rest -= longMinutes;
            else if (s == Slot.RUN_QUALITY) rest -= qualityMinutes;
            else easyCount++;
        }
        int easyMinutes = easyCount == 0 ? 30 : bounded(rest / easyCount, minimum(Slot.RUN_EASY, light), phase == Phase.RACE ? 45 : level == Level.ADVANCED ? 80 : 65);
        // Chaque phase commence par sa séance principale ; avec deux séances clés, la semaine prend une paire (vitesse + seuil).
        int rotation = stage.turn() * Math.max(1, qualities);
        int easyRank = 0;
        for (Slot wanted : slots) {
            Slot slot = wanted;
            LocalDate day = pick(planned, dates, slot, 1);
            if (day == null) { // aucun jour ne convient à un effort : on garde le volume en facile
                slot = slot.easier();
                day = pick(planned, dates, slot, 1);
            }
            if (day == null) continue;
            switch (slot) {
                case LONG_RUN -> planned.add(factory.longSession(day, Sport.RUN, longMinutes, stage, raceLong(stage, goal), goal));
                case RUN_QUALITY -> planned.add(factory.quality(day, Sport.RUN, qualityMinutes, stage, rotation++, goal));
                default -> planned.add(factory.easy(day, Sport.RUN, easyMinutes, stage, easyRank++, goal));
            }
        }
    }

    /** Séances de triathlon voulues dans la semaine, de la plus utile à la moins utile. */
    private List<Slot> triSlots(Stage stage, boolean noLong, double load, Fixed fixed, int days) {
        boolean gentle = stage.gentle();
        int cap = switch (athlete.triathlonLevel()) { case BEGINNER -> 6; case INTERMEDIATE -> 8; case ADVANCED -> 9; };
        List<Slot> auto = TRI_ORDER.subList(0, Math.clamp(Math.round(load / 55), 3, cap));
        List<Sport> sports = List.of(Sport.SWIM, Sport.BIKE, Sport.RUN);
        int[] limit = new int[Sport.values().length];
        for (Sport s : sports) {
            Integer wanted = athlete.sessions().get(s);
            limit[s.ordinal()] = Math.max(0, (wanted != null ? wanted : count(auto, s)) - fixed.count(s));
        }
        List<Slot> slots = new ArrayList<>();
        for (Slot s : TRI_ORDER) if (count(slots, s.sport) < limit[s.sport.ordinal()]) slots.add(s);
        for (Sport s : sports) {
            Slot extra = s == Sport.SWIM ? Slot.SWIM_ENDURANCE : s == Sport.BIKE ? Slot.BIKE_EASY : Slot.RUN_EASY;
            while (count(slots, s) < limit[s.ordinal()]) slots.add(extra);
        }
        while (slots.size() > days * 2) slots.removeLast();
        slots.replaceAll(s -> s.name().endsWith("QUALITY") && fixed.hard(s.sport) > 0 ? s.easier() : s);
        if (noLong) slots.replaceAll(s -> s == Slot.LONG_BIKE || s == Slot.LONG_RUN ? s.easier() : s);
        if (gentle) slots.replaceAll(s -> s == Slot.LONG_BIKE || s == Slot.LONG_RUN ? s : s.easier());
        // Une séance rendue facile reprend son rang : une course facile passe après la natation et le vélo de qualité.
        slots.sort(Comparator.comparingInt(TRI_ORDER::indexOf));
        return slots;
    }

    private void triathlonWeek(List<PlannedWorkout> planned, List<LocalDate> dates, Stage stage, boolean noLong,
                               double load, Goal goal, int index, Fixed fixed) {
        RaceFormat format = goal.method();
        Phase phase = stage.phase();
        boolean gentle = stage.gentle(), light = light(stage);
        int[] easyRank = new int[Sport.values().length];
        List<Sport> sports = List.of(Sport.SWIM, Sport.BIKE, Sport.RUN);
        List<Slot> slots = triSlots(stage, noLong, load, fixed, dates.size());
        int fixedMinutes = sports.stream().mapToInt(fixed::minutes).sum();
        fit(slots, load - fixedMinutes, light);

        // Chaque séance a sa durée minimale ; le temps qui reste va aux sports en retard sur leur part du triathlon.
        double spare = Math.max(0, load - fixedMinutes - sumMin(slots, light));
        double[] own = new double[Sport.values().length], want = new double[Sport.values().length];
        double wantSum = 0;
        for (Sport s : sports) {
            List<Slot> mine = slots.stream().filter(x -> x.sport == s).toList();
            own[s.ordinal()] = sumMin(mine, light);
            double share = s == Sport.SWIM ? format.swimShare : s == Sport.BIKE ? format.bikeShare : 1 - format.swimShare - format.bikeShare;
            want[s.ordinal()] = mine.isEmpty() ? 0 : Math.max(0, load * share - fixed.minutes(s) - own[s.ordinal()]);
            wantSum += want[s.ordinal()];
        }
        double minSum = sumMin(slots, light);
        double[] budget = new double[Sport.values().length];
        for (Sport s : sports) {
            int i = s.ordinal();
            budget[i] = own[i] + (wantSum > 0 ? spare * want[i] / wantSum : minSum > 0 ? spare * own[i] / minSum : 0);
        }
        double swim = budget[Sport.SWIM.ordinal()], bike = budget[Sport.BIKE.ordinal()], run = budget[Sport.RUN.ordinal()];
        int swims = count(slots, Sport.SWIM), bikes = count(slots, Sport.BIKE), runs = count(slots, Sport.RUN);
        boolean brick = slots.contains(Slot.LONG_BIKE) && !gentle && (phase == Phase.BUILD || phase == Phase.SPECIFIC)
                && index % 2 == 0 && load >= 180;
        int brickMinutes = brick ? bounded(run * .18, 10, 40) : 0;
        run -= brickMinutes;
        int swimMinutes = bounded(swim / Math.max(1, swims), minimum(Slot.SWIM_TECHNIQUE, light), 75);
        int rotation = stage.turn(); // chaque phase commence par sa séance principale, puis elles tournent
        boolean hasLongBike = slots.contains(Slot.LONG_BIKE), hasLongRun = slots.contains(Slot.LONG_RUN);
        int otherBikes = sumMin(slots.stream().filter(s -> s.sport == Sport.BIKE && s != Slot.LONG_BIKE).toList(), light);
        int otherRuns = sumMin(slots.stream().filter(s -> s.sport == Sport.RUN && s != Slot.LONG_RUN).toList(), light);
        int longBike = bounded(Math.min(bike * (bikes == 1 ? 1 : .6), bike - otherBikes), minimum(Slot.LONG_BIKE, light), format.longBikeCap);
        int otherBike = bounded(!hasLongBike ? bike / Math.max(1, bikes) : (bike - longBike) / Math.max(1, bikes - 1),
                minimum(Slot.BIKE_EASY, light), phase == Phase.RACE ? 60 : 100);
        int longRun = bounded(Math.min(run * (runs == 1 ? 1 : runs == 2 ? .58 : .45), run - otherRuns), minimum(Slot.LONG_RUN, light), format.longRunCap);
        int otherRun = bounded(!hasLongRun ? run / Math.max(1, runs) : (run - longRun) / Math.max(1, runs - 1),
                minimum(Slot.RUN_EASY, light), phase == Phase.RACE ? 40 : 55);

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
                case LONG_BIKE -> factory.longSession(day, sport, longBike, stage, raceLong(stage, goal), goal);
                case LONG_RUN -> factory.longSession(day, sport, longRun, stage, false, goal);
                case BIKE_QUALITY -> factory.quality(day, sport, Math.max(minimum(Slot.BIKE_QUALITY, light), otherBike), stage, rotation, goal);
                case RUN_QUALITY -> factory.quality(day, sport, Math.max(minimum(Slot.RUN_QUALITY, light), otherRun), stage, rotation, goal);
                case BIKE_EASY -> factory.easy(day, sport, otherBike, stage, easyRank[sport.ordinal()]++, goal);
                case RUN_EASY -> factory.easy(day, sport, otherRun, stage, easyRank[sport.ordinal()]++, goal);
                case SWIM_TECHNIQUE -> factory.swim(day, swimMinutes, SwimKind.TECHNIQUE, stage, goal);
                case SWIM_QUALITY -> factory.swim(day, swimMinutes, SwimKind.QUALITY, stage, goal);
                case SWIM_ENDURANCE -> factory.swim(day, swimMinutes, SwimKind.ENDURANCE, stage, goal);
                case STRENGTH -> factory.strength(day, stage); // jamais dans une liste de triathlon
            });
            if (slot == Slot.LONG_BIKE && brick) planned.add(factory.brick(day, brickMinutes, stage, goal));
        }
    }

    /** Séances fixes en nombre, minutes et séances intenses, par sport. */
    private record Fixed(int[] counts, int[] minutes, int[] hards) {
        int count(Sport s) { return counts[s.ordinal()]; }

        int minutes(Sport s) { return minutes[s.ordinal()]; }

        int hard(Sport s) { return hards[s.ordinal()]; }
    }

    /** Place les activités fixes de la semaine, sauf les jours réservés autour d'une course. */
    private Fixed fixedSessions(List<PlannedWorkout> planned, LocalDate week, LocalDate lastDay) {
        int n = Sport.values().length;
        Fixed fixed = new Fixed(new int[n], new int[n], new int[n]);
        for (FixedActivity a : athlete.fixed()) {
            LocalDate date = week.plusDays(a.day().ordinal());
            if (date.isAfter(lastDay) || blocked.contains(date)) continue;
            PlannedWorkout w = factory.fixed(date, a, a.intensity() == Intensity.HARD && noHard.contains(date));
            planned.add(w);
            int s = a.sport().ordinal();
            fixed.counts[s]++;
            fixed.minutes[s] += a.minutes();
            if (w.hard()) fixed.hards[s]++;
        }
        return fixed;
    }

    /** Natation ou vélo voulus par un coureur cette semaine : moins à l'approche de la course, aucun la semaine de course. */
    private int crossWanted(Sport sport, Stage stage, Fixed fixed) {
        int n = Math.max(0, athlete.sessions().getOrDefault(sport, 0) - fixed.count(sport));
        return switch (stage.phase()) { case RACE -> 0; case TAPER, RECOVERY -> Math.min(n, 1); default -> n; };
    }

    private static int crossMinutes(Sport sport, Stage stage) {
        return sport == Sport.SWIM ? (stage.gentle() ? 35 : 45) : (stage.gentle() ? 45 : 60);
    }

    /**
     * Natation et vélo demandés par un coureur : du travail complémentaire facile, pris sur le temps de la semaine,
     * qui s'allège à l'approche de la course comme le renforcement.
     *
     * @param counts séances de natation puis de vélo que le temps de la semaine permet
     */
    private void crossWeek(List<PlannedWorkout> planned, List<LocalDate> dates, Stage stage, Goal goal, int[] counts) {
        for (Sport sport : List.of(Sport.SWIM, Sport.BIKE)) {
            int n = counts[sport == Sport.SWIM ? 0 : 1];
            for (int i = 0; i < n; i++) {
                // Natation : technique et endurance en alternance ; vélo : endurance.
                SwimKind kind = i % 2 == 0 ? SwimKind.TECHNIQUE : SwimKind.ENDURANCE;
                Slot slot = sport == Sport.SWIM ? (kind == SwimKind.TECHNIQUE ? Slot.SWIM_TECHNIQUE : Slot.SWIM_ENDURANCE) : Slot.BIKE_EASY;
                LocalDate day = pick(planned, dates, slot, 1);
                if (day == null) day = pick(planned, dates, slot, 2);
                if (day == null) break;
                planned.add(sport == Sport.SWIM
                        ? factory.swim(day, crossMinutes(sport, stage), kind, stage, goal)
                        : factory.easy(day, Sport.BIKE, crossMinutes(sport, stage), stage, i, goal));
            }
        }
    }

    /** Le renforcement s'allège à l'approche de la course et disparaît la semaine de course. */
    private int strengthWanted(Stage stage, Fixed fixed) {
        int n = Math.max(0, athlete.sessions().getOrDefault(Sport.STRENGTH, 0) - fixed.count(Sport.STRENGTH));
        return switch (stage.phase()) { case RACE -> 0; case TAPER, RECOVERY -> Math.min(n, 1); default -> n; };
    }

    private void strengthWeek(List<PlannedWorkout> planned, List<LocalDate> dates, Stage stage, int n) {
        for (int i = 0; i < n; i++) {
            LocalDate day = pick(planned, dates, Slot.STRENGTH, 3);
            if (day == null) return;
            planned.add(factory.strength(day, stage));
        }
    }

    /**
     * Durée en dessous de laquelle une séance perd son sens : une sortie longue de 30 min n'en est pas une, un fractionné
     * a besoin d'un vrai échauffement. Plus courte en semaine allégée, en affûtage et la semaine de course.
     */
    private static int minimum(Slot slot, boolean light) {
        int minutes = switch (slot) {
            case LONG_RUN -> 50;
            case RUN_QUALITY -> 45;
            case LONG_BIKE -> 75;
            case BIKE_QUALITY -> 50;
            case BIKE_EASY -> 45;
            default -> 30; // course facile, natation
        };
        return light ? (int) Math.round(minutes * .75 / 5) * 5 : minutes;
    }

    private static int sumMin(List<Slot> slots, boolean light) { return slots.stream().mapToInt(s -> minimum(s, light)).sum(); }

    private static boolean light(Stage stage) {
        return stage.gentle() || stage.phase() == Phase.TAPER || stage.phase() == Phase.RACE;
    }

    /** Le nombre de séances voulu est une cible : sans le temps pour leur durée minimale, les moins utiles (en fin de liste) sautent. */
    private static void fit(List<Slot> slots, double minutes, boolean light) {
        while (!slots.isEmpty() && sumMin(slots, light) > minutes) slots.removeLast();
    }

    /**
     * Temps par semaine qu'il faut pour faire toutes les séances voulues à leur durée minimale, activités fixes
     * de course, vélo et natation comprises. En dessous, le plan retire des séances.
     */
    public static int minimumWeek(Athlete athlete, RaceFormat format) {
        PlanEngine engine = new PlanEngine(athlete, List.of(), Map.of());
        int n = Sport.values().length;
        Fixed fixed = new Fixed(new int[n], new int[n], new int[n]);
        for (FixedActivity a : athlete.fixed()) {
            int s = a.sport().ordinal();
            fixed.counts[s]++;
            fixed.minutes[s] += a.minutes();
            if (a.intensity() == Intensity.HARD) fixed.hards[s]++;
        }
        Stage stage = new Stage(Phase.BUILD, 0, 4, false, 0);
        double load = athlete.maxWeeklyMinutes();
        int days = athlete.days().size();
        List<Slot> slots = format.triathlon() ? engine.triSlots(stage, false, load, fixed, days) : engine.runSlots(stage, false, load, fixed, days);
        int main = sumMin(slots, false) + fixed.minutes(Sport.SWIM) + fixed.minutes(Sport.BIKE) + fixed.minutes(Sport.RUN);
        int extras = engine.strengthWanted(stage, fixed) * engine.factory.strength(LocalDate.EPOCH, stage).durationMin();
        if (!format.triathlon()) {
            for (Sport s : List.of(Sport.SWIM, Sport.BIKE)) extras += engine.crossWanted(s, stage, fixed) * crossMinutes(s, stage);
        }
        return (int) Math.max(main + extras, Math.ceil(extras / .25));
    }

    private static int count(List<Slot> slots, Sport sport) { return (int) slots.stream().filter(s -> s.sport == sport).count(); }

    /** De l'allure course dans la sortie longue pour les formats longs, en alternance avec la séance d'allure course de la semaine. */
    private static boolean raceLong(Stage stage, Goal goal) {
        RaceFormat f = goal.method();
        boolean suits = f == RaceFormat.HALF_MARATHON || f == RaceFormat.MARATHON || f.triathlon() && f != RaceFormat.TRI_S;
        return suits && stage.phase() == Phase.SPECIFIC && !stage.gentle() && stage.turn() % 2 == 1;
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
                        if (slot == Slot.STRENGTH && w.hard() && w.date().isAfter(day)) score += 15; // jambes fraîches pour la séance clé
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
