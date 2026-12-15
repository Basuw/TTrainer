package fr.ttrainer.progress;

import fr.ttrainer.activity.Activity;
import fr.ttrainer.activity.ActivityRepository;
import fr.ttrainer.common.ApiException;
import fr.ttrainer.engine.Paces;
import fr.ttrainer.engine.Sport;
import fr.ttrainer.engine.WorkoutType;
import fr.ttrainer.plan.Workout;
import fr.ttrainer.plan.WorkoutRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Records, trophées et niveau estimé, calculés à partir des résultats, des séances faites et des activités de la montre. */
@Service
@Transactional
public class ProgressService {
    /** Distances de référence, avec leur nom. */
    static final Map<Integer, String> DISTANCES = new LinkedHashMap<>();

    static {
        DISTANCES.put(5000, "5 km");
        DISTANCES.put(10000, "10 km");
        DISTANCES.put(21097, "Semi-marathon");
        DISTANCES.put(42195, "Marathon");
    }

    public record Result(Long id, LocalDate date, String name, Integer distanceM, Integer timeSec, Long raceId) {
        static Result of(Performance p) { return new Result(p.id, p.date, p.name, p.distanceM, p.timeSec, p.raceId); }
    }

    /** {@code kind} : TIME en secondes, DISTANCE en mètres, POWER en watts. {@code source} : RESULT (course) ou WATCH. */
    public record Record(String label, String kind, int value, LocalDate date, String source) {}

    public record Trophy(String id, String title, String description, boolean earned, LocalDate date, Integer progress, Integer goal) {}

    public record Level(double vdot, int distanceM, int timeSec, LocalDate date, String source, Map<Integer, Integer> predictions) {}

    public record Totals(int doneWorkouts, int doneMinutes, int feedbacks, int results) {}

    public record Progress(List<Result> results, List<Record> records, List<Trophy> trophies, Level level, Totals totals) {}

    private final PerformanceRepository performances;
    private final WorkoutRepository workouts;
    private final ActivityRepository activities;
    private final Clock clock;

    ProgressService(PerformanceRepository performances, WorkoutRepository workouts, ActivityRepository activities, Clock clock) {
        this.performances = performances;
        this.workouts = workouts;
        this.activities = activities;
        this.clock = clock;
    }

    Result add(long userId, Result in) {
        LocalDate today = LocalDate.now(clock);
        if (in.date() == null || in.date().isAfter(today) || in.date().isBefore(today.minusYears(30))) throw ApiException.invalid("Choisis une date passée.");
        if (in.name() == null || in.name().isBlank() || in.name().length() > 100) throw ApiException.invalid("Donne un nom à la course (100 caractères maximum).");
        if (in.distanceM() == null || in.distanceM() < 1000 || in.distanceM() > 250_000) throw ApiException.invalid("Indique une distance entre 1 et 250 km.");
        if (in.timeSec() == null) throw ApiException.invalid("Indique ton temps.");
        double speed = (double) in.distanceM() / in.timeSec(); // m/s
        if (in.timeSec() <= 0 || speed < 1 || speed > 6.8) throw ApiException.invalid("Ce temps semble faux pour cette distance. Vérifie-le.");
        if (in.raceId() != null && workouts.findByUserIdOrderByDateAscIdAsc(userId).stream()
                .noneMatch(w -> w.type == WorkoutType.RACE && in.raceId().equals(w.raceId))) {
            throw ApiException.notFound("Cette course n'existe plus. Recharge la page.");
        }
        if (performances.findByUserIdOrderByDateDesc(userId).stream().anyMatch(p -> p.date.equals(in.date()) && p.distanceM == in.distanceM())) {
            throw new ApiException(HttpStatus.CONFLICT, "Tu as déjà un résultat sur cette distance ce jour-là.");
        }
        if (performances.findByUserIdOrderByDateDesc(userId).size() >= 500) throw ApiException.invalid("Tu as atteint la limite de 500 résultats.");
        Performance p = new Performance();
        p.userId = userId;
        p.date = in.date();
        p.name = in.name().trim();
        p.distanceM = in.distanceM();
        p.timeSec = in.timeSec();
        p.raceId = in.raceId();
        return Result.of(performances.save(p));
    }

    void delete(long userId, long id) {
        performances.delete(performances.findByIdAndUserId(id, userId).orElseThrow(() -> ApiException.notFound("Ce résultat n'existe plus.")));
    }

    @Transactional(readOnly = true)
    public List<Result> results(long userId) { return performances.findByUserIdOrderByDateDesc(userId).stream().map(Result::of).toList(); }

    @Transactional(readOnly = true)
    public Progress progress(long userId) {
        LocalDate today = LocalDate.now(clock);
        List<Performance> results = performances.findByUserIdOrderByDateDesc(userId);
        List<Workout> done = workouts.findByUserIdOrderByDateAscIdAsc(userId).stream().filter(w -> w.status == Workout.Status.DONE).toList();
        List<Workout> all = workouts.findByUserIdOrderByDateAscIdAsc(userId);
        List<Activity> watch = activities.findByUserIdOrderByStartTimeDesc(userId);
        Totals totals = new Totals(done.size(), done.stream().mapToInt(w -> w.durationMin).sum(),
                (int) done.stream().filter(w -> w.feedbackRpe != null || w.feedbackFeel != null || w.feedbackNote != null).count(), results.size());
        return new Progress(results.stream().map(Result::of).toList(), records(results, watch), trophies(results, done, all, watch, today),
                level(results, watch, today), totals);
    }

    /** Un résultat compte pour une distance de référence s'il en est à 2 % près. */
    static Integer standard(int distanceM) {
        return DISTANCES.keySet().stream().filter(d -> Math.abs(distanceM - d) <= d * .02).findFirst().orElse(null);
    }

    private List<Record> records(List<Performance> results, List<Activity> watch) {
        List<Record> records = new ArrayList<>();
        for (var entry : DISTANCES.entrySet()) {
            int d = entry.getKey();
            Record best = null;
            for (Performance p : results) {
                Integer s = standard(p.distanceM);
                if (s != null && s == d && (best == null || p.timeSec < best.value())) best = new Record(entry.getValue(), "TIME", p.timeSec, p.date, "RESULT");
            }
            for (Activity a : watch) {
                Integer t = d == 5000 ? a.best5kSec : d == 10000 ? a.best10kSec : null;
                if (t != null && (best == null || t < best.value())) best = new Record(entry.getValue(), "TIME", t, day(a), "WATCH");
            }
            if (best != null) records.add(best);
        }
        longest(watch, Sport.RUN, "Plus longue course").ifPresent(records::add);
        longest(watch, Sport.BIKE, "Plus longue sortie vélo").ifPresent(records::add);
        longest(watch, Sport.SWIM, "Plus longue nage").ifPresent(records::add);
        watch.stream().filter(a -> a.best20minW != null && a.best20minW <= 600).max(Comparator.comparingInt(a -> a.best20minW))
                .ifPresent(a -> records.add(new Record("Meilleurs 20 min à vélo", "POWER", a.best20minW, day(a), "WATCH")));
        return records;
    }

    private java.util.Optional<Record> longest(List<Activity> watch, Sport sport, String label) {
        return watch.stream().filter(a -> a.sport == sport && a.distanceM != null).max(Comparator.comparingInt(a -> a.distanceM))
                .map(a -> new Record(label, "DISTANCE", a.distanceM, day(a), "WATCH"));
    }

    /** Le meilleur niveau des 12 derniers mois, d'après les courses et les meilleurs efforts de la montre. */
    private Level level(List<Performance> results, List<Activity> watch, LocalDate today) {
        LocalDate since = today.minusMonths(12);
        Level best = null;
        for (Performance p : results) {
            if (p.date.isBefore(since) || p.distanceM < 1500 || p.distanceM > 50_000) continue;
            best = better(best, p.distanceM, p.timeSec, p.date, "RESULT");
        }
        for (Activity a : watch) {
            if (day(a).isBefore(since)) continue;
            if (a.best5kSec != null) best = better(best, 5000, a.best5kSec, day(a), "WATCH");
            if (a.best10kSec != null) best = better(best, 10000, a.best10kSec, day(a), "WATCH");
        }
        if (best == null) return null;
        Map<Integer, Integer> predictions = new LinkedHashMap<>();
        for (int d : DISTANCES.keySet()) predictions.put(d, Paces.predictSec(best.vdot(), d));
        return new Level(Math.round(best.vdot() * 10) / 10.0, best.distanceM(), best.timeSec(), best.date(), best.source(), predictions);
    }

    private static Level better(Level best, int distance, int seconds, LocalDate date, String source) {
        double vdot = Paces.vdot(distance, seconds);
        if (vdot < 15 || vdot > 90 || best != null && best.vdot() >= vdot) return best;
        return new Level(vdot, distance, seconds, date, source, Map.of());
    }

    private List<Trophy> trophies(List<Performance> results, List<Workout> done, List<Workout> all, List<Activity> watch, LocalDate today) {
        List<Trophy> list = new ArrayList<>();
        LocalDate[] nth = new LocalDate[101];
        for (int i = 0; i < Math.min(done.size(), 100); i++) nth[i + 1] = done.get(i).date;
        count(list, "first", "Premier pas", "Ta première séance validée.", done.size(), 1, nth);
        count(list, "ten", "Lancé", "10 séances validées.", done.size(), 10, nth);
        count(list, "fifty", "Assidu", "50 séances validées.", done.size(), 50, nth);
        count(list, "hundred", "Centurion", "100 séances validées.", done.size(), 100, nth);

        // Semaines passées où tout ce qui était prévu a été fait (au moins 3 séances).
        Map<LocalDate, int[]> weeks = new TreeMap<>();
        LocalDate thisWeek = today.minusDays(today.getDayOfWeek().ordinal());
        for (Workout w : all) {
            LocalDate monday = w.date.minusDays(w.date.getDayOfWeek().ordinal());
            if (!monday.isBefore(thisWeek) || w.type == WorkoutType.RACE) continue;
            int[] c = weeks.computeIfAbsent(monday, k -> new int[2]);
            c[0]++;
            if (w.status == Workout.Status.DONE) c[1]++;
        }
        LocalDate firstPerfect = null, streakDate = null;
        int streak = 0, bestStreak = 0;
        LocalDate previous = null;
        for (var e : weeks.entrySet()) {
            boolean perfect = e.getValue()[0] >= 3 && e.getValue()[0] == e.getValue()[1];
            if (perfect && firstPerfect == null) firstPerfect = e.getKey().plusDays(6);
            streak = perfect ? (previous != null && previous.plusWeeks(1).equals(e.getKey()) ? streak + 1 : 1) : 0;
            previous = perfect ? e.getKey() : null;
            if (streak > bestStreak) bestStreak = streak;
            if (streak == 4 && streakDate == null) streakDate = e.getKey().plusDays(6);
        }
        list.add(new Trophy("perfect-week", "Semaine parfaite", "Toutes les séances d'une semaine faites.", firstPerfect != null, firstPerfect, null, null));
        list.add(new Trophy("perfect-month", "Mois de fer", "4 semaines parfaites d'affilée.", streakDate != null, streakDate, Math.min(bestStreak, 4), 4));

        // Courses terminées : résultats saisis, ou séances « course » validées.
        Map<String, LocalDate> finished = new HashMap<>();
        for (Performance p : results) {
            Integer s = standard(p.distanceM);
            if (s != null) finished.merge(String.valueOf(s), p.date, (a, b) -> a.isBefore(b) ? a : b);
        }
        for (Workout w : done) {
            if (w.type != WorkoutType.RACE) continue;
            String key = w.sport == Sport.TRIATHLON ? "tri" : w.distanceM == null ? null : String.valueOf(standard(w.distanceM));
            if (key != null && !"null".equals(key)) finished.merge(key, w.date, (a, b) -> a.isBefore(b) ? a : b);
        }
        finish(list, finished, "10000", "Finisher 10 km", "Un 10 km terminé.");
        finish(list, finished, "21097", "Finisher semi", "Un semi-marathon terminé.");
        finish(list, finished, "42195", "Marathonien", "Un marathon terminé.");
        finish(list, finished, "tri", "Triathlète", "Un triathlon terminé.");

        LocalDate improved = null;
        Map<Integer, Integer> bestSoFar = new HashMap<>();
        for (Performance p : results.reversed()) { // du plus ancien au plus récent
            Integer s = standard(p.distanceM);
            if (s == null) continue;
            Integer before = bestSoFar.get(s);
            if (before != null && p.timeSec < before && improved == null) improved = p.date;
            if (before == null || p.timeSec < before) bestSoFar.put(s, p.timeSec);
        }
        list.add(new Trophy("pb", "Record battu", "Un record personnel amélioré sur 5 km, 10 km, semi ou marathon.", improved != null, improved, null, null));

        LocalDate tenFeedback = done.stream().filter(w -> w.feedbackRpe != null || w.feedbackFeel != null || w.feedbackNote != null)
                .skip(9).findFirst().map(w -> w.date).orElse(null);
        int feedbacks = (int) done.stream().filter(w -> w.feedbackRpe != null || w.feedbackFeel != null || w.feedbackNote != null).count();
        list.add(new Trophy("feedback", "À l'écoute", "10 retours donnés sur tes séances.", feedbacks >= 10, tenFeedback, Math.min(feedbacks, 10), 10));

        LocalDate firstImport = watch.isEmpty() ? null : day(watch.getLast());
        list.add(new Trophy("watch", "Connecté", "Des activités importées depuis ta montre.", !watch.isEmpty(), firstImport, null, null));

        Map<YearMonth, Integer> runMeters = new TreeMap<>();
        for (Activity a : watch) if (a.sport == Sport.RUN && a.distanceM != null) runMeters.merge(YearMonth.from(day(a)), a.distanceM, Integer::sum);
        YearMonth hundred = runMeters.entrySet().stream().filter(e -> e.getValue() >= 100_000).map(Map.Entry::getKey).findFirst().orElse(null);
        int bestMonthKm = runMeters.values().stream().mapToInt(Integer::intValue).max().orElse(0) / 1000;
        list.add(new Trophy("hundred-km", "100 km en un mois", "100 km de course à pied dans le même mois.", hundred != null,
                hundred == null ? null : hundred.atEndOfMonth(), Math.min(bestMonthKm, 100), 100));
        return list;
    }

    private static void count(List<Trophy> list, String id, String title, String description, int value, int goal, LocalDate[] nth) {
        list.add(new Trophy(id, title, description, value >= goal, value >= goal ? nth[goal] : null, Math.min(value, goal), goal));
    }

    private static void finish(List<Trophy> list, Map<String, LocalDate> finished, String key, String title, String description) {
        LocalDate date = finished.get(key);
        list.add(new Trophy("finish-" + key, title, description, date != null, date, null, null));
    }

    private LocalDate day(Activity a) { return LocalDate.ofInstant(a.startTime, clock.getZone()); }
}
