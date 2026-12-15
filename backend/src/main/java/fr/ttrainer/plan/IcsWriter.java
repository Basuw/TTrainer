package fr.ttrainer.plan;

import fr.ttrainer.engine.Block;
import fr.ttrainer.engine.Metric;
import fr.ttrainer.engine.Step;
import fr.ttrainer.engine.Zone;
import fr.ttrainer.plan.Dto.WorkoutDto;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Écrit les séances au format iCalendar (RFC 5545), en événements sur la journée. */
final class IcsWriter {
    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

    private IcsWriter() {}

    static String write(long userId, List<WorkoutDto> workouts, Instant now) {
        StringBuilder out = new StringBuilder();
        for (String l : List.of("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//TTrainer//Plan//FR", "CALSCALE:GREGORIAN", "METHOD:PUBLISH",
                "X-WR-CALNAME:TTrainer", "REFRESH-INTERVAL;VALUE=DURATION:PT6H", "X-PUBLISHED-TTL:PT6H")) line(out, l);
        for (WorkoutDto w : workouts) {
            if (w.status() == Workout.Status.SKIPPED) continue;
            LocalDate date = w.date();
            line(out, "BEGIN:VEVENT");
            line(out, "UID:" + w.slot() + "-" + userId + "@ttrainer");
            line(out, "DTSTAMP:" + STAMP.format(now));
            line(out, "DTSTART;VALUE=DATE:" + DATE.format(date));
            line(out, "DTEND;VALUE=DATE:" + DATE.format(date.plusDays(1)));
            line(out, "SUMMARY:" + escape(summary(w)));
            line(out, "DESCRIPTION:" + escape(describe(w)));
            line(out, "TRANSP:TRANSPARENT");
            line(out, "END:VEVENT");
        }
        line(out, "END:VCALENDAR");
        return out.toString();
    }

    private static String summary(WorkoutDto w) {
        if (w.raceId() != null) return "Jour de course : " + w.title();
        String sport = switch (w.sport()) { case RUN -> "Course à pied"; case BIKE -> "Vélo"; case SWIM -> "Natation"; case TRIATHLON -> "Triathlon";
            case STRENGTH -> "Renforcement"; case OTHER -> "Autre sport"; };
        return sport + " : " + w.title() + " (" + duration(w.durationMin() * 60) + ")";
    }

    static String describe(WorkoutDto w) {
        StringBuilder s = new StringBuilder(w.purpose()).append("\n");
        for (Block b : w.blocks()) {
            s.append("\n");
            if (b.repeat() > 1) s.append(b.repeat()).append(" × ");
            s.append(String.join(" + ", b.steps().stream().map(IcsWriter::step).toList()));
        }
        return s.toString().trim();
    }

    private static String step(Step s) {
        String text = (s.byDistance() ? s.distanceM() + " m" : duration(s.durationSec())) + " " + s.label().toLowerCase();
        if (s.metric() == null) return text + (s.zone() == Zone.RACE || !s.byDistance() && s.label().startsWith("Repos") ? "" : " (effort " + s.rpe() + ")");
        if (s.metric() == Metric.WATTS) return text + " (" + s.low() + "-" + s.high() + " W)";
        return text + " (" + clock(s.low()) + "-" + clock(s.high()) + (s.metric() == Metric.SEC_PER_KM ? " /km)" : " /100 m)");
    }

    private static String clock(int sec) { return "%d:%02d".formatted(sec / 60, sec % 60); }

    private static String duration(int sec) {
        if (sec >= 3600) return sec / 3600 + " h" + (sec % 3600 >= 60 ? " %02d".formatted(sec % 3600 / 60) : "");
        if (sec < 60) return sec + " s";
        return sec / 60 + " min" + (sec % 60 > 0 ? " " + sec % 60 + " s" : "");
    }

    static String escape(String text) {
        return text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r", "").replace("\n", "\\n");
    }

    /** Une ligne fait au plus 75 octets ; la suite commence par une espace. */
    static void line(StringBuilder out, String text) {
        int size = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            String c = Character.toString(cp);
            int bytes = c.getBytes(StandardCharsets.UTF_8).length;
            if (size + bytes > 75) {
                out.append("\r\n ");
                size = 1;
            }
            out.append(c);
            size += bytes;
            i += c.length();
        }
        out.append("\r\n");
    }
}
