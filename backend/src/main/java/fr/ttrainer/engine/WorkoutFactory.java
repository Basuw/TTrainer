package fr.ttrainer.engine;

import fr.ttrainer.engine.SessionLibrary.Part;
import fr.ttrainer.engine.SessionLibrary.Piece;
import fr.ttrainer.engine.SessionLibrary.Recipe;
import fr.ttrainer.engine.SessionLibrary.Session;
import fr.ttrainer.engine.SessionLibrary.Target;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Construit le contenu détaillé des séances : la bibliothèque donne le corps de séance selon la phase, le niveau du sport
 * et l'avancée dans la phase ; la fabrique ajoute échauffement, retour au calme et cibles (allures, watts, FC).
 */
final class WorkoutFactory {
    private static final double[][] RUN_FRACTIONS = {{.59, .65}, {.65, .74}, {.78, .84}, {.86, .90}, {.96, 1.0}};
    private static final int[][] BIKE_FTP = {{45, 55}, {56, 75}, {76, 90}, {93, 103}, {106, 118}};
    private static final int[][] SWIM_OFFSET = {{12, 20}, {6, 12}, {3, 6}, {0, 2}, {-5, -2}};
    private static final int[][] HR = {{60, 68}, {68, 78}, {78, 86}, {86, 92}, {92, 98}};
    private static final String[] DRILLS = {"Rattrapé", "Poings fermés", "Battements sur le côté, bras devant",
            "6-1-6 (6 battements, 1 mouvement, 6 battements)", "Nage à un bras", "Godille avant", "Respiration tous les 3 temps",
            "Ondulations sous l'eau", "Main qui frôle l'eau au retour du bras"};

    private final Athlete athlete;
    private final Double vdot;

    WorkoutFactory(Athlete athlete) {
        this.athlete = athlete;
        this.vdot = athlete.refDistanceM() != null && athlete.refTimeSec() != null
                ? (Double) Paces.vdot(athlete.refDistanceM(), athlete.refTimeSec()) : null;
    }

    private Integer predictedSec(Goal goal) {
        return vdot == null || goal.method().triathlon() ? null : (Integer) Paces.predictSec(vdot, goal.distanceM());
    }

    /** Un objectif plus rapide de plus de 5 % que le niveau actuel ne sert pas à calibrer les séances. */
    boolean tooAmbitious(Goal goal) {
        Integer predicted = predictedSec(goal);
        return predicted != null && goal.targetSec() != null && goal.targetSec() < predicted * .95;
    }

    private static <T> T by(Level level, T beginner, T intermediate, T advanced) {
        return switch (level) { case BEGINNER -> beginner; case INTERMEDIATE -> intermediate; case ADVANCED -> advanced; };
    }

    /**
     * Séance facile. Varie selon la phase et le rang dans la semaine : récupération, course-marche pour un débutant,
     * lignes droites, footing progressif ou vallonné, vélocité à vélo.
     *
     * @param nth rang de la séance facile dans la semaine, à partir de 0
     */
    PlannedWorkout easy(LocalDate date, Sport sport, int minutes, Stage stage, int nth, Goal goal) {
        Level level = athlete.level(sport);
        Phase phase = stage.phase();
        int sec = minutes * 60;
        if (sport == Sport.BIKE) {
            if (phase == Phase.RECOVERY) {
                return build(date, sport, WorkoutType.EASY, "Vélo de récupération", "Faire tourner les jambes sans forcer : petit braquet, terrain plat.",
                        List.of(one(timed("Pédalage souple", sport, Zone.Z1, sec, goal))));
            }
            if (!stage.gentle() && (stage.week() + nth) % 2 == 1 && minutes >= 45) {
                return build(date, sport, WorkoutType.EASY, "Endurance et vélocité", "Endurance facile avec quelques passages en cadence haute.",
                        List.of(one(timed("Endurance", sport, Zone.Z2, sec - 15 * 60 - 600, goal)),
                                new Block(5, List.of(timed("Cadence 110 tr/min", sport, Zone.Z3, 60, goal), timed("Cadence libre", sport, Zone.Z2, 120, goal))),
                                one(timed("Retour au calme", sport, Zone.Z1, 600, goal))));
            }
            return build(date, sport, WorkoutType.EASY, "Endurance vélo", "Construire l'endurance : tu dois pouvoir parler sans être essoufflé.",
                    List.of(one(timed("Endurance", sport, Zone.Z2, sec, goal))));
        }
        if (phase == Phase.RECOVERY) {
            return build(date, sport, WorkoutType.EASY, "Footing de récupération",
                    "Laisser le corps récupérer : très facile, sur terrain plat. Arrête-toi si une douleur apparaît.",
                    List.of(one(timed("Footing très facile", sport, Zone.Z1, sec, goal))));
        }
        if (level == Level.BEGINNER && athlete.weeklyMinutes() < 120 && phase == Phase.BASE && stage.week() < 4) {
            int run = Math.min(6, 3 + stage.week());
            int reps = Math.max(3, minutes / (run + 1));
            return build(date, sport, WorkoutType.EASY, "Course et marche alternées",
                    "Habituer le corps à courir sans te blesser. Marche franchement pendant les pauses ; les blocs de course s'allongent chaque semaine.",
                    List.of(new Block(reps, List.of(timed("Course facile", sport, Zone.Z2, run * 60, goal), timed("Marche", sport, Zone.Z1, 60, goal)))));
        }
        if (nth == 0 && minutes >= 25) {
            return build(date, sport, WorkoutType.EASY, "Footing et lignes droites",
                    "Endurance facile, puis quelques accélérations pour garder une foulée vive.",
                    List.of(one(timed("Footing facile", sport, Zone.Z2, sec - 480, goal)),
                            new Block(6, List.of(timed("Ligne droite, vite mais relâché", sport, Zone.Z5, 20, goal), timed("Trot", sport, Zone.Z1, 60, goal)))));
        }
        boolean building = phase == Phase.BUILD || phase == Phase.SPECIFIC;
        if (nth == 1 && building && !stage.gentle() && level != Level.BEGINNER && stage.week() % 2 == 0 && minutes >= 40) {
            return build(date, sport, WorkoutType.EASY, "Footing progressif", "Partir très facile et finir à allure soutenue, sans te mettre dans le rouge.",
                    List.of(one(timed("Footing facile", sport, Zone.Z2, sec - 600, goal)), one(timed("Fin progressive", sport, Zone.Z3, 600, goal))));
        }
        if (nth == 1 && phase == Phase.BASE && stage.week() % 2 == 1) {
            return build(date, sport, WorkoutType.EASY, "Footing vallonné", "Renforcer les jambes en douceur : garde un effort facile dans les côtes, quitte à ralentir.",
                    List.of(one(timed("Footing sur parcours vallonné", sport, Zone.Z2, sec, goal))));
        }
        return build(date, sport, WorkoutType.EASY, "Footing facile", "Construire l'endurance : tu dois pouvoir parler sans être essoufflé.",
                List.of(one(timed("Footing facile", sport, Zone.Z2, sec, goal))));
    }

    /** Sortie longue : endurance pure, finish progressif en développement, blocs à allure course en spécifique. */
    PlannedWorkout longSession(LocalDate date, Sport sport, int minutes, Stage stage, boolean racePace, Goal goal) {
        String name = sport == Sport.BIKE ? "Sortie longue vélo" : "Sortie longue";
        Phase phase = stage.phase();
        List<Block> blocks = new ArrayList<>();
        if (racePace && minutes >= 75) {
            int on = minutes >= 120 ? 1200 : 900, off = 300;
            int reps = Math.max(1, (int) (minutes * 60 * .45 / (on + off)));
            blocks.add(one(timed("Endurance", sport, Zone.Z2, minutes * 60 - 600 - reps * (on + off), goal)));
            blocks.add(new Block(reps, List.of(timed("Allure course", sport, Zone.RACE, on, goal), timed("Facile", sport, Zone.Z2, off, goal))));
            blocks.add(one(timed("Retour au calme", sport, Zone.Z1, 600, goal)));
            return build(date, sport, WorkoutType.LONG, name + " avec allure course",
                    "Apprendre à tenir l'allure de course avec de la fatigue. Teste ton ravitaillement.", blocks);
        }
        if (phase == Phase.RECOVERY) {
            return build(date, sport, WorkoutType.LONG, name + " tranquille", "Garder l'habitude de la durée, sans aucune intensité.",
                    List.of(one(timed("Endurance très facile", sport, Zone.Z1, minutes * 60, goal))));
        }
        boolean progressive = !stage.gentle() && athlete.level(sport) != Level.BEGINNER && minutes >= 60
                && (phase == Phase.BUILD && stage.week() % 2 == 1 || phase == Phase.SPECIFIC);
        if (progressive) {
            int finish = Math.clamp(minutes / 5 / 5 * 5, 10, 25);
            return build(date, sport, WorkoutType.LONG, name + " à finish progressif",
                    "Finir plus vite sur de la fatigue : les dernières minutes à allure soutenue, sans te mettre dans le rouge.",
                    List.of(one(timed("Endurance", sport, Zone.Z2, (minutes - finish) * 60, goal)), one(timed("Fin progressive", sport, Zone.Z3, finish * 60, goal))));
        }
        return build(date, sport, WorkoutType.LONG, name, "Développer l'endurance de fond. Pars doucement et bois régulièrement.",
                List.of(one(timed("Endurance", sport, Zone.Z2, minutes * 60, goal))));
    }

    PlannedWorkout brick(LocalDate date, int minutes, Stage stage, Goal goal) {
        boolean race = stage.phase() == Phase.SPECIFIC && minutes >= 15;
        return race
                ? build(date, Sport.RUN, WorkoutType.BRICK, "Enchaînement à allure course",
                "Courir à l'allure du jour J juste après le vélo : trouve ta cadence dans les 5 premières minutes.",
                List.of(one(timed("Mise en route, cadence haute", Sport.RUN, Zone.Z2, 300, goal)),
                        one(timed("Allure course", Sport.RUN, Zone.RACE, (minutes - 5) * 60, goal))))
                : build(date, Sport.RUN, WorkoutType.BRICK, "Course enchaînée après le vélo",
                "Habituer les jambes à courir juste après le vélo. Pars dans les 10 minutes.",
                List.of(one(timed("Course souple, cadence haute", Sport.RUN, Zone.Z2, minutes * 60, goal))));
    }

    PlannedWorkout opener(LocalDate date, Goal goal) {
        return build(date, Sport.RUN, WorkoutType.OPENER, "Réveil musculaire",
                "Garder les jambes vives la veille de la course, sans se fatiguer.",
                List.of(one(timed("Footing très facile", Sport.RUN, Zone.Z1, 720, goal)),
                        new Block(4, List.of(timed("Accélération progressive", Sport.RUN, Zone.Z4, 20, goal),
                                timed("Trot", Sport.RUN, Zone.Z1, 70, goal)))));
    }

    /** Séance clé de course ou de vélo, tirée de la bibliothèque. {@code rotation} varie la séance d'une semaine à l'autre. */
    PlannedWorkout quality(LocalDate date, Sport sport, int minutes, Stage stage, int rotation, Goal goal) {
        Level level = athlete.level(sport);
        List<Recipe> options = sport == Sport.BIKE
                ? SessionLibrary.bike(stage.phase(), goal.method(), level)
                : SessionLibrary.run(stage.phase(), goal.method(), level);
        Session session = options.get(Math.floorMod(rotation, options.size())).make(level, stage);
        // Séance courte : échauffement et retour au calme raccourcis, pour garder du temps au corps de séance.
        int warm = minutes < 50 ? 600 : 900, cool = minutes < 50 ? 300 : 600, budget = Math.max(900, minutes * 60 - warm - cool);
        // Les efforts en distance reçoivent une durée estimée, pour caler la séance dans le temps prévu.
        List<Part> estimated = session.parts().stream().map(p -> new Part(p.reps(), p.pieces().stream()
                .map(x -> x.meters() == null ? x : new Piece(x.label(), x.zone(), x.meters() * pace(x.target(), x.zone(), goal) / 1000, x.meters(), x.target()))
                .toList())).toList();
        List<Part> parts = fit(estimated, budget);
        // Ce que le corps de séance ne remplit pas revient en endurance : 10 min de plus à l'échauffement au plus, le reste au retour au calme.
        int spare = Math.clamp(budget - parts.stream().mapToInt(Part::totalSec).sum(), 0, 1200) / 60 * 60, extraWarm = Math.min(spare, 600);
        List<Block> blocks = new ArrayList<>();
        blocks.add(one(timed("Échauffement progressif", sport, Zone.Z2, warm + extraWarm, goal)));
        for (Part p : parts) {
            blocks.add(new Block(p.reps(), p.pieces().stream().map(x -> x.meters() != null ? meters(x.label(), x.zone(), x.meters(), x.target(), goal)
                    : timed(x.label(), sport, x.zone(), x.sec(), goal, x.target())).toList()));
        }
        blocks.add(one(timed("Retour au calme", sport, Zone.Z1, cool + spare - extraWarm, goal)));
        return build(date, sport, WorkoutType.QUALITY, session.title(), session.purpose(), blocks);
    }

    /** Raccourcit une séance trop longue pour le temps prévu : moins de répétitions, puis des efforts plus courts. */
    static List<Part> fit(List<Part> parts, int budget) {
        int total = parts.stream().mapToInt(Part::totalSec).sum();
        if (total <= budget * 1.25) return parts;
        double f = (double) budget / total;
        List<Part> fewer = parts.stream().map(p -> p.reps() > 2 ? new Part(Math.max(2, (int) Math.round(p.reps() * f)), p.pieces()) : p).toList();
        total = fewer.stream().mapToInt(Part::totalSec).sum();
        if (total <= budget * 1.25) return fewer;
        double g = (double) budget / total;
        return fewer.stream().map(p -> new Part(p.reps(), p.pieces().stream()
                .map(x -> x.sec() >= 240 && x.meters() == null ? new Piece(x.label(), x.zone(), Math.max(180, (int) (x.sec() * g / 60) * 60), null, x.target()) : x)
                .toList())).toList();
    }

    enum SwimKind { TECHNIQUE, QUALITY, ENDURANCE }

    /** Natation : éducatifs qui tournent chaque semaine, séries adaptées au niveau, seuil (CSS) puis allure course. */
    PlannedWorkout swim(LocalDate date, int minutes, SwimKind kind, Stage stage, Goal goal) {
        Level level = athlete.level(Sport.SWIM);
        Phase phase = stage.phase();
        int rest = by(level, 25, 15, 10);
        int total = Math.max(8, (int) Math.round(minutes * 60.0 / (css() + rest))) * 100;
        int warm = total >= 1500 ? 300 : 200, cool = total >= 1500 ? 200 : 100;
        int main = total - warm - cool;
        int rung = stage.rung(4);
        if (phase == Phase.RECOVERY && kind == SwimKind.QUALITY) kind = SwimKind.TECHNIQUE;
        List<Block> blocks = new ArrayList<>();
        blocks.add(one(swimStep("Échauffement : crawl, dos et brasse", Zone.Z1, warm, goal)));
        String title, purpose;
        WorkoutType type = WorkoutType.TECHNIQUE;
        switch (kind) {
            case QUALITY -> {
                type = WorkoutType.QUALITY;
                blocks.add(new Block(4, List.of(swimStep("Éducatif au choix", Zone.Z2, 50, goal), rest(15))));
                int used = 200;
                boolean race = phase == Phase.SPECIFIC || phase == Phase.TAPER || phase == Phase.RACE;
                if (race) {
                    int dist = by(level, 100, 200, new int[]{200, 300, 400, 400}[rung]);
                    if (phase != Phase.SPECIFIC) dist = Math.min(dist, 200);
                    int reps = Math.clamp((main - used) / dist, 2, 16);
                    if (phase == Phase.TAPER) reps = Math.max(2, reps * 2 / 3);
                    if (phase == Phase.RACE) reps = Math.min(reps, 4);
                    String label = goal.method().triathlon() && phase == Phase.SPECIFIC
                            ? "Allure course, regarde devant tous les 6 mouvements" : "Allure course";
                    blocks.add(new Block(reps, List.of(swimStep(label, Zone.RACE, dist, goal), rest(rest + 5))));
                    if (phase == Phase.TAPER) blocks.add(new Block(6, List.of(swimStep("Sprint", Zone.Z5, 25, goal), rest(30))));
                    title = phase == Phase.SPECIFIC ? "Natation allure course" : "Rappel d'allure en natation";
                    purpose = phase == Phase.SPECIFIC ? "Trouver un rythme régulier pour le jour J, et t'orienter sans perdre ta nage."
                            : "Garder les sensations de l'allure du jour J avec moins de volume.";
                } else {
                    boolean speed = stage.week() % 2 == 1 && level != Level.BEGINNER;
                    if (speed) {
                        blocks.add(new Block(8, List.of(swimStep("Sprint", Zone.Z5, 25, goal), rest(30))));
                        used += 200;
                    }
                    int dist = by(level, 50, new int[]{100, 100, 150, 200}[rung], new int[]{100, 200, 200, 300}[rung]);
                    int reps = Math.clamp((main - used) / dist, 3, 20);
                    blocks.add(new Block(reps, List.of(swimStep("Allure seuil (CSS)", Zone.Z4, dist, goal), rest(by(level, 20, 15, 10)))));
                    title = speed ? "Vitesse et seuil en natation" : "Natation au seuil";
                    purpose = speed ? "Des sprints pour la vitesse, puis une série au seuil pour la vitesse que tu tiens longtemps."
                            : "Élever ta vitesse soutenable : régulier d'une répétition à l'autre.";
                }
            }
            case ENDURANCE -> {
                int dist = by(level, new int[]{100, 150, 200, 200}, new int[]{200, 300, 400, 400}, new int[]{400, 500, 800, 1000})[rung];
                dist = Math.min(dist, Math.max(100, main / 2 / 100 * 100));
                int reps = Math.max(2, main / dist);
                boolean pull = stage.week() % 2 == 1;
                blocks.add(pull
                        ? new Block(Math.max(1, reps / 2), List.of(swimStep("Nage continue", Zone.Z2, dist, goal), rest(rest),
                        swimStep("Pull-buoy, nage ample", Zone.Z2, dist, goal), rest(rest)))
                        : new Block(reps, List.of(swimStep("Nage continue", Zone.Z2, dist, goal), rest(rest))));
                title = phase == Phase.RECOVERY ? "Natation souple" : pull ? "Endurance avec pull-buoy" : "Endurance en natation";
                purpose = "Nager longtemps avec une technique stable : régulier, respiration calme.";
            }
            default -> {
                String a = DRILLS[stage.week() * 2 % DRILLS.length], b = DRILLS[(stage.week() * 2 + 1) % DRILLS.length];
                int length = level == Level.BEGINNER ? 25 : 50;
                int pairs = Math.clamp(main / 600, 2, 6);
                blocks.add(new Block(pairs, List.of(swimStep("Éducatif : " + a, Zone.Z2, length, goal), rest(rest),
                        swimStep("Éducatif : " + b, Zone.Z2, length, goal), rest(rest))));
                int used = pairs * 2 * length;
                if (level == Level.ADVANCED) {
                    blocks.add(new Block(4, List.of(swimStep("Accélération", Zone.Z4, 25, goal), rest(20))));
                    used += 100;
                }
                blocks.add(new Block(Math.max(2, (main - used) / 100), List.of(swimStep("Nage complète, en appliquant les éducatifs", Zone.Z2, 100, goal), rest(rest))));
                title = "Technique en natation";
                purpose = "Nager mieux avant de nager plus fort. Éducatifs du jour : " + a.toLowerCase() + " et " + b.toLowerCase() + ".";
            }
        }
        blocks.add(one(swimStep("Souple", Zone.Z1, cool, goal)));
        return build(date, Sport.SWIM, type, title, purpose, blocks);
    }

    PlannedWorkout fixed(LocalDate date, FixedActivity a, boolean calm) {
        Zone zone = calm ? Zone.Z2 : switch (a.intensity()) { case EASY -> Zone.Z2; case MODERATE -> Zone.Z3; case HARD -> Zone.Z4; };
        String title = a.label() != null && !a.label().isBlank() ? a.label().trim() : switch (a.sport()) {
            case RUN -> "Course à pied";
            case BIKE -> "Vélo";
            case SWIM -> "Natation";
            case STRENGTH -> "Musculation";
            default -> "Autre sport";
        };
        String purpose = a.sport() == Sport.OTHER
                ? "Activité hors plan : les séances dures sont placées loin d'elle."
                : "Séance fixe que tu as indiquée : elle compte dans ta semaine.";
        if (calm) purpose += " La course approche : reste à une intensité facile.";
        return build(date, a.sport(), WorkoutType.FIXED, title, purpose, List.of(one(timed(title, a.sport(), zone, a.minutes() * 60, null))));
    }

    /** Exercice prescrit : identifiant dans la base {@link Exercises}, séries et consigne (répétitions, durée, charge). */
    private record Exercise(String id, int sets, String reps) {}

    private static Exercise x(String id, int sets, String reps) {
        if (!Exercises.exists(id)) throw new IllegalArgumentException("exercice inconnu : " + id);
        return new Exercise(id, sets, reps);
    }

    /**
     * Renforcement pour l'endurance, selon le niveau en renforcement : force générale (séances A et B en alternance),
     * puis force et pliométrie, puis simple entretien à l'approche de la course.
     */
    PlannedWorkout strength(LocalDate date, Stage stage) {
        Level level = athlete.level(Sport.STRENGTH);
        boolean b = stage.week() % 2 == 1;
        boolean advanced = level == Level.ADVANCED;
        List<Exercise> exercises;
        String title, purpose;
        int recovery = by(level, 60, 75, 90);
        switch (stage.phase()) {
            case BASE -> {
                title = "Renforcement général " + (b ? "B" : "A");
                purpose = "Construire une base de force pour encaisser le volume et prévenir les blessures. Technique avant la charge.";
                exercises = level == Level.BEGINNER
                        ? (b ? List.of(x("step_up", 3, "10 par jambe"), x("single_leg_rdl", 3, "8 par jambe, sans charge"),
                        x("wall_sit", 3, "30 secondes"), x("calf_raise", 3, "10 par jambe"),
                        x("plank_shoulder_tap", 3, "20 touches"), x("bird_dog", 3, "10 par côté"))
                        : List.of(x("squat_bodyweight", 3, "15 répétitions"), x("lunge", 3, "10 par jambe"),
                        x("glute_bridge", 3, "15 répétitions"), x("calf_raise", 3, "15 répétitions, descente lente"),
                        x("push_up", 2, "8 répétitions, genoux au sol si besoin"), x("plank", 3, "30 secondes"),
                        x("side_plank", 3, "20 secondes par côté")))
                        : (b ? List.of(x("romanian_deadlift", 3, advanced ? "8 répétitions, charge lourde" : "10 répétitions"),
                        x("step_up", 3, "8 par jambe, avec haltères"), x("hip_thrust", 3, "12 répétitions"),
                        x("calf_eccentric", 3, "12 par jambe"), x("dumbbell_row", 3, "10 par bras"), x("pallof_press", 3, "10 par côté"),
                        x("copenhagen_plank", 3, "20 secondes par côté"))
                        : List.of(x("goblet_squat", advanced ? 4 : 3, advanced ? "8 répétitions, charge lourde" : "12 répétitions"),
                        x("reverse_lunge", 3, "10 par jambe, avec haltères"), x("single_leg_bridge", 3, "12 par jambe"),
                        x("calf_raise", 3, "15 répétitions, descente lente"), x("push_up", 3, "10 à 15 répétitions"),
                        x("plank", 3, "45 secondes"), x("side_plank", 3, "30 secondes par côté")));
            }
            case BUILD -> {
                title = level == Level.BEGINNER ? "Renforcement et appuis" : "Force et pliométrie " + (b ? "B" : "A");
                purpose = level == Level.BEGINNER
                        ? "Des appuis plus dynamiques pour une foulée économique : gestes rapides, réception souple."
                        : "Gagner en force et en réactivité : charge lourde, peu de répétitions, gestes rapides. Arrête une série si la technique se dégrade.";
                exercises = switch (level) {
                    case BEGINNER -> List.of(x("jump_squat", 3, "8 répétitions"), x("lunge", 3, "10 par jambe"),
                            x("single_leg_bridge", 3, "10 par jambe"), x("jump_rope", 3, "45 secondes"),
                            x("mountain_climber", 3, "30 secondes"));
                    case INTERMEDIATE -> b
                            ? List.of(x("hip_thrust", 4, "6 répétitions, charge lourde"), x("step_up", 3, "6 par jambe, charge lourde"),
                            x("lateral_hops", 3, "8 par côté"), x("calf_raise", 4, "8 répétitions, charge lourde"), x("pallof_press", 3, "10 par côté"))
                            : List.of(x("back_squat", 4, "6 répétitions lourdes"), x("bulgarian_split_squat", 3, "8 par jambe"),
                            x("romanian_deadlift", 3, "8 répétitions"), x("box_jump", 3, "6 sauts"),
                            x("mountain_climber", 3, "30 secondes"));
                    case ADVANCED -> b
                            ? List.of(x("hip_thrust", 4, "5 répétitions, charge lourde"), x("step_up", 4, "5 par jambe, charge lourde"),
                            x("bounds", 3, "20 mètres"), x("calf_raise", 4, "6 répétitions, charge lourde"), x("nordic_curl", 3, "5 répétitions"),
                            x("copenhagen_plank", 3, "25 secondes par côté"))
                            : List.of(x("back_squat", 5, "4 répétitions lourdes"), x("deadlift", 4, "5 répétitions"),
                            x("bulgarian_split_squat", 3, "6 par jambe"), x("drop_jump", 3, "5 sauts"), x("mountain_climber", 3, "40 secondes"));
                };
            }
            default -> {
                title = "Renforcement d'entretien";
                purpose = "Garder la force acquise sans fatigue : peu de séries, aucune douleur le lendemain.";
                exercises = level == Level.BEGINNER
                        ? List.of(x("squat_bodyweight", 2, "12 répétitions"), x("glute_bridge", 2, "12 répétitions"),
                        x("calf_raise", 2, "15 répétitions"), x("plank", 2, "30 secondes"), x("side_plank", 2, "20 secondes par côté"))
                        : List.of(x("goblet_squat", 2, "6 répétitions, charge modérée"), x("single_leg_bridge", 2, "10 par jambe"),
                        x("pogo_jumps", 2, "10 sauts"), x("calf_raise", 2, "12 répétitions"), x("plank", 2, "40 secondes"),
                        x("side_plank", 2, "30 secondes par côté"));
            }
        }
        List<Block> blocks = new ArrayList<>();
        blocks.add(one(plain("Échauffement : mobilité et cardio léger", Zone.Z1, 480)));
        for (Exercise e : exercises) {
            Step work = new Step(Exercises.get(e.id()).name() + ", " + e.reps(), Zone.Z3, 45, null, false, null, null, null, null, null, Zone.Z3.rpe, e.id());
            blocks.add(new Block(e.sets(), List.of(work, plain("Récupération", Zone.Z1, recovery))));
        }
        return build(date, Sport.STRENGTH, WorkoutType.STRENGTH, title, purpose, blocks);
    }

    private static Step plain(String label, Zone zone, int seconds) {
        return new Step(label, zone, seconds, null, false, null, null, null, null, null, zone.rpe);
    }

    PlannedWorkout race(Goal goal) {
        int seconds;
        RaceFormat f = goal.method();
        int level = (f.triathlon() ? athlete.triathlonLevel() : athlete.level(Sport.RUN)).ordinal();
        Integer predicted = predictedSec(goal);
        if (goal.targetSec() != null) {
            seconds = goal.targetSec();
        } else if (f.triathlon()) {
            int[] minutes = switch (f) {
                case TRI_S -> new int[]{95, 80, 68};
                case TRI_M -> new int[]{190, 160, 140};
                case TRI_L -> new int[]{390, 330, 285};
                default -> new int[]{840, 705, 600};
            };
            seconds = 60 * minutes[level];
        } else {
            seconds = predicted != null ? predicted : goal.distanceM() * new int[]{390, 330, 270}[level] / 1000;
        }
        return new PlannedWorkout(goal.date(), f.triathlon() ? Sport.TRIATHLON : Sport.RUN, WorkoutType.RACE, goal.name(),
                "C'est le jour J. Pars prudemment et garde de la marge pour la fin.",
                (int) Math.ceil(seconds / 60.0), goal.distanceM(), List.of(), goal.id());
    }

    private int css() {
        return athlete.cssSec() != null ? athlete.cssSec() : new int[]{150, 120, 100}[athlete.level(Sport.SWIM).ordinal()];
    }

    private static Block one(Step step) { return new Block(1, List.of(step)); }

    private static Step rest(int seconds) {
        return new Step("Repos au bord", Zone.Z1, seconds, null, false, null, null, null, null, null, null);
    }

    private Step swimStep(String label, Zone zone, int meters, Goal goal) {
        int[] offset = zone != Zone.RACE ? SWIM_OFFSET[zone.ordinal()] : switch (goal.method()) {
            case TRI_S -> new int[]{0, 3};
            case TRI_M -> new int[]{2, 5};
            case TRI_L -> new int[]{4, 8};
            default -> new int[]{6, 10};
        };
        Zones.Range own = athlete.zones().of(Sport.SWIM, zone);
        Integer low = own != null ? own.low() : css() + offset[0], high = own != null ? own.high() : css() + offset[1];
        boolean known = athlete.cssSec() != null || own != null;
        return new Step(label, zone, Math.round(meters * (low + high) / 200f), meters, true,
                known ? Metric.SEC_PER_100M : null, known ? low : null, known ? high : null, null, null, zone.rpe);
    }

    private Step timed(String label, Sport sport, Zone zone, int seconds, Goal goal) { return timed(label, sport, zone, seconds, goal, null); }

    /**
     * Allure de course en s/km : celle de la cible, celle du jour J, ou le milieu de la zone. Sans course récente,
     * elle est estimée selon le niveau : elle sert alors seulement à estimer la durée, sans être affichée.
     */
    private int pace(Target target, Zone zone, Goal goal) {
        if (vdot != null && target == null && zone == Zone.RACE) return runRacePace(goal);
        double v = vdot != null ? vdot : new double[]{33, 42, 52}[athlete.level(Sport.RUN).ordinal()];
        if (target != null) return Math.round(Paces.predictSec(v, target.raceM) * 1000f / target.raceM);
        if (zone == Zone.RACE) {
            if (goal.targetSec() != null && !goal.method().triathlon()) return Math.round(goal.targetSec() * 1000f / goal.distanceM());
            int m = switch (goal.method()) { case TRI_S -> 5000; case TRI_M -> 10000; case TRI_L -> 21097; case TRI_XL -> 42195; default -> goal.distanceM(); };
            return Math.round(Paces.predictSec(v, m) * 1000f / m);
        }
        double[] f = RUN_FRACTIONS[zone.ordinal()];
        return Paces.secPerKm(v, (f[0] + f[1]) / 2);
    }

    /** Effort de course en distance (400 m, 1000 m…) avec une allure précise. */
    private Step meters(String label, Zone zone, int meters, Target target, Goal goal) {
        Zones.Range own = target == null ? athlete.zones().of(Sport.RUN, zone) : null;
        int pace = own != null ? (own.low() + own.high()) / 2 : pace(target, zone, goal), seconds = meters * pace / 1000;
        boolean known = vdot != null || own != null;
        Integer[] hr = hr(zone, seconds);
        return new Step(label, zone, seconds, meters, true, known ? Metric.SEC_PER_KM : null,
                known ? (own != null ? own.low() : pace - 3) : null, known ? (own != null ? own.high() : pace + 3) : null, hr[0], hr[1], zone.rpe);
    }

    /** Fourchette de FC d'une étape : zone personnelle, sinon % de la FC max ; rien sous 2 minutes (la FC n'a pas le temps de monter). */
    private Integer[] hr(Zone zone, int seconds) {
        if (zone == Zone.RACE || seconds < 120) return new Integer[]{null, null};
        Zones.Range own = athlete.zones().hr(zone);
        if (own != null) return new Integer[]{own.low(), own.high()};
        if (athlete.maxHr() == null) return new Integer[]{null, null};
        return new Integer[]{Math.round(athlete.maxHr() * HR[zone.ordinal()][0] / 100f), Math.round(athlete.maxHr() * HR[zone.ordinal()][1] / 100f)};
    }

    private Step timed(String label, Sport sport, Zone zone, int seconds, Goal goal, Target target) {
        Metric metric = null;
        Integer low = null, high = null, distance = null;
        Zones.Range own = target == null ? athlete.zones().of(sport, zone) : null;
        if (own != null && sport == Sport.RUN) {
            metric = Metric.SEC_PER_KM;
            low = own.low();
            high = own.high();
            distance = Math.round(seconds * 2000f / (low + high));
        } else if (own != null && sport == Sport.BIKE) {
            metric = Metric.WATTS;
            low = own.low();
            high = own.high();
        } else if (own != null && sport == Sport.SWIM) {
            metric = Metric.SEC_PER_100M;
            low = own.low();
            high = own.high();
            distance = Math.round(seconds * 200f / (low + high));
        } else if (sport == Sport.RUN && vdot != null) {
            metric = Metric.SEC_PER_KM;
            if (zone == Zone.RACE || target != null) {
                int pace = pace(target, zone, goal);
                low = pace - 3;
                high = pace + 3;
            } else {
                low = Paces.secPerKm(vdot, RUN_FRACTIONS[zone.ordinal()][1]);
                high = Paces.secPerKm(vdot, RUN_FRACTIONS[zone.ordinal()][0]);
            }
            distance = Math.round(seconds * 2000f / (low + high));
        } else if (sport == Sport.BIKE && athlete.ftp() != null) {
            int[] range = zone != Zone.RACE ? BIKE_FTP[zone.ordinal()] : switch (goal.method()) {
                case TRI_S -> new int[]{92, 98};
                case TRI_M -> new int[]{85, 91};
                case TRI_L -> new int[]{75, 82};
                default -> new int[]{66, 73};
            };
            metric = Metric.WATTS;
            low = Math.round(athlete.ftp() * range[0] / 100f);
            high = Math.round(athlete.ftp() * range[1] / 100f);
        }
        Integer[] hr = hr(zone, seconds);
        return new Step(label, zone, seconds, distance, false, metric, low, high, hr[0], hr[1], zone.rpe);
    }

    private int runRacePace(Goal goal) {
        if (!goal.method().triathlon()) {
            int seconds = goal.targetSec() != null && !tooAmbitious(goal) ? goal.targetSec() : predictedSec(goal);
            return Math.round(seconds * 1000f / goal.distanceM());
        }
        // La course d'un triathlon se court moins vite qu'une course à pied seule.
        return switch (goal.method()) {
            case TRI_S -> Math.round(Paces.predictSec(vdot, 5000) / 5f * 1.05f);
            case TRI_M -> Math.round(Paces.predictSec(vdot, 10000) / 10f * 1.06f);
            case TRI_L -> Math.round(Paces.predictSec(vdot, 21097) / 21.097f * 1.09f);
            default -> Math.round(Paces.predictSec(vdot, 42195) / 42.195f * 1.13f);
        };
    }

    /** Séance écrite à la main ou par le coach, avec les cibles du profil pour chaque zone. */
    PlannedWorkout custom(LocalDate date, Sport sport, String title, String purpose, List<CustomBlock> input) {
        boolean hard = input.stream().flatMap(b -> b.steps().stream()).anyMatch(s -> s.zone() == Zone.Z4 || s.zone() == Zone.Z5);
        WorkoutType type = switch (sport) {
            case STRENGTH -> WorkoutType.STRENGTH;
            case OTHER -> WorkoutType.FIXED;
            default -> hard ? WorkoutType.QUALITY : WorkoutType.EASY;
        };
        List<Block> blocks = input.stream().map(b -> new Block(b.repeat(), b.steps().stream().map(s -> customStep(sport, s)).toList())).toList();
        return build(date, sport, type, title, purpose, blocks);
    }

    // shortcut: vitesse à vélo par zone, sans tenir compte du profil ni du terrain ; à calculer depuis les watts si besoin.
    private static final int[] BIKE_KMH = {22, 26, 30, 33, 36};

    private Step customStep(Sport sport, CustomStep s) {
        if (sport == Sport.STRENGTH || sport == Sport.OTHER) return plain(s.label(), s.zone(), s.seconds());
        if (s.meters() == null) return timed(s.label(), sport, s.zone(), s.seconds(), null);
        return switch (sport) {
            case RUN -> meters(s.label(), s.zone(), s.meters(), null, null);
            case SWIM -> swimStep(s.label(), s.zone(), s.meters(), null);
            default -> {
                Step t = timed(s.label(), sport, s.zone(), Math.round(s.meters() * 3.6f / BIKE_KMH[s.zone().ordinal()]), null);
                yield new Step(t.label(), t.zone(), t.durationSec(), s.meters(), true, t.metric(), t.low(), t.high(), t.hrLow(), t.hrHigh(), t.rpe());
            }
        };
    }

    /** Zones calculées depuis les repères du profil (null quand le repère manque), pour les montrer à côté des zones personnelles. */
    static Zones computed(Athlete athlete) {
        WorkoutFactory f = new WorkoutFactory(athlete);
        List<Zones.Range> run = f.vdot == null ? null : java.util.Arrays.stream(RUN_FRACTIONS)
                .map(r -> new Zones.Range(Paces.secPerKm(f.vdot, r[1]), Paces.secPerKm(f.vdot, r[0]))).toList();
        List<Zones.Range> bike = athlete.ftp() == null ? null : java.util.Arrays.stream(BIKE_FTP)
                .map(r -> new Zones.Range(Math.round(athlete.ftp() * r[0] / 100f), Math.round(athlete.ftp() * r[1] / 100f))).toList();
        List<Zones.Range> swim = athlete.cssSec() == null ? null : java.util.Arrays.stream(SWIM_OFFSET)
                .map(r -> new Zones.Range(athlete.cssSec() + r[0], athlete.cssSec() + r[1])).toList();
        List<Zones.Range> hr = athlete.maxHr() == null ? null : java.util.Arrays.stream(HR)
                .map(r -> new Zones.Range(Math.round(athlete.maxHr() * r[0] / 100f), Math.round(athlete.maxHr() * r[1] / 100f))).toList();
        return new Zones(run, bike, swim, hr);
    }

    private static PlannedWorkout build(LocalDate date, Sport sport, WorkoutType type, String title, String purpose, List<Block> blocks) {
        int seconds = blocks.stream().mapToInt(Block::totalSec).sum();
        int meters = blocks.stream().mapToInt(Block::totalM).sum();
        return new PlannedWorkout(date, sport, type, title, purpose, Math.round(seconds / 60f), meters == 0 ? null : (Integer) meters, blocks, null);
    }
}
