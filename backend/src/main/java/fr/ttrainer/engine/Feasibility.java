package fr.ttrainer.engine;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Un objectif est-il à ta portée ? On compare le temps visé au temps prédit par ton niveau actuel, en tenant compte
 * des semaines de préparation et du temps d'entraînement que tu peux y mettre. Méthode : docs/methode-entrainement.md, 1.9.
 */
public final class Feasibility {
    private Feasibility() {}

    public enum Verdict { EASY, REALISTIC, AMBITIOUS, IMPOSSIBLE }

    /**
     * @param verdict      null quand on ne peut pas juger (pas de performance de référence)
     * @param predictedSec temps prédit aujourd'hui, null sans repère
     */
    public record Check(Verdict verdict, Integer predictedSec, int minimumWeekMinutes, String message) {}

    /** @param vdot meilleur niveau connu en course à pied (profil ou résultats récents), null sinon */
    public static Check of(Athlete athlete, Double vdot, Goal goal, LocalDate today) {
        RaceFormat format = goal.method();
        int minimum = PlanEngine.minimumWeek(athlete, format);
        int max = athlete.maxWeeklyMinutes();
        if (minimum > max) {
            return new Check(Verdict.IMPOSSIBLE, null, minimum, "Pour ce format, tes séances demandent au moins " + hours(minimum)
                    + " par semaine, plus que ton maximum de " + hours(max) + ". Augmente ton temps maximum ou demande moins de séances.");
        }
        Level level = format.triathlon() ? athlete.triathlonLevel() : athlete.level(Sport.RUN);
        int toFinish = format.peakMinutes(Level.BEGINNER);
        if (max < toFinish * .6) {
            return new Check(Verdict.IMPOSSIBLE, null, minimum, "Pour finir un " + label(goal) + ", il faut pouvoir monter vers "
                    + hours(toFinish) + " par semaine. Ton maximum de " + hours(max) + " ne suffit pas.");
        }
        long weeks = Math.max(0, ChronoUnit.WEEKS.between(today, goal.date()));
        Integer predicted = predictSec(athlete, vdot, goal);
        String now = predicted == null ? "" : " Ton niveau actuel donne environ " + clock(predicted) + ".";
        double volume = Math.clamp((double) max / format.peakMinutes(level), .3, 1);
        boolean shortVolume = max < format.peakMinutes(level) * .6;

        if (goal.targetSec() == null) {
            if (weeks < format.recommendedWeeks / 2) {
                return new Check(Verdict.AMBITIOUS, predicted, minimum, "Préparation courte : " + weeks + " semaines pour " + format.recommendedWeeks
                        + " conseillées. Vise surtout à finir en forme." + now);
            }
            return new Check(shortVolume ? Verdict.AMBITIOUS : Verdict.REALISTIC, predicted, minimum,
                    (shortVolume ? "Finir est à ta portée, mais avec peu de temps d'entraînement : pars prudemment." : "Objectif à ta portée.") + now);
        }
        if (predicted == null) {
            return new Check(null, null, minimum, "Ajoute une course de référence dans ton profil (par exemple ton dernier 10 km) pour savoir si ce temps est réaliste.");
        }
        // Progrès possible pendant la préparation : jusqu'à 10 %, moins avec peu de semaines ou peu de temps d'entraînement.
        double gain = Math.min(.10, weeks * .004) * volume;
        double ratio = (double) predicted / goal.targetSec();
        Verdict verdict = ratio <= .97 ? Verdict.EASY : ratio <= 1 + gain * .5 ? Verdict.REALISTIC : ratio <= 1 + gain ? Verdict.AMBITIOUS : Verdict.IMPOSSIBLE;
        if (shortVolume && (verdict == Verdict.REALISTIC || verdict == Verdict.AMBITIOUS)) verdict = Verdict.values()[verdict.ordinal() + 1];
        int reachable = (int) Math.round(predicted / (1 + gain * .5));
        String message = switch (verdict) {
            case EASY -> "Plus lent que ton niveau actuel : objectif facile, tu peux viser plus vite.";
            case REALISTIC -> "Réalisable avec une préparation sérieuse.";
            case AMBITIOUS -> "Ambitieux : il faudra progresser pendant la préparation et que tout se passe bien.";
            case IMPOSSIBLE -> "Hors de portée en " + weeks + " semaines" + (shortVolume ? " et avec " + hours(max) + " par semaine au plus" : "")
                    + ". Un temps réaliste serait autour de " + clock(reachable) + ".";
        };
        return new Check(verdict, predicted, minimum, message + now);
    }

    /** Temps prédit aujourd'hui. Triathlon : natation, vélo et course enchaînés, transitions comprises. */
    static Integer predictSec(Athlete athlete, Double vdot, Goal goal) {
        RaceFormat f = goal.method();
        if (!f.triathlon()) return vdot == null ? null : (Integer) Paces.predictSec(vdot, goal.distanceM());
        int[] legs = switch (f) { // natation, vélo, course (m), transitions (s)
            case TRI_S -> new int[]{750, 20000, 5000, 180};
            case TRI_M -> new int[]{1500, 40000, 10000, 240};
            case TRI_L -> new int[]{1900, 90000, 21097, 360};
            default -> new int[]{3800, 180000, 42195, 600};
        };
        int css = athlete.cssSec() != null ? athlete.cssSec() : new int[]{150, 120, 100}[athlete.level(Sport.SWIM).ordinal()];
        double swim = legs[0] / 100.0 * (css + 8);
        double bike = legs[1] / bikeSpeed(athlete, f);
        double runVdot = vdot != null ? vdot : new double[]{33, 42, 52}[athlete.level(Sport.RUN).ordinal()];
        // La course d'un triathlon se court moins vite qu'une course à pied seule.
        double fade = switch (f) { case TRI_S -> 1.05; case TRI_M -> 1.06; case TRI_L -> 1.09; default -> 1.13; };
        double run = Paces.predictSec(runVdot, legs[2]) * fade;
        return (int) Math.round(swim + bike + run + legs[3]);
    }

    /**
     * Vitesse à vélo en m/s. Avec la FTP : puissance tenue sur la distance, sur le plat, sans vent.
     * shortcut: 80 kg vélo compris, CdA 0,30, Crr 0,005 et 7 % de perte pour le relief ; à affiner avec poids et profil du parcours.
     */
    static double bikeSpeed(Athlete athlete, RaceFormat f) {
        if (athlete.ftp() == null) {
            double kmh = new double[]{26, 30, 34}[athlete.level(Sport.BIKE).ordinal()]
                    * switch (f) { case TRI_S -> 1.06; case TRI_M -> 1.03; case TRI_L -> 1; default -> .95; };
            return kmh / 3.6;
        }
        double power = athlete.ftp() * switch (f) { case TRI_S -> .90; case TRI_M -> .85; case TRI_L -> .78; default -> .70; };
        double lo = 1, hi = 25;
        for (int i = 0; i < 50; i++) {
            double v = (lo + hi) / 2;
            if (v * (.005 * 80 * 9.81 + .5 * 1.2 * .30 * v * v) > power) hi = v;
            else lo = v;
        }
        return lo * .93;
    }

    private static String label(Goal goal) {
        return switch (goal.method()) {
            case RUN_5K -> "5 km";
            case RUN_10K -> "10 km";
            case HALF_MARATHON -> "semi-marathon";
            case MARATHON -> "marathon";
            case TRI_S -> "triathlon S";
            case TRI_M -> "triathlon M";
            case TRI_L -> "triathlon L";
            case TRI_XL -> "triathlon XL";
            case RUN_OTHER -> "course de " + goal.distanceM() / 1000 + " km";
        };
    }

    static String hours(int minutes) { return minutes / 60 + " h" + (minutes % 60 == 0 ? "" : String.format(" %02d", minutes % 60)); }

    static String clock(int seconds) {
        int h = seconds / 3600, m = seconds % 3600 / 60, s = seconds % 60;
        return h > 0 ? String.format("%d h %02d", h, m) : String.format("%d min %02d s", m, s);
    }
}
