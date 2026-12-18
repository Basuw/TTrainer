package fr.ttrainer.engine;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FormTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2027, 3, 10, 8, 0);

    /** Une séance par jour pendant {@code days} jours, en finissant {@code restDays} jours avant aujourd'hui. */
    private static List<Form.Session> daily(int days, int restDays, int minutes, int rpe) {
        List<Form.Session> list = new ArrayList<>();
        for (int i = restDays + days; i > restDays; i--) list.add(new Form.Session(NOW.minusDays(i).withHour(19), minutes, rpe));
        return list;
    }

    @Test
    void sansSeancesOnNeJugePas() {
        Form f = Form.of(List.of(), NOW, null);
        assertEquals(Form.State.NEW, f.state());
        assertNull(f.score());
        assertEquals(0, f.recoveryHours());
    }

    @Test
    void chargeStableEquilibree() {
        Form f = Form.of(daily(80, 0, 50, 4), NOW, null);
        assertEquals(Form.State.BALANCED, f.state(), f.toString());
        assertEquals(1, f.ratio(), .1);
    }

    @Test
    void semaineQuiDoubleFatigueEtReposRendFrais() {
        List<Form.Session> overload = new ArrayList<>(daily(70, 7, 45, 4));
        overload.addAll(daily(7, 0, 100, 6));
        Form tired = Form.of(overload, NOW, null);
        assertTrue(tired.state() == Form.State.OVERREACHED || tired.state() == Form.State.TIRED, tired.toString());
        assertTrue(tired.ratio() > 1.3);
        assertTrue(tired.advice(WorkoutType.QUALITY).contains("zone"), "propose une autre zone");

        Form fresh = Form.of(daily(70, 8, 60, 5), NOW, null);
        assertEquals(Form.State.FRESH, fresh.state(), fresh.toString());
        assertNotNull(fresh.advice(WorkoutType.EASY));
        assertNull(fresh.advice(WorkoutType.RACE));
    }

    @Test
    void recuperationEtRessentiMauvais() {
        List<Form.Session> list = new ArrayList<>(daily(60, 1, 40, 4));
        list.add(new Form.Session(NOW.minusHours(2), 60, 7)); // fractionné fini il y a 2 h : 42 h conseillées
        Form f = Form.of(list, NOW, null);
        assertTrue(f.recoveryHours() >= 40 && f.recoveryHours() <= 51, "42 h, +25 % si la fatigue grimpe : " + f.recoveryHours());
        assertTrue(f.advice(WorkoutType.QUALITY).startsWith("Ta récupération n'est pas finie"));
        assertTrue(Form.of(list, NOW, 1).score() < f.score(), "forme notée « très mal » : score plus bas");
        assertEquals(3, Form.rpeFromHeartRate(120, 190));
        assertEquals(8, Form.rpeFromHeartRate(180, 190));
        assertEquals(7, Form.defaultRpe(WorkoutType.QUALITY));
    }

    @Test
    void laDouleurPasseAvantTout() {
        Form f = Form.of(daily(70, 8, 60, 5), NOW, null); // frais
        assertTrue(f.advice(WorkoutType.QUALITY, 8, "knee").startsWith("Douleur forte (genou, 8/10) : pas de séance"));
        assertTrue(f.advice(WorkoutType.QUALITY, 5, "calf").contains("zone 1 à 2"));
        assertTrue(f.advice(WorkoutType.EASY, 2, "ankle").startsWith("Petite gêne (cheville, 2/10)"));
        assertEquals(f.advice(WorkoutType.EASY), f.advice(WorkoutType.EASY, 0, null));
    }
}
