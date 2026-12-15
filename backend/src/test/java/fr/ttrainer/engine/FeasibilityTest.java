package fr.ttrainer.engine;

import fr.ttrainer.engine.Feasibility.Verdict;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FeasibilityTest {
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 4);

    private static Athlete runner(int weekly, int max) {
        return new Athlete(Level.ADVANCED, weekly, max, EnumSet.allOf(DayOfWeek.class), DayOfWeek.SUNDAY, 10000, 2280, null, null, 190,
                Map.of(Sport.RUN, 4), List.of());
    }

    private static Verdict marathon(Athlete a, int targetSec, int weeks) {
        double vdot = Paces.vdot(10000, 2280); // 38 min au 10 km : environ 2 h 58 au marathon
        return Feasibility.of(a, vdot, new Goal(1, "M", TODAY.plusWeeks(weeks), RaceFormat.MARATHON, null, Priority.A, targetSec), TODAY).verdict();
    }

    @Test
    void leTempsViseEstComparéAuNiveauActuel() {
        Athlete a = runner(420, 600);
        assertEquals(Verdict.EASY, marathon(a, 3 * 3600 + 20 * 60, 16));
        assertEquals(Verdict.REALISTIC, marathon(a, 2 * 3600 + 57 * 60, 16));
        assertEquals(Verdict.IMPOSSIBLE, marathon(a, 2 * 3600 + 30 * 60, 16));
        // Le même chrono devient hors de portée avec peu de semaines.
        assertNotEquals(Verdict.IMPOSSIBLE, marathon(a, 2 * 3600 + 50 * 60, 20));
        assertEquals(Verdict.IMPOSSIBLE, marathon(a, 2 * 3600 + 50 * 60, 2));
    }

    @Test
    void peuDeTempsDEntrainementRendLObjectifPlusDur() {
        // 2 h 55 au marathon avec 5 h par semaine : plus difficile qu'avec 10 h.
        Verdict rich = marathon(runner(420, 600), 2 * 3600 + 55 * 60, 16);
        Verdict poor = marathon(runner(180, 300), 2 * 3600 + 55 * 60, 16);
        assertTrue(poor.ordinal() > rich.ordinal(), rich + " / " + poor);
        // Trop peu de temps pour même finir.
        assertEquals(Verdict.IMPOSSIBLE, marathon(runner(60, 120), 4 * 3600, 16));
    }

    @Test
    void triathlonPreditNatationVeloEtCourse() {
        Athlete a = new Athlete(Level.ADVANCED, 360, 720, EnumSet.allOf(DayOfWeek.class), DayOfWeek.SUNDAY, 10000, 2280, null, null, 190,
                Map.of(Sport.SWIM, 2, Sport.BIKE, 2, Sport.RUN, 3), List.of(),
                Map.of(Sport.SWIM, Level.BEGINNER, Sport.BIKE, Level.INTERMEDIATE, Sport.RUN, Level.ADVANCED));
        int sec = Feasibility.predictSec(a, Paces.vdot(10000, 2280), new Goal(1, "70.3", TODAY.plusWeeks(30), RaceFormat.TRI_L, null, Priority.A, null));
        assertTrue(sec > 5 * 3600 && sec < 6 * 3600, "70.3 prédit : " + sec);
        // Avec une FTP de 250 W, environ 32 km/h sur le vélo.
        double kmh = Feasibility.bikeSpeed(new Athlete(Level.ADVANCED, 360, 720, EnumSet.allOf(DayOfWeek.class), DayOfWeek.SUNDAY,
                null, null, 250, null, null, Map.of(), List.of()), RaceFormat.TRI_L) * 3.6;
        assertEquals(32, kmh, 2);
    }

    @Test
    void sansReferencePasDeVerdictSurLeTemps() {
        Athlete a = new Athlete(Level.BEGINNER, 180, 300, EnumSet.allOf(DayOfWeek.class), DayOfWeek.SUNDAY, null, null, null, null, null, Map.of(), List.of());
        Feasibility.Check check = Feasibility.of(a, null, new Goal(1, "10", TODAY.plusWeeks(10), RaceFormat.RUN_10K, null, Priority.A, 3000), TODAY);
        assertNull(check.verdict());
        assertTrue(check.message().contains("référence"));
    }
}
