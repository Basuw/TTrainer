package fr.ttrainer.activity;

import fr.ttrainer.engine.Sport;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class FitReaderTest {
    private static final long START = 1_800_000_000L; // secondes depuis 1970

    private static byte[] activity(com.garmin.fit.Sport sport, int seconds, java.util.function.IntToDoubleFunction speed,
                                   java.util.function.IntUnaryOperator power) throws Exception {
        return FitFiles.activity(START, sport, seconds, speed, power);
    }

    @Test
    void lesMeilleursEffortsSontRetrouves() throws Exception {
        // 7 km : 1 km facile à 5:00/km, puis 6 km à 4:00/km.
        byte[] run = activity(com.garmin.fit.Sport.RUNNING, 1740, s -> s < 300 ? 1000 / 300.0 : 1000 / 240.0, s -> 0);
        FitReader.Parsed parsed = FitReader.parse(new ByteArrayInputStream(run)).getFirst();
        assertEquals(Sport.RUN, parsed.sport());
        assertEquals(1200, parsed.best5kSec(), 2);
        assertNull(parsed.best10kSec());
        assertEquals(182, parsed.maxHr());
        assertNull(parsed.best20minW());

        // 30 min de vélo : 25 min à 250 W puis 5 min à 100 W.
        byte[] bike = activity(com.garmin.fit.Sport.CYCLING, 1800, s -> 9, s -> s < 1500 ? 250 : 100);
        parsed = FitReader.parse(new ByteArrayInputStream(bike)).getFirst();
        assertEquals(Sport.BIKE, parsed.sport());
        assertEquals(250, parsed.best20minW());
    }

    @Test
    void litLesArchivesImbriqueesEtCompteLesFichiersIllisibles() throws Exception {
        byte[] run = activity(com.garmin.fit.Sport.RUNNING, 600, s -> 3, s -> 0);
        byte[] inner = zip("a/course.FIT", run, "notes.txt", "rien".getBytes());
        byte[] outer = zip("export/part1.zip", inner, "export/abime.fit", "pas un fit".getBytes(), "velo.fit",
                activity(com.garmin.fit.Sport.CYCLING, 900, s -> 8, s -> 200));

        FitReader.Result result = FitReader.read("export.zip", new ByteArrayInputStream(outer));
        assertEquals(List.of(Sport.RUN, Sport.BIKE), result.activities().stream().map(FitReader.Parsed::sport).toList());
        assertEquals(1, result.unreadable());
        assertEquals(1, FitReader.read("x.pdf", new ByteArrayInputStream(new byte[1])).unreadable());
    }

    private static byte[] zip(Object... nameThenBytes) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (int i = 0; i < nameThenBytes.length; i += 2) {
                zip.putNextEntry(new ZipEntry((String) nameThenBytes[i]));
                zip.write((byte[]) nameThenBytes[i + 1]);
            }
        }
        return out.toByteArray();
    }
}
