package fr.ttrainer.activity;

import com.garmin.fit.Decode;
import com.garmin.fit.MesgBroadcaster;
import com.garmin.fit.RecordMesgListener;
import com.garmin.fit.SessionMesg;
import com.garmin.fit.SessionMesgListener;
import fr.ttrainer.engine.Sport;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipInputStream;

/** Lit les fichiers .FIT de toutes les marques de montres, seuls ou rangés dans des archives ZIP (exports COROS et Garmin). */
final class FitReader {
    private static final long MAX_UNZIPPED = 4L << 30; // 4 Go décompressés : protège contre les archives piégées
    private static final int MAX_FIT = 50 << 20;
    private static final int MAX_ENTRIES = 20_000;

    record Parsed(Instant start, Sport sport, int durationSec, Integer distanceM, Integer ascentM, Integer avgHr, Integer maxHr,
                  Integer avgPower, Integer best5kSec, Integer best10kSec, Integer best20minW) {}

    /** Ce qu'un envoi a donné : les activités lues et le nombre de fichiers illisibles. */
    record Result(List<Parsed> activities, int unreadable) {}

    private record Point(long t, Float distance, Integer power) {}

    private FitReader() {}

    static Result read(String filename, InputStream in) throws IOException {
        List<Parsed> out = new ArrayList<>();
        int[] unreadable = {0};
        String name = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
        if (name.endsWith(".zip")) unzip(in, new long[1], 0, out, unreadable);
        else if (name.endsWith(".fit")) parse(in.readNBytes(MAX_FIT + 1), out, unreadable);
        else unreadable[0]++;
        return new Result(out, unreadable[0]);
    }

    private static void unzip(InputStream in, long[] total, int depth, List<Parsed> out, int[] unreadable) throws IOException {
        ZipInputStream zip = new CountingZip(in, total);
        int entries = 0;
        for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
            if (++entries > MAX_ENTRIES) throw new IOException("Archive trop grande");
            String name = entry.getName().toLowerCase(Locale.ROOT);
            if (entry.isDirectory()) continue;
            if (name.endsWith(".fit")) parse(zip.readNBytes(MAX_FIT + 1), out, unreadable);
            else if (name.endsWith(".zip") && depth < 3) unzip(new KeepOpen(zip), total, depth + 1, out, unreadable);
        }
    }

    private static void parse(byte[] bytes, List<Parsed> out, int[] unreadable) {
        if (bytes.length > MAX_FIT) {
            unreadable[0]++;
            return;
        }
        try {
            out.addAll(parse(new ByteArrayInputStream(bytes)));
        } catch (RuntimeException e) { // fichier abîmé ou d'un autre type : on passe au suivant
            unreadable[0]++;
        }
    }

    static List<Parsed> parse(InputStream in) {
        Decode decode = new Decode();
        MesgBroadcaster broadcaster = new MesgBroadcaster(decode);
        List<SessionMesg> sessions = new ArrayList<>();
        List<Point> points = new ArrayList<>();
        broadcaster.addListener((SessionMesgListener) sessions::add);
        broadcaster.addListener((RecordMesgListener) r -> {
            if (r.getTimestamp() != null) points.add(new Point(r.getTimestamp().getDate().getTime() / 1000, r.getDistance(), r.getPower()));
        });
        decode.read(in, broadcaster, broadcaster);

        List<Parsed> result = new ArrayList<>();
        for (SessionMesg s : sessions) {
            Sport sport = sport(s.getSport());
            if (s.getStartTime() == null || sport == null) continue;
            long start = s.getStartTime().getDate().getTime() / 1000;
            Float elapsed = s.getTotalElapsedTime(), timer = s.getTotalTimerTime();
            int duration = Math.round(timer != null ? timer : elapsed != null ? elapsed : 0);
            if (duration < 60) continue;
            long end = start + Math.round(elapsed != null ? elapsed : duration);
            List<Point> own = points.stream().filter(p -> p.t >= start && p.t <= end).toList();
            boolean run = sport == Sport.RUN;
            result.add(new Parsed(Instant.ofEpochSecond(start), sport, duration, round(s.getTotalDistance()), s.getTotalAscent(),
                    number(s.getAvgHeartRate()), number(s.getMaxHeartRate()), s.getAvgPower(),
                    run ? bestTime(own, 5000) : null, run ? bestTime(own, 10000) : null,
                    sport == Sport.BIKE ? bestPower(own, 1200) : null));
        }
        return result;
    }

    private static Sport sport(com.garmin.fit.Sport sport) {
        if (sport == null || sport == com.garmin.fit.Sport.TRANSITION) return null;
        return switch (sport) {
            case RUNNING -> Sport.RUN;
            case CYCLING, E_BIKING -> Sport.BIKE;
            case SWIMMING -> Sport.SWIM;
            default -> Sport.OTHER;
        };
    }

    /** Meilleur temps pour couvrir une distance d'une traite. */
    static Integer bestTime(List<Point> points, double meters) {
        List<Point> pts = points.stream().filter(p -> p.distance != null).toList();
        Integer best = null;
        int i = 0;
        for (int j = 0; j < pts.size(); j++) {
            while (i + 1 < j && pts.get(j).distance - pts.get(i + 1).distance >= meters) i++;
            if (pts.get(j).distance - pts.get(i).distance < meters) continue;
            int seconds = (int) (pts.get(j).t - pts.get(i).t);
            // Plus vite que 2:30/km, c'est un saut du GPS.
            if (seconds > 0 && meters / seconds <= 6.7 && (best == null || seconds < best)) best = seconds;
        }
        return best;
    }

    /** Meilleure puissance moyenne sur une durée, en ne comptant pas les pauses. */
    static Integer bestPower(List<Point> pts, int windowSec) {
        int n = pts.size();
        if (n < 2) return null;
        double[] energy = new double[n];
        long[] active = new long[n];
        for (int k = 1; k < n; k++) {
            long dt = Math.min(Math.max(0, pts.get(k).t - pts.get(k - 1).t), 5); // un trou de plus de 5 s est une pause
            Integer p = pts.get(k - 1).power;
            energy[k] = energy[k - 1] + (p == null ? 0 : p) * dt;
            active[k] = active[k - 1] + dt;
        }
        Integer best = null;
        int i = 0;
        for (int j = 0; j < n; j++) {
            while (i + 1 < j && active[j] - active[i + 1] >= windowSec) i++;
            if (active[j] - active[i] < windowSec) continue;
            int watts = (int) Math.round((energy[j] - energy[i]) / (active[j] - active[i]));
            if (best == null || watts > best) best = watts;
        }
        return best == null || best == 0 ? null : best;
    }

    private static Integer round(Float value) { return value == null ? null : Math.round(value); }

    private static Integer number(Short value) { return value == null ? null : (int) value; }

    /** Compte les octets décompressés, y compris ceux des fichiers sautés, sur toute l'archive. */
    private static final class CountingZip extends ZipInputStream {
        private final long[] total;

        CountingZip(InputStream in, long[] total) {
            super(in);
            this.total = total;
        }

        @Override
        public int read(byte[] buffer, int off, int len) throws IOException {
            int n = super.read(buffer, off, len);
            if (n > 0 && (total[0] += n) > MAX_UNZIPPED) throw new IOException("Archive trop grande");
            return n;
        }
    }

    /** Une archive dans une archive : on la lit sans fermer celle qui la contient. */
    private static final class KeepOpen extends FilterInputStream {
        KeepOpen(InputStream in) { super(in); }

        @Override
        public void close() {}
    }
}
