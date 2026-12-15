package fr.ttrainer.activity;

import fr.ttrainer.account.RateLimiter;
import fr.ttrainer.common.ApiException;
import fr.ttrainer.engine.Paces;
import fr.ttrainer.engine.PlanEngine;
import fr.ttrainer.engine.Sport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@Transactional
public class ActivityService {
    private static final int ANALYSIS_DAYS = 90;
    private static final int WEEKS = 12;

    public record ImportResult(int imported, int duplicates, int unreadable) {}

    public record WeekVolume(LocalDate start, Map<Sport, Integer> minutes) {}

    public record Best(int value, LocalDate date) {}

    /** Niveau en course à pied tiré du meilleur effort récent, avec les temps qu'il prédit. */
    public record RunLevel(double vdot, int distanceM, int timeSec, LocalDate date, Map<Integer, Integer> predictions) {}

    public record Analysis(int activityCount, int analysedDays, int averageWeeklyMinutes, List<WeekVolume> weeks,
                           RunLevel run, Best ftp, Best maxHr) {}

    public record Summary(long id, Instant startTime, Sport sport, int durationSec, Integer distanceM, Integer avgHr, Integer avgPower) {}

    private final ActivityRepository activities;
    private final RateLimiter limiter;
    private final Clock clock;

    ActivityService(ActivityRepository activities, RateLimiter limiter, Clock clock) {
        this.activities = activities;
        this.limiter = limiter;
        this.clock = clock;
    }

    ImportResult importFiles(long userId, List<MultipartFile> files) {
        limiter.hit("import:" + userId, 30);
        if (files == null || files.isEmpty()) throw ApiException.invalid("Choisis au moins un fichier .fit ou .zip.");
        List<FitReader.Parsed> parsed = new ArrayList<>();
        int unreadable = 0;
        for (MultipartFile file : files) {
            try (InputStream in = file.getInputStream()) {
                FitReader.Result result = FitReader.read(file.getOriginalFilename(), in);
                parsed.addAll(result.activities());
                unreadable += result.unreadable();
            } catch (IOException e) {
                unreadable++;
            }
        }
        Set<Instant> known = new HashSet<>(activities.findByUserIdOrderByStartTimeDesc(userId).stream().map(a -> a.startTime).toList());
        int imported = 0, duplicates = 0;
        for (FitReader.Parsed p : parsed) {
            if (!known.add(p.start())) {
                duplicates++;
                continue;
            }
            Activity a = new Activity();
            a.userId = userId;
            a.startTime = p.start();
            a.sport = p.sport();
            a.durationSec = p.durationSec();
            a.distanceM = p.distanceM();
            a.ascentM = p.ascentM();
            a.avgHr = p.avgHr();
            a.maxHr = p.maxHr();
            a.avgPower = p.avgPower();
            a.best5kSec = p.best5kSec();
            a.best10kSec = p.best10kSec();
            a.best20minW = p.best20minW();
            activities.save(a);
            imported++;
        }
        return new ImportResult(imported, duplicates, unreadable);
    }

    @Transactional(readOnly = true)
    public List<Summary> list(long userId) {
        return activities.findByUserIdOrderByStartTimeDesc(userId).stream()
                .map(a -> new Summary(a.id, a.startTime, a.sport, a.durationSec, a.distanceM, a.avgHr, a.avgPower)).toList();
    }

    void deleteAll(long userId) { activities.deleteAllOf(userId); }

    @Transactional(readOnly = true)
    Analysis analysis(long userId) {
        LocalDate today = LocalDate.now(clock);
        LocalDate firstWeek = PlanEngine.monday(today).minusWeeks(WEEKS - 1);
        LocalDate since = firstWeek.isBefore(today.minusDays(ANALYSIS_DAYS)) ? firstWeek : today.minusDays(ANALYSIS_DAYS);
        List<Activity> recent = activities.findByUserIdAndStartTimeAfterOrderByStartTime(userId, since.atStartOfDay(clock.getZone()).toInstant());

        Map<LocalDate, Map<Sport, Integer>> volumes = new LinkedHashMap<>();
        for (int i = 0; i < WEEKS; i++) volumes.put(firstWeek.plusWeeks(i), new EnumMap<>(Sport.class));
        RunLevel run = null;
        Best ftp = null, maxHr = null;
        LocalDate bestsFrom = today.minusDays(ANALYSIS_DAYS);
        for (Activity a : recent) {
            LocalDate day = LocalDate.ofInstant(a.startTime, clock.getZone());
            Map<Sport, Integer> week = volumes.get(PlanEngine.monday(day));
            if (week != null) week.merge(a.sport, Math.round(a.durationSec / 60f), Integer::sum);
            if (day.isBefore(bestsFrom)) continue;
            for (int[] effort : new int[][]{{5000, a.best5kSec == null ? 0 : a.best5kSec}, {10000, a.best10kSec == null ? 0 : a.best10kSec}}) {
                if (effort[1] == 0) continue;
                double vdot = Paces.vdot(effort[0], effort[1]);
                if (vdot >= 15 && vdot <= 90 && (run == null || vdot > run.vdot())) run = new RunLevel(vdot, effort[0], effort[1], day, Map.of());
            }
            // Un capteur peut renvoyer des valeurs aberrantes : on garde ce qu'un humain peut produire.
            if (a.best20minW != null && a.best20minW <= 600 && (ftp == null || a.best20minW * 95 / 100 > ftp.value())) {
                ftp = new Best(a.best20minW * 95 / 100, day);
            }
            if (a.maxHr != null && a.maxHr >= 120 && a.maxHr <= 230 && (maxHr == null || a.maxHr > maxHr.value())) maxHr = new Best(a.maxHr, day);
        }
        if (run != null) {
            Map<Integer, Integer> predictions = new LinkedHashMap<>();
            for (int d : new int[]{5000, 10000, 21097, 42195}) predictions.put(d, Paces.predictSec(run.vdot(), d));
            run = new RunLevel(Math.round(run.vdot() * 10) / 10.0, run.distanceM(), run.timeSec(), run.date(), predictions);
        }
        // Moyenne des 4 dernières semaines complètes, toutes disciplines.
        List<Map<Sport, Integer>> all = new ArrayList<>(volumes.values());
        int average = (int) Math.round(all.subList(WEEKS - 5, WEEKS - 1).stream()
                .mapToInt(m -> m.values().stream().mapToInt(Integer::intValue).sum()).average().orElse(0));
        List<WeekVolume> weeks = volumes.entrySet().stream().map(e -> new WeekVolume(e.getKey(), e.getValue())).toList();
        int count = (int) recent.stream().filter(a -> !LocalDate.ofInstant(a.startTime, clock.getZone()).isBefore(bestsFrom)).count();
        return new Analysis(count, ANALYSIS_DAYS, average, weeks, run, ftp, maxHr);
    }
}
