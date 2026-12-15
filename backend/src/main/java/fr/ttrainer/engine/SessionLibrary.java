package fr.ttrainer.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Bibliothèque des séances clés de course à pied et de vélo, par phase, objectif et niveau.
 * Chaque séance a une échelle de progression (un cran par étape de la phase). Méthode : docs/methode-entrainement.md.
 */
final class SessionLibrary {
    /** Allure cible d'un effort de course, à partir de la course récente : l'allure qu'on tiendrait sur cette distance. */
    enum Target {
        SPEED(1500), VMA(3000), PACE_5K(5000), PACE_10K(10000), HALF(21097), MARATHON(42195);

        final int raceM;

        Target(int raceM) { this.raceM = raceM; }
    }

    /**
     * Un effort ou une récupération. En distance quand {@code meters} est donné : la durée est alors estimée par la fabrique.
     *
     * @param target allure précise ; sinon la zone donne la cible
     */
    record Piece(String label, Zone zone, int sec, Integer meters, Target target) {
        Piece(String label, Zone zone, int sec) { this(label, zone, sec, null, null); }
    }

    record Part(int reps, List<Piece> pieces) {
        int totalSec() { return reps * pieces.stream().mapToInt(Piece::sec).sum(); }
    }

    record Session(String title, String purpose, List<Part> parts) {}

    /** Une séance de la bibliothèque, déclinée selon le niveau et le cran de progression. */
    interface Recipe {
        Session make(Level level, Stage stage);
    }

    /** Répétitions : nombre, durée de l'effort et de la récupération, en secondes. */
    private record Rep(int reps, int on, int off) {}

    private static Rep r(int reps, double onMin, double offMin) { return new Rep(reps, (int) (onMin * 60), (int) (offMin * 60)); }

    private static Rep[] ladder(Rep... reps) { return reps; }

    /** Cran de l'échelle du niveau, selon l'avancée dans la phase. */
    private static Rep step(Rep[][] byLevel, Level level, Stage stage) {
        Rep[] ladder = byLevel[level.ordinal()];
        return ladder[stage.rung(ladder.length)];
    }

    /** Valeur d'un tableau [niveau][cran]. */
    private static int pick(int[][] byLevel, Level level, Stage stage) {
        int[] ladder = byLevel[level.ordinal()];
        return ladder[stage.rung(ladder.length)];
    }

    private static <T> T by(Level level, T beginner, T intermediate, T advanced) {
        return switch (level) { case BEGINNER -> beginner; case INTERMEDIATE -> intermediate; case ADVANCED -> advanced; };
    }

    private static Part reps(Rep rep, String effort, Zone zone, String recovery) {
        List<Piece> pieces = new ArrayList<>(List.of(new Piece(effort, zone, rep.on)));
        if (rep.off > 0) pieces.add(new Piece(recovery, Zone.Z1, rep.off));
        return new Part(rep.reps, pieces);
    }

    /** Répétitions en distance, à une allure cible ou à l'allure du jour J (zone RACE). */
    private static Part meters(int reps, int meters, Target target, Zone zone, String effort, int recoverySec) {
        return new Part(reps, List.of(new Piece(effort, zone, 0, meters, target), new Piece(JOG, Zone.Z1, recoverySec)));
    }

    private static Part rest(String label, int sec) { return new Part(1, List.of(new Piece(label, Zone.Z1, sec))); }

    private static Session simple(String title, String purpose, Rep rep, String effort, Zone zone, String recovery) {
        return new Session(title, purpose, List.of(reps(rep, effort, zone, recovery)));
    }

    /** Pyramide en distance : chaque palier suivi d'une récupération d'environ la moitié du temps d'effort. */
    private static Session pyramid(String title, String purpose, int[] steps, Target target, Zone zone, String effort) {
        List<Part> parts = new ArrayList<>();
        for (int m : steps) parts.add(meters(1, m, target, zone, m + " m " + effort, Math.clamp(m * 3 / 20, 45, 150)));
        return new Session(title, purpose, parts);
    }

    // ---------------------------------------------------------------- course à pied

    private static final String JOG = "Trot de récupération";

    /** Groupes d'objectifs : la nature des séances clés dépend surtout de la durée de la course. */
    enum Group { SHORT, HALF, LONG }

    static Group group(RaceFormat f) {
        return switch (f) {
            case RUN_5K, RUN_10K, TRI_S, TRI_M -> Group.SHORT;
            case HALF_MARATHON, TRI_L -> Group.HALF;
            default -> Group.LONG;
        };
    }

    private static final Rep[][] HILLS = {
            ladder(r(6, .5, 1.5), r(7, .5, 1.5), r(8, .5, 1.5), r(8, .5, 1.5)),
            ladder(r(8, .75, 1.5), r(9, .75, 1.5), r(10, .75, 1.5), r(12, .75, 1.5)),
            ladder(r(10, .75, 1.5), r(12, .75, 1.5), r(12, .75, 1.5), r(14, .75, 1.5))};
    private static final Rep[][] TEMPO = {
            ladder(r(2, 6, 2), r(2, 8, 2), r(3, 6, 2), r(3, 8, 2)),
            ladder(r(3, 8, 2), r(3, 10, 2), r(2, 15, 2), r(2, 20, 2)),
            ladder(r(3, 10, 2), r(3, 12, 2), r(2, 20, 2), r(1, 30, 0))};
    private static final Rep[][] THRESHOLD = {
            ladder(r(3, 5, 2), r(4, 5, 2), r(3, 7, 2), r(4, 7, 2)),
            ladder(r(4, 6, 2), r(3, 10, 2), r(3, 12, 2.5), r(2, 18, 3)),
            ladder(r(5, 6, 1.5), r(4, 10, 2), r(3, 15, 2), r(2, 20, 3))};
    private static final Rep[][] VO2 = {
            ladder(r(5, 2, 2), r(6, 2, 2), r(5, 3, 2.5), r(6, 3, 2.5)),
            ladder(r(5, 3, 2.5), r(6, 3, 2.5), r(5, 4, 3), r(4, 5, 3)),
            ladder(r(6, 3, 2), r(5, 4, 2.5), r(6, 4, 2.5), r(5, 5, 3))};
    private static final int[][] THIRTY_SETS = {{1, 1, 2, 2}, {2, 2, 3, 3}, {3, 3, 3, 4}};
    private static final int[][] THIRTY_REPS = {{8, 10, 8, 10}, {10, 12, 10, 12}, {10, 12, 15, 12}};
    private static final Rep[][] LONG_HILLS = {
            ladder(r(4, 1, 1.5), r(5, 1, 1.5), r(6, 1, 1.5), r(6, 1, 1.5)),
            ladder(r(6, 1.5, 2), r(6, 1.5, 2), r(8, 1.5, 2), r(8, 1.5, 2)),
            ladder(r(6, 2, 2.5), r(7, 2, 2.5), r(8, 2, 2.5), r(8, 2, 2.5))};
    private static final int[][] SPRINTS_200 = {{8, 10, 10, 12}, {10, 12, 14, 16}, {12, 14, 16, 20}};
    private static final int[][] REPS_400 = {{6, 7, 8, 10}, {8, 10, 10, 12}, {10, 12, 12, 15}};
    private static final int[][] REPS_1000 = {{4, 4, 5, 5}, {5, 5, 6, 6}, {6, 6, 7, 8}};
    private static final int[][] CONTINUOUS = {{10, 12, 15, 15}, {15, 18, 20, 20}, {20, 20, 25, 25}};

    private static final Recipe RUN_HILLS = (l, s) -> simple("Côtes courtes",
            "Renforcer la foulée et la puissance, sans fatigue acide. Monte en restant gainé, redescends en trottinant.",
            step(HILLS, l, s), "Montée dynamique, buste droit", Zone.Z5, "Descente en trottinant");

    private static final Recipe RUN_FARTLEK = (l, s) -> {
        if (l == Level.BEGINNER) {
            int reps = new int[]{6, 8, 10, 12}[s.rung(4)];
            return simple("Fartlek 1 min / 1 min", "Retrouver du rythme en restant relâché.", new Rep(reps, 60, 60), "Effort soutenu", Zone.Z4, JOG);
        }
        int top = by(l, new int[]{3, 3, 3, 3}, new int[]{3, 3, 4, 5}, new int[]{4, 4, 5, 5})[s.rung(4)];
        List<Part> parts = new ArrayList<>();
        for (int m = 1; m <= top; m++) parts.add(reps(r(1, m, 1), m + " min soutenu", Zone.Z4, JOG));
        for (int m = top - 1; m >= 1; m--) parts.add(reps(r(1, m, 1), m + " min soutenu", Zone.Z4, JOG));
        return new Session("Fartlek pyramide", "Varier les rythmes pour développer l'aisance à allure soutenue.", parts);
    };

    private static final Recipe RUN_TEMPO = (l, s) -> simple("Tempo", "Tenir une allure soutenue mais contrôlée : tu peux dire quelques mots.",
            step(TEMPO, l, s), "Allure tempo", Zone.Z3, JOG);

    private static final Recipe RUN_THRESHOLD = (l, s) -> simple("Seuil", "Repousser l'allure que tu peux tenir longtemps. Régulier du premier au dernier bloc.",
            step(THRESHOLD, l, s), "Allure seuil", Zone.Z4, JOG);

    private static final Recipe RUN_THRESHOLD_PYRAMID = (l, s) -> {
        boolean longer = s.rung(4) >= 2;
        int[] minutes = by(l, longer ? new int[]{3, 5, 7, 5, 3} : new int[]{2, 4, 6, 4, 2},
                longer ? new int[]{4, 6, 8, 6, 4} : new int[]{3, 5, 7, 5, 3},
                longer ? new int[]{5, 7, 9, 7, 5} : new int[]{4, 6, 8, 6, 4});
        List<Part> parts = new ArrayList<>();
        for (int m : minutes) parts.add(reps(r(1, m, 1.5), m + " min allure seuil", Zone.Z4, JOG));
        return new Session("Pyramide au seuil", "Rester au seuil sur des durées qui montent puis redescendent : la même allure du début à la fin.", parts);
    };

    private static final Recipe RUN_CONTINUOUS = (l, s) -> new Session("Seuil continu",
            "Tenir l'allure seuil d'un seul bloc : concentration, respiration régulière, pas d'accélération à la fin.",
            List.of(new Part(1, List.of(new Piece("Allure seuil, d'un bloc", Zone.Z4, pick(CONTINUOUS, l, s) * 60)))));

    private static final Recipe RUN_VO2 = (l, s) -> simple("Intervalles longs", "Développer la puissance aérobie (VO2max). Récupère en trottinant.",
            step(VO2, l, s), "Effort, allure 3-5 km", Zone.Z5, JOG);

    private static final Recipe RUN_THIRTY = (l, s) -> {
        int rung = s.rung(4), sets = THIRTY_SETS[l.ordinal()][rung], n = THIRTY_REPS[l.ordinal()][rung];
        List<Part> parts = new ArrayList<>();
        for (int i = 0; i < sets; i++) {
            if (i > 0) parts.add(rest("Récupération entre les séries", 180));
            parts.add(new Part(n, List.of(new Piece("30 s vite (VMA)", Zone.Z5, 30, null, Target.VMA), new Piece("30 s trot", Zone.Z1, 30))));
        }
        return new Session("30/30", "Accumuler du temps près de la VMA sans s'épuiser : relâché et régulier.", parts);
    };

    private static final Recipe RUN_200 = (l, s) -> new Session("200 m vites",
            "Travailler la vitesse et l'économie de course : rapide mais relâché, sans sprinter. Pense à une foulée haute et légère.",
            List.of(meters(pick(SPRINTS_200, l, s), 200, Target.SPEED, Zone.Z5, "200 m vite et relâché", by(l, 90, 75, 75))));

    private static final Recipe RUN_400 = (l, s) -> new Session("400 m à VMA",
            "La séance de référence pour la VMA : même chrono sur chaque 400 m. Si le dernier est bien plus lent, tu es parti trop vite.",
            List.of(meters(pick(REPS_400, l, s), 400, Target.VMA, Zone.Z5, "400 m à VMA", by(l, 90, 75, 60))));

    private static final Recipe RUN_1000 = (l, s) -> new Session("1000 m",
            "Développer la VO2max sur des efforts de 3 à 5 minutes, à l'allure d'un 5 km. Régularité avant tout.",
            List.of(meters(pick(REPS_1000, l, s), 1000, Target.PACE_5K, Zone.Z5, "1000 m allure 5 km", by(l, 150, 120, 120))));

    private static final Recipe RUN_VMA_PYRAMID = (l, s) -> pyramid("Pyramide VMA",
            "Varier les distances à VMA : la récupération suit la longueur de l'effort. Même allure sur chaque palier.",
            by(l, new int[]{200, 400, 600, 400, 200},
                    new int[]{200, 400, 600, 800, 600, 400, 200},
                    s.rung(4) >= 2 ? new int[]{200, 400, 600, 800, 1000, 800, 600, 400, 200} : new int[]{200, 400, 600, 800, 600, 400, 200}),
            Target.VMA, Zone.Z5, "à VMA");

    private static final Recipe RUN_LONG_HILLS = (l, s) -> simple("Côtes longues",
            "Gagner en force et en puissance aérobie. Garde la même vitesse en haut qu'en bas.",
            step(LONG_HILLS, l, s), "Montée soutenue", Zone.Z4, "Descente en trottinant");

    private static final Recipe RUN_MIXED = (l, s) -> {
        int rung = s.rung(4);
        int threshold = by(l, 6, 8, 10), fast = new int[]{5, 6, 8, 8}[rung];
        return new Session("Seuil puis vitesse", "Courir vite sur de la fatigue : deux blocs au seuil, puis des accélérations.",
                List.of(reps(new Rep(2, threshold * 60, 120), "Allure seuil", Zone.Z4, JOG), rest("Récupération", 180),
                        meters(fast, 300, Target.VMA, Zone.Z5, "300 m vite", 60)));
    };

    /** Allure course en durée, par distance : [niveau][cran]. Le triathlon suit la distance de sa course à pied. */
    private static Rep[][] racePace(RaceFormat f) {
        return switch (f) {
            case RUN_5K, TRI_S -> new Rep[][]{
                    ladder(r(4, 2, 2), r(5, 2, 2), r(4, 3, 2), r(5, 3, 2)),
                    ladder(r(5, 3, 2), r(6, 3, 2), r(5, 4, 2), r(4, 5, 2)),
                    ladder(r(6, 3, 1.5), r(5, 4, 2), r(6, 4, 2), r(5, 5, 2))};
            case RUN_10K, TRI_M -> new Rep[][]{
                    ladder(r(4, 4, 2), r(3, 6, 2), r(4, 6, 2), r(3, 8, 2)),
                    ladder(r(5, 5, 2), r(4, 7, 2), r(3, 10, 2), r(2, 15, 3)),
                    ladder(r(5, 6, 1.5), r(4, 8, 2), r(3, 12, 2), r(2, 18, 3))};
            case HALF_MARATHON, TRI_L -> new Rep[][]{
                    ladder(r(3, 8, 3), r(3, 10, 3), r(2, 15, 3), r(3, 12, 3)),
                    ladder(r(3, 10, 3), r(3, 12, 3), r(2, 20, 3), r(2, 25, 4)),
                    ladder(r(3, 12, 2), r(3, 15, 3), r(2, 25, 3), r(3, 20, 3))};
            default -> new Rep[][]{
                    ladder(r(2, 15, 3), r(3, 12, 3), r(2, 20, 4), r(2, 25, 4)),
                    ladder(r(2, 20, 3), r(3, 20, 3), r(2, 30, 4), r(3, 25, 4)),
                    ladder(r(3, 20, 3), r(2, 30, 3), r(3, 25, 3), r(2, 40, 4))};
        };
    }

    private static String raceNote(RaceFormat f) {
        return f.triathlon() ? " Après le vélo, cette allure te paraîtra plus dure : apprends-la sur des jambes fraîches." : "";
    }

    private static Recipe runRacePace(RaceFormat f) {
        return (l, s) -> simple("Allure course", "Mémoriser l'allure du jour J, de plus en plus longtemps." + raceNote(f),
                step(racePace(f), l, s), "Allure course", Zone.RACE, JOG);
    }

    /** Spécifique 5 et 10 km : des 1000 m à l'allure du jour J, de plus en plus nombreux, récupération de plus en plus courte. */
    private static Recipe runRaceKilometers(RaceFormat f) {
        boolean five = f == RaceFormat.RUN_5K || f == RaceFormat.TRI_S;
        int[][] reps = five ? new int[][]{{3, 4, 4, 5}, {4, 5, 5, 6}, {5, 6, 6, 7}} : new int[][]{{4, 5, 5, 6}, {5, 6, 7, 8}, {6, 7, 8, 10}};
        return (l, s) -> new Session("Allure course : 1000 m",
                "Caler l'allure du jour J au kilomètre près. La récupération raccourcit au fil des semaines : c'est l'allure qui doit devenir facile." + raceNote(f),
                List.of(meters(pick(reps, l, s), 1000, null, Zone.RACE, "1000 m allure course", Math.max(60, by(l, 120, 90, 75) - s.rung(4) * 10))));
    }

    private static Recipe runRacePyramid(RaceFormat f) {
        return (l, s) -> pyramid("Pyramide allure course",
                "Des paliers à l'allure du jour J : allonger sans accélérer, puis tenir la même allure en redescendant." + raceNote(f),
                by(l, new int[]{400, 800, 1200, 800, 400}, new int[]{500, 1000, 1500, 1000, 500},
                        s.rung(4) >= 2 ? new int[]{500, 1000, 1500, 2000, 1500, 1000, 500} : new int[]{500, 1000, 1500, 1000, 500}),
                null, Zone.RACE, "allure course");
    }

    /** Spécifique semi : la séance classique des 3 × 3000 m à l'allure du jour J. */
    private static Recipe runRaceThreeK(RaceFormat f) {
        int[][] reps = {{2, 3, 2, 3}, {3, 3, 4, 3}, {3, 4, 3, 3}};
        int[][] distances = {{2000, 2000, 3000, 3000}, {2000, 3000, 3000, 4000}, {3000, 3000, 4000, 5000}};
        return (l, s) -> new Session("Allure course : " + pick(reps, l, s) + " × " + pick(distances, l, s) / 1000 + " km",
                "La séance clé du semi : de longs blocs à l'allure du jour J, avec peu de récupération. Bois entre les blocs." + raceNote(f),
                List.of(meters(pick(reps, l, s), pick(distances, l, s), null, Zone.RACE, "Allure course", by(l, 120, 120, 90))));
    }

    /** Spécifique marathon : l'allure marathon puis un peu de seuil, pour courir vite fatigué. */
    private static final Recipe RUN_MARATHON_THRESHOLD = (l, s) -> {
        int pace = new int[]{12, 15, 20, 20}[s.rung(4)];
        return new Session("Allure course et seuil", "Enchaîner l'allure du jour J et quelques minutes au seuil : apprendre à relancer avec de la fatigue.",
                List.of(new Part(2, List.of(new Piece("Allure course", Zone.RACE, pace * 60), new Piece("Allure seuil", Zone.Z4, 300),
                        new Piece(JOG, Zone.Z1, 180)))));
    };

    /** Affûtage : un rappel plus court que le dernier bloc spécifique, l'intensité est gardée. */
    private static Recipe runRaceReminder(RaceFormat f) {
        return (l, s) -> {
            Rep[] ladder = racePace(f)[l.ordinal()];
            Rep top = ladder[1];
            return simple("Rappel d'allure course", "Garder les sensations de l'allure du jour J avec moins de volume.",
                    new Rep(Math.max(2, top.reps - 1), top.on, top.off), "Allure course", Zone.RACE, JOG);
        };
    }

    /** Semaine de course : quelques minutes à l'allure, sans aucune fatigue. */
    private static Recipe runRaceWeek(RaceFormat f) {
        return (l, s) -> {
            Rep first = racePace(f)[l.ordinal()][0];
            return simple("Rappel d'allure, court", "Quelques minutes à l'allure du jour J pour garder les jambes vives. Tu dois finir frais.",
                    new Rep(Math.min(3, first.reps), Math.min(first.on, 300), 120), "Allure course", Zone.RACE, JOG);
        };
    }

    private static final Recipe RUN_SHARPEN = (l, s) -> new Session("Vivacité",
            "Garder du tonus sans te fatiguer : efforts courts, récupération complète.",
            List.of(meters(by(l, 5, 6, 8), 300, Target.PACE_5K, Zone.Z5, "300 m vif et relâché", 120)));

    /**
     * Séances clés possibles, dans l'ordre où elles tournent. Les listes alternent une séance « vitesse / VMA » et une
     * séance « seuil » : une semaine à deux séances clés en a une de chaque.
     */
    static List<Recipe> run(Phase phase, RaceFormat f, Level l) {
        Group g = group(f);
        boolean beginner = l == Level.BEGINNER, advanced = l == Level.ADVANCED;
        boolean five = f == RaceFormat.RUN_5K || f == RaceFormat.TRI_S;
        return switch (phase) {
            case BASE, RECOVERY -> beginner
                    ? (g == Group.SHORT ? List.of(RUN_FARTLEK, RUN_HILLS, RUN_THIRTY) : List.of(RUN_FARTLEK, RUN_HILLS))
                    : switch (g) {
                        case SHORT -> List.of(RUN_THIRTY, RUN_TEMPO, RUN_200, RUN_FARTLEK, RUN_HILLS);
                        case HALF -> List.of(RUN_HILLS, RUN_TEMPO, RUN_FARTLEK, RUN_THIRTY);
                        case LONG -> List.of(RUN_HILLS, RUN_TEMPO, RUN_200, RUN_FARTLEK);
                    };
            case BUILD -> switch (g) {
                case SHORT -> by(l, List.of(RUN_400, RUN_THRESHOLD, RUN_VMA_PYRAMID, RUN_LONG_HILLS),
                        List.of(RUN_400, RUN_THRESHOLD, RUN_VMA_PYRAMID, RUN_THRESHOLD_PYRAMID, RUN_1000, RUN_LONG_HILLS),
                        List.of(RUN_VMA_PYRAMID, RUN_THRESHOLD, RUN_1000, RUN_THRESHOLD_PYRAMID, RUN_400, RUN_MIXED));
                case HALF -> by(l, List.of(RUN_400, RUN_THRESHOLD, RUN_LONG_HILLS, RUN_THRESHOLD_PYRAMID),
                        List.of(RUN_1000, RUN_THRESHOLD, RUN_VO2, RUN_THRESHOLD_PYRAMID, RUN_LONG_HILLS, RUN_CONTINUOUS),
                        List.of(RUN_1000, RUN_THRESHOLD, RUN_VMA_PYRAMID, RUN_THRESHOLD_PYRAMID, RUN_VO2, RUN_CONTINUOUS));
                case LONG -> by(l, List.of(RUN_LONG_HILLS, RUN_TEMPO, RUN_400, RUN_THRESHOLD),
                        List.of(RUN_VO2, RUN_THRESHOLD, RUN_LONG_HILLS, RUN_THRESHOLD_PYRAMID, RUN_1000, RUN_CONTINUOUS),
                        List.of(RUN_1000, RUN_THRESHOLD, RUN_VO2, RUN_CONTINUOUS, RUN_LONG_HILLS, RUN_THRESHOLD_PYRAMID));
            };
            case SPECIFIC -> switch (g) {
                case SHORT -> beginner ? List.of(runRaceKilometers(f), RUN_THRESHOLD)
                        : five ? List.of(runRaceKilometers(f), RUN_400, runRacePyramid(f), RUN_THRESHOLD)
                        : List.of(runRaceKilometers(f), RUN_THRESHOLD, runRacePyramid(f), RUN_400);
                case HALF -> beginner ? List.of(runRaceThreeK(f), RUN_THRESHOLD)
                        : List.of(runRaceThreeK(f), RUN_THRESHOLD, runRacePace(f), RUN_THRESHOLD_PYRAMID);
                case LONG -> beginner ? List.of(runRacePace(f), RUN_THRESHOLD)
                        : List.of(runRacePace(f), RUN_THRESHOLD, advanced ? RUN_MARATHON_THRESHOLD : RUN_CONTINUOUS, RUN_THRESHOLD_PYRAMID);
            };
            case TAPER -> List.of(runRaceReminder(f), RUN_SHARPEN);
            case RACE -> List.of(runRaceWeek(f));
        };
    }

    // ---------------------------------------------------------------- vélo

    private static final String SPIN = "Pédalage souple";

    private static final Rep[][] FORCE = {
            ladder(r(4, 4, 3), r(5, 4, 3), r(6, 4, 3), r(6, 4, 3)),
            ladder(r(5, 5, 3), r(6, 5, 3), r(6, 5, 3), r(7, 5, 3)),
            ladder(r(6, 6, 3), r(6, 6, 3), r(7, 6, 3), r(8, 6, 3))};
    private static final Rep[][] SWEET_SPOT = {
            ladder(r(3, 8, 5), r(3, 10, 5), r(2, 15, 5), r(2, 18, 5)),
            ladder(r(3, 10, 5), r(3, 12, 5), r(2, 20, 5), r(3, 15, 5)),
            ladder(r(3, 12, 5), r(3, 15, 5), r(2, 25, 5), r(3, 20, 5))};
    private static final Rep[][] BIKE_THRESHOLD = {
            ladder(r(3, 6, 4), r(3, 8, 4), r(4, 8, 4), r(3, 10, 5)),
            ladder(r(4, 8, 4), r(3, 12, 5), r(3, 15, 5), r(2, 20, 5)),
            ladder(r(3, 12, 5), r(3, 15, 5), r(2, 20, 5), r(3, 20, 5))};
    private static final Rep[][] BIKE_VO2 = {
            ladder(r(5, 2, 2), r(6, 2, 2), r(5, 3, 3), r(6, 3, 3)),
            ladder(r(5, 3, 3), r(6, 3, 3), r(5, 4, 3), r(6, 4, 3)),
            ladder(r(6, 3, 3), r(5, 4, 3), r(6, 4, 3), r(5, 5, 3))};

    private static final Recipe BIKE_FORCE = (l, s) -> simple("Force à basse cadence",
            "Gagner en force : gros braquet, 50 à 60 tours/min, assis, sans tirer sur le guidon.",
            step(FORCE, l, s), "Gros braquet, 50-60 tr/min", Zone.Z3, SPIN);

    private static final Recipe BIKE_CADENCE = (l, s) -> simple("Vélocité",
            "Améliorer la fluidité du pédalage : cadence haute, bassin immobile sur la selle.",
            new Rep(by(l, new int[]{5, 6, 8, 8}, new int[]{6, 8, 10, 10}, new int[]{8, 10, 12, 12})[s.rung(4)], 60, 120),
            "Cadence 110 tr/min et plus", Zone.Z3, SPIN);

    private static final Recipe BIKE_SWEET_SPOT = (l, s) -> simple("Sweet spot",
            "Le meilleur rapport gain / fatigue : juste sous le seuil, longtemps.",
            step(SWEET_SPOT, l, s), "Sweet spot, haut du tempo", Zone.Z3, SPIN);

    private static final Recipe BIKE_THRESHOLD_SESSION = (l, s) -> simple("Seuil vélo", "Élever la puissance que tu tiens dans la durée.",
            step(BIKE_THRESHOLD, l, s), "Puissance seuil", Zone.Z4, SPIN);

    private static final Recipe BIKE_VO2_SESSION = (l, s) -> simple("PMA vélo", "Développer la puissance maximale aérobie. Récupère en moulinant.",
            step(BIKE_VO2, l, s), "Effort PMA", Zone.Z5, SPIN);

    private static final Recipe BIKE_OVER_UNDER = (l, s) -> {
        int sets = new int[]{2, 3, 3, 4}[s.rung(4)];
        List<Part> parts = new ArrayList<>();
        for (int i = 0; i < sets; i++) {
            if (i > 0) parts.add(rest(SPIN, 300));
            parts.add(new Part(3, List.of(new Piece("Juste sous le seuil", Zone.Z4, 120), new Piece("Au-dessus du seuil", Zone.Z5, 60))));
        }
        return new Session("Over-under", "Apprendre à relancer et à éliminer la fatigue autour du seuil, comme en course.", parts);
    };

    private static final Recipe BIKE_PYRAMID = (l, s) -> {
        int top = by(l, 3, 4, 5);
        List<Part> parts = new ArrayList<>();
        for (int m = 1; m <= top; m++) parts.add(reps(r(1, m, m), m + " min PMA", Zone.Z5, SPIN));
        for (int m = top - 1; m >= 1; m--) parts.add(reps(r(1, m, m), m + " min PMA", Zone.Z5, SPIN));
        return new Session("Pyramide vélo", "Monter puis redescendre les paliers à PMA, avec autant de récupération que d'effort. Même puissance sur chaque palier.", parts);
    };

    private static Rep[] bikeRace(RaceFormat f) {
        return switch (f) {
            case TRI_S -> ladder(r(3, 8, 4), r(3, 10, 4), r(4, 10, 4), r(3, 12, 4));
            case TRI_M -> ladder(r(3, 12, 5), r(3, 15, 5), r(2, 25, 5), r(3, 20, 5));
            case TRI_L -> ladder(r(3, 15, 5), r(2, 30, 5), r(3, 25, 5), r(2, 40, 5));
            default -> ladder(r(2, 30, 5), r(3, 30, 5), r(2, 45, 5), r(2, 60, 5));
        };
    }

    private static Recipe bikeRacePace(RaceFormat f) {
        return (l, s) -> {
            Rep[] ladder = bikeRace(f);
            Rep rep = ladder[s.rung(ladder.length)];
            // Un débutant fait un bloc de moins.
            return simple("Puissance course", "Mémoriser la puissance du jour J et t'alimenter en roulant.",
                    new Rep(Math.max(1, rep.reps - (l == Level.BEGINNER ? 1 : 0)), rep.on, rep.off), "Puissance course", Zone.RACE, SPIN);
        };
    }

    private static Recipe bikeReminder(RaceFormat f, boolean raceWeek) {
        return (l, s) -> {
            Rep first = bikeRace(f)[0];
            return raceWeek
                    ? simple("Rappel de puissance, court", "Quelques minutes à la puissance du jour J, jambes vives, aucune fatigue.",
                    new Rep(3, Math.min(first.on, 300), 180), "Puissance course", Zone.RACE, SPIN)
                    : simple("Rappel de puissance course", "Garder les sensations du jour J avec moins de volume.",
                    new Rep(Math.max(2, first.reps - 1), first.on, first.off), "Puissance course", Zone.RACE, SPIN);
        };
    }

    private static final Recipe BIKE_SHARPEN = (l, s) -> simple("Vivacité vélo", "Garder du tonus : efforts courts, récupération complète.",
            new Rep(by(l, 5, 6, 8), 60, 180), "1 min vif", Zone.Z5, SPIN);

    static List<Recipe> bike(Phase phase, RaceFormat f, Level l) {
        if (!f.triathlon() && (phase == Phase.SPECIFIC || phase == Phase.TAPER || phase == Phase.RACE)) {
            return List.of(BIKE_THRESHOLD_SESSION); // vélo d'un coureur : pas d'allure course à vélo
        }
        return switch (phase) {
            case BASE, RECOVERY -> l == Level.BEGINNER ? List.of(BIKE_FORCE, BIKE_CADENCE) : List.of(BIKE_FORCE, BIKE_SWEET_SPOT, BIKE_CADENCE);
            case BUILD -> by(l, List.of(BIKE_THRESHOLD_SESSION, BIKE_VO2_SESSION),
                    List.of(BIKE_THRESHOLD_SESSION, BIKE_VO2_SESSION, BIKE_SWEET_SPOT, BIKE_PYRAMID),
                    List.of(BIKE_THRESHOLD_SESSION, BIKE_VO2_SESSION, BIKE_OVER_UNDER, BIKE_PYRAMID));
            case SPECIFIC -> List.of(bikeRacePace(f), BIKE_THRESHOLD_SESSION);
            case TAPER -> List.of(bikeReminder(f, false), BIKE_SHARPEN);
            case RACE -> List.of(bikeReminder(f, true));
        };
    }

    private SessionLibrary() {}
}
