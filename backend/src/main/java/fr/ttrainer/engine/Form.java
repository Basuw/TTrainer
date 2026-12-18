package fr.ttrainer.engine;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Forme du moment, sans IA. Charge d'une séance = minutes × effort ressenti (sRPE, Foster). Charge habituelle = moyenne
 * glissante sur 42 jours, fatigue = sur 7 jours (modèle de Banister) ; leur rapport dit si la semaine monte trop vite
 * (au-delà de 1,3, le risque de blessure grimpe ; Gabbett 2016). La récupération dépend de la charge des dernières séances.
 *
 * @param score          forme de 0 à 100 ; null tant qu'il n'y a pas assez de séances faites
 * @param habit          charge habituelle par jour (42 jours)
 * @param fatigue        charge récente par jour (7 jours)
 * @param recoveryHours  heures de récupération encore conseillées après les dernières séances
 */
public record Form(State state, Integer score, int habit, int fatigue, double ratio, int recoveryHours) {

    public enum State {
        /** Pas encore assez de séances faites pour juger. */
        NEW,
        /** Fatigue faible : bon moment pour une séance clé. */
        FRESH,
        BALANCED,
        /** Fatigue qui s'accumule : séances faites avec retenue. */
        TIRED,
        /** Charge qui monte trop vite ou forme basse : risque de blessure. */
        OVERREACHED
    }

    /** Une séance faite. {@code end} : sa fin ; {@code rpe} : effort ressenti de 1 à 10. */
    public record Session(LocalDateTime end, int minutes, int rpe) {
        int load() { return minutes * rpe; }
    }

    private static final int DAYS = 90;
    private static final double HABIT_DAYS = 42, FATIGUE_DAYS = 7;

    /** @param lastFeel dernière forme notée après une séance des 3 derniers jours (1 à 5), ou null */
    public static Form of(List<Session> sessions, LocalDateTime now, Integer lastFeel) {
        LocalDate today = now.toLocalDate();
        double habit = 0, fatigue = 0;
        for (LocalDate day = today.minusDays(DAYS); !day.isAfter(today); day = day.plusDays(1)) {
            LocalDate d = day;
            int load = sessions.stream().filter(s -> s.end().toLocalDate().equals(d)).mapToInt(Session::load).sum();
            habit += (load - habit) / HABIT_DAYS;
            fatigue += (load - fatigue) / FATIGUE_DAYS;
        }
        double balance = habit - fatigue;
        int recovery = 0;
        for (Session s : sessions) {
            // Environ 1 h de récupération par 10 points de charge (45 min facile ≈ 13 h, 1 h de fractionné ≈ 42 h), plafonné à 4 jours.
            double needed = Math.min(96, s.load() / 10.0) * (balance < -.2 * Math.max(habit, 1) ? 1.25 : 1);
            long elapsed = Duration.between(s.end(), now).toHours();
            if (elapsed >= 0) recovery = (int) Math.max(recovery, Math.round(needed - elapsed));
        }
        double ratio = habit < 1 ? 0 : fatigue / habit;
        // Moins de 2 semaines d'entraînement régulier (environ 30 min faciles par jour) : la moyenne ne veut encore rien dire.
        if (habit < 40) return new Form(State.NEW, null, (int) Math.round(habit), (int) Math.round(fatigue), Math.round(ratio * 100) / 100.0, recovery);

        int score = (int) Math.round(60 + 60 * balance / Math.max(habit, 100)); // semaine stable : 60 ; fatigue 30 % au-dessus : 42
        if (lastFeel != null && lastFeel <= 2) score -= 15;
        if (recovery > 12) score -= 10;
        score = Math.max(0, Math.min(100, score));
        State state = ratio > 1.5 || score < 30 ? State.OVERREACHED
                : ratio > 1.3 || score < 50 ? State.TIRED
                : score >= 75 ? State.FRESH : State.BALANCED;
        return new Form(state, score, (int) Math.round(habit), (int) Math.round(fatigue), Math.round(ratio * 100) / 100.0, recovery);
    }

    /** Comment faire une séance aujourd'hui sans se blesser, selon la forme. Null sans rien à dire. */
    public String advice(WorkoutType type) { return advice(type, null, null); }

    /**
     * Le conseil, en tenant compte de la dernière douleur notée (3 derniers jours) : forte (7 et plus), pas de séance ;
     * moyenne (4 à 6), séance facile seulement ; légère, la surveiller.
     */
    public String advice(WorkoutType type, Integer pain, String painArea) {
        if (type == WorkoutType.RACE) return null;
        String where = painArea == null ? "" : " (" + PAIN_LABELS.getOrDefault(painArea, painArea) + ", " + pain + "/10)";
        if (pain != null && pain >= 7) {
            return "Douleur forte" + where + " : pas de séance aujourd'hui. Si elle dure plus de 3 jours, consulte un professionnel de santé.";
        }
        if (pain != null && pain >= 4) {
            return "Douleur" + where + " : séance facile seulement, en zone 1 à 2, raccourcie ; arrête-toi si la douleur revient pendant l'effort.";
        }
        String base = advice(type, state, recoveryHours);
        if (pain == null || pain == 0) return base;
        return "Petite gêne" + where + " : surveille-la et arrête si elle augmente." + (base == null ? "" : " " + base);
    }

    public static final java.util.Map<String, String> PAIN_LABELS = java.util.Map.ofEntries(java.util.Map.entry("foot", "pied"),
            java.util.Map.entry("ankle", "cheville"), java.util.Map.entry("achilles", "tendon d'Achille"), java.util.Map.entry("shin", "tibia"),
            java.util.Map.entry("calf", "mollet"), java.util.Map.entry("knee", "genou"), java.util.Map.entry("thigh", "cuisse"),
            java.util.Map.entry("hip", "hanche"), java.util.Map.entry("lower_back", "bas du dos"), java.util.Map.entry("upper_back", "haut du dos"),
            java.util.Map.entry("shoulder", "épaule"), java.util.Map.entry("other", "autre"));

    private static String advice(WorkoutType type, State state, int recoveryHours) {
        Kind kind = switch (type) {
            case QUALITY, BRICK, FIXED -> Kind.HARD;
            case LONG -> Kind.LONG;
            case STRENGTH -> Kind.STRENGTH;
            default -> Kind.EASY;
        };
        String recovery = recoveryHours > 12 && kind != Kind.EASY
                ? "Ta récupération n'est pas finie (encore environ " + recoveryHours + " h). " : "";
        String text = switch (state) {
            case NEW -> switch (kind) {
                case HARD -> "Échauffe-toi 15 minutes en montant doucement, et garde les allures prévues sans les dépasser.";
                case STRENGTH -> "Commence léger pour apprendre le geste : la charge viendra ensuite.";
                default -> null;
            };
            case FRESH -> switch (kind) {
                case HARD -> "Tu es frais : bon jour pour cette séance, tu peux viser le haut des zones prévues.";
                case LONG, EASY -> "Tu es en forme : garde quand même l'allure prévue, la fraîcheur pousse à partir trop vite.";
                case STRENGTH -> "Tu es frais : tu peux charger un peu plus, en gardant un geste propre.";
            };
            case BALANCED -> switch (kind) {
                case HARD -> "Forme correcte : fais la séance comme prévue, après un échauffement complet.";
                case STRENGTH -> "Forme correcte : séance comme prévue, garde 1 à 2 répétitions en réserve.";
                default -> null;
            };
            case TIRED -> switch (kind) {
                case HARD -> "Fatigue présente : échauffe-toi 15 à 20 minutes, vise le bas des zones prévues, et arrête une répétition plus tôt si l'allure ou les watts décrochent.";
                case LONG -> "Fatigue présente : reste en zone 2 tout du long, sans finir vite, et raccourcis si les jambes sont lourdes.";
                case EASY -> "Fatigue présente : vraiment facile, en zone 1 à 2 ; tu dois pouvoir parler.";
                case STRENGTH -> "Fatigue présente : garde 2 à 3 répétitions en réserve, sans charge maximale.";
            };
            case OVERREACHED -> switch (kind) {
                case HARD -> "Fatigue élevée : remplace le travail intense par de l'endurance facile en zone 2, ou décale la séance d'1 à 2 jours.";
                case LONG -> "Fatigue élevée : raccourcis d'un tiers et reste en zone 2.";
                case EASY -> "Fatigue élevée : zone 1 seulement, ou repos si tu as une douleur.";
                case STRENGTH -> "Fatigue élevée : 2 séries au lieu de 3, charges légères, ou repos.";
            };
        };
        return text == null && recovery.isEmpty() ? null : recovery + (text == null ? "Garde une intensité modérée." : text);
    }

    private enum Kind { HARD, LONG, EASY, STRENGTH }

    /** Effort ressenti par défaut d'une séance faite sans ressenti noté. */
    public static int defaultRpe(WorkoutType type) {
        return switch (type) {
            case EASY, TECHNIQUE -> 3;
            case OPENER -> 4;
            case LONG, STRENGTH, FIXED -> 5;
            case QUALITY, BRICK -> 7;
            case RACE -> 9;
        };
    }

    /** Effort ressenti estimé depuis la fréquence cardiaque moyenne d'une activité de la montre. */
    public static int rpeFromHeartRate(Integer avgHr, Integer maxHr) {
        if (avgHr == null || maxHr == null || maxHr <= 0) return 4;
        double pct = (double) avgHr / maxHr;
        return pct < .7 ? 3 : pct < .8 ? 4 : pct < .87 ? 6 : pct < .92 ? 7 : 8;
    }
}
