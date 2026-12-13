package fr.ttrainer.engine;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Construit le contenu détaillé des séances à partir d'une durée cible et des repères de l'athlète. */
final class WorkoutFactory {
    private record Template(String title, String purpose, Zone zone, int onSec, int offSec, int maxReps) {}

    private static final Template HILLS = new Template("Côtes courtes", "Renforcer la foulée et la puissance sans trop de fatigue.", Zone.Z5, 45, 90, 10);
    private static final Template FARTLEK = new Template("Fartlek 1 min / 1 min", "Retrouver du rythme en restant relâché.", Zone.Z4, 60, 60, 12);
    private static final Template TEMPO = new Template("Tempo", "Tenir une allure soutenue mais contrôlée.", Zone.Z3, 600, 120, 4);
    private static final Template VO2 = new Template("Intervalles longs", "Développer la puissance aérobie.", Zone.Z5, 180, 120, 6);
    private static final Template SHORT_VO2 = new Template("Intervalles courts", "Travailler la vitesse et l'économie de course.", Zone.Z5, 60, 60, 14);
    private static final Template THRESHOLD = new Template("Seuil", "Repousser l'allure que tu peux tenir longtemps.", Zone.Z4, 480, 120, 4);
    private static final Template BIKE_FORCE = new Template("Force à basse cadence", "Gagner en force : gros braquet, 50 à 60 tours/min.", Zone.Z3, 300, 180, 7);
    private static final Template BIKE_TEMPO = new Template("Tempo vélo", "Tenir une puissance soutenue et régulière.", Zone.Z3, 720, 240, 4);
    private static final Template BIKE_THRESHOLD = new Template("Seuil vélo", "Élever la puissance que tu tiens dans la durée.", Zone.Z4, 480, 240, 5);
    private static final Template BIKE_VO2 = new Template("Puissance aérobie vélo", "Développer la puissance maximale aérobie.", Zone.Z5, 180, 180, 7);

    private static final double[][] RUN_FRACTIONS = {{.59, .65}, {.65, .74}, {.78, .84}, {.86, .90}, {.96, 1.0}};
    private static final int[][] BIKE_FTP = {{45, 55}, {56, 75}, {76, 90}, {93, 103}, {106, 118}};
    private static final int[][] SWIM_OFFSET = {{12, 20}, {6, 12}, {3, 6}, {0, 2}, {-5, -2}};
    private static final int[][] HR = {{60, 68}, {68, 78}, {78, 86}, {86, 92}, {92, 98}};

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

    PlannedWorkout easy(LocalDate date, Sport sport, int minutes, boolean strides, Goal goal) {
        List<Block> blocks = new ArrayList<>();
        boolean fast = strides && sport == Sport.RUN && minutes >= 25;
        String title = sport == Sport.BIKE ? "Vélo souple" : fast ? "Footing et lignes droites" : "Footing facile";
        if (fast) {
            blocks.add(one(timed("Footing facile", sport, Zone.Z2, (minutes - 8) * 60, goal)));
            blocks.add(new Block(6, List.of(timed("Ligne droite, vite mais relâché", sport, Zone.Z5, 20, goal),
                    timed("Trot", sport, Zone.Z1, 60, goal))));
        } else {
            blocks.add(one(timed(title, sport, Zone.Z2, minutes * 60, goal)));
        }
        return build(date, sport, WorkoutType.EASY, title, "Construire l'endurance : tu dois pouvoir parler sans être essoufflé.", blocks);
    }

    PlannedWorkout longSession(LocalDate date, Sport sport, int minutes, boolean racePace, Goal goal) {
        List<Block> blocks = new ArrayList<>();
        boolean withPace = racePace && minutes >= 75;
        if (withPace) {
            int on = minutes >= 120 ? 1200 : 900, off = 300;
            int reps = Math.max(1, (int) (minutes * 60 * .45 / (on + off)));
            blocks.add(one(timed("Endurance", sport, Zone.Z2, minutes * 60 - 600 - reps * (on + off), goal)));
            blocks.add(new Block(reps, List.of(timed("Allure course", sport, Zone.RACE, on, goal),
                    timed("Facile", sport, Zone.Z2, off, goal))));
            blocks.add(one(timed("Retour au calme", sport, Zone.Z1, 600, goal)));
        } else {
            blocks.add(one(timed("Endurance", sport, Zone.Z2, minutes * 60, goal)));
        }
        String name = sport == Sport.BIKE ? "Sortie longue vélo" : "Sortie longue";
        return build(date, sport, WorkoutType.LONG, withPace ? name + " avec allure course" : name,
                withPace ? "Apprendre à tenir l'allure de course avec de la fatigue. Teste ton ravitaillement."
                        : "Développer l'endurance de fond. Pars doucement et bois régulièrement.", blocks);
    }

    PlannedWorkout brick(LocalDate date, int minutes, Goal goal) {
        return build(date, Sport.RUN, WorkoutType.BRICK, "Course enchaînée après le vélo",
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

    PlannedWorkout quality(LocalDate date, Sport sport, int minutes, Phase phase, int rotation, Goal goal) {
        List<Template> options = sport == Sport.BIKE ? bikeTemplates(phase) : runTemplates(phase, goal.method());
        Template t = options.get(Math.floorMod(rotation, options.size()));
        int warm = 900, cool = 600, available = Math.max(600, minutes * 60 - warm - cool);
        int on = t.onSec, off = t.offSec;
        if (available < 2 * (on + off)) {
            double scale = available / (2.0 * (on + off));
            on = Math.max(30, (int) (on * scale / 30) * 30);
            off = Math.max(30, (int) (off * scale / 30) * 30);
        }
        int reps = Math.clamp(available / (on + off), 2, t.maxReps);
        // Ce que les répétitions ne remplissent pas revient à l'échauffement, en endurance.
        int spare = Math.clamp(available - reps * (on + off), 0, 1200) / 60 * 60;
        String recovery = sport == Sport.BIKE ? "Pédalage souple" : "Trot de récupération";
        String effort = t.zone == Zone.RACE ? "Allure course" : t == HILLS ? "Montée dynamique" : "Effort";
        return build(date, sport, WorkoutType.QUALITY, t.title, t.purpose, List.of(
                one(timed("Échauffement progressif", sport, Zone.Z2, warm + spare, goal)),
                new Block(reps, List.of(timed(effort, sport, t.zone, on, goal), timed(recovery, sport, Zone.Z1, off, goal))),
                one(timed("Retour au calme", sport, Zone.Z1, cool, goal))));
    }

    private static List<Template> bikeTemplates(Phase phase) {
        return switch (phase) {
            case BUILD -> List.of(BIKE_THRESHOLD, BIKE_VO2);
            case SPECIFIC, TAPER, RACE -> List.of(
                    new Template("Allure course vélo", "Mémoriser la puissance du jour J.", Zone.RACE, 900, 300, 4), BIKE_THRESHOLD);
            default -> List.of(BIKE_TEMPO, BIKE_FORCE);
        };
    }

    private static List<Template> runTemplates(Phase phase, RaceFormat format) {
        boolean shortRace = format == RaceFormat.RUN_5K || format == RaceFormat.RUN_10K || format == RaceFormat.TRI_S;
        return switch (phase) {
            case BUILD -> shortRace ? List.of(VO2, THRESHOLD, SHORT_VO2) : List.of(THRESHOLD, VO2, TEMPO);
            case SPECIFIC, TAPER, RACE -> {
                int on = switch (format) {
                    case RUN_5K -> 180;
                    case RUN_10K, TRI_S -> 360;
                    case HALF_MARATHON, TRI_M -> 600;
                    default -> 900;
                };
                yield List.of(new Template("Allure course", "Mémoriser l'allure du jour J.", Zone.RACE, on, shortRace ? 120 : 180, 6),
                        shortRace ? VO2 : THRESHOLD);
            }
            default -> List.of(FARTLEK, HILLS, TEMPO);
        };
    }

    enum SwimKind { TECHNIQUE, QUALITY, ENDURANCE }

    PlannedWorkout swim(LocalDate date, int minutes, SwimKind kind, Phase phase, Goal goal) {
        int total = Math.max(8, (int) Math.round(minutes * 60.0 / (css() + 14))) * 100; // 14 s : marge pour les repos
        int warm = total >= 1500 ? 300 : 200, cool = total >= 1500 ? 200 : 100;
        int main = total - warm - cool;
        List<Block> blocks = new ArrayList<>();
        blocks.add(one(swimStep("Échauffement varié", Zone.Z1, warm, goal)));
        String title, purpose;
        switch (kind) {
            case QUALITY -> {
                boolean race = phase == Phase.SPECIFIC || phase == Phase.TAPER || phase == Phase.RACE;
                int length = race ? 200 : 100;
                blocks.add(new Block(4, List.of(swimStep("Éducatifs au choix", Zone.Z2, 50, goal), rest(15))));
                blocks.add(new Block(Math.clamp((main - 200) / length, 1, 20), List.of(
                        swimStep(race ? "Allure course" : "Effort au seuil", race ? Zone.RACE : Zone.Z4, length, goal), rest(20))));
                title = race ? "Natation allure course" : "Natation au seuil";
                purpose = race ? "Trouver un rythme régulier pour le jour J." : "Élever ta vitesse soutenable.";
            }
            case ENDURANCE -> {
                int reps = Math.max(2, main / 400);
                blocks.add(new Block(reps, List.of(swimStep("Nage continue", Zone.Z2, main / reps / 50 * 50, goal), rest(30))));
                title = "Endurance en natation";
                purpose = "Nager longtemps avec une technique stable.";
            }
            default -> {
                int drills = Math.clamp(main / 250 * 2, 4, 12);
                blocks.add(new Block(drills, List.of(swimStep("Éducatif : rattrapé, poings fermés ou battements", Zone.Z2, 50, goal), rest(15))));
                blocks.add(new Block(Math.max(2, (main - drills * 50) / 100), List.of(swimStep("Nage complète, ample", Zone.Z2, 100, goal), rest(15))));
                title = "Technique en natation";
                purpose = "Améliorer la position et les appuis : nager mieux avant de nager plus fort.";
            }
        }
        blocks.add(one(swimStep("Souple", Zone.Z1, cool, goal)));
        return build(date, Sport.SWIM, kind == SwimKind.QUALITY ? WorkoutType.QUALITY : WorkoutType.TECHNIQUE, title, purpose, blocks);
    }

    PlannedWorkout race(Goal goal) {
        int seconds;
        RaceFormat f = goal.method();
        int level = athlete.level().ordinal();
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
        return athlete.cssSec() != null ? athlete.cssSec() : new int[]{150, 120, 100}[athlete.level().ordinal()];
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
        Integer low = css() + offset[0], high = css() + offset[1];
        boolean known = athlete.cssSec() != null;
        return new Step(label, zone, Math.round(meters * (low + high) / 200f), meters, true,
                known ? Metric.SEC_PER_100M : null, known ? low : null, known ? high : null, null, null, zone.rpe);
    }

    private Step timed(String label, Sport sport, Zone zone, int seconds, Goal goal) {
        Metric metric = null;
        Integer low = null, high = null, distance = null;
        if (sport == Sport.RUN && vdot != null) {
            metric = Metric.SEC_PER_KM;
            if (zone == Zone.RACE) {
                int pace = runRacePace(goal);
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
        Integer hrLow = null, hrHigh = null;
        // Sur un effort de moins de 2 minutes, la fréquence cardiaque n'a pas le temps de monter.
        if (athlete.maxHr() != null && zone != Zone.RACE && seconds >= 120) {
            hrLow = Math.round(athlete.maxHr() * HR[zone.ordinal()][0] / 100f);
            hrHigh = Math.round(athlete.maxHr() * HR[zone.ordinal()][1] / 100f);
        }
        return new Step(label, zone, seconds, distance, false, metric, low, high, hrLow, hrHigh, zone.rpe);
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

    private static PlannedWorkout build(LocalDate date, Sport sport, WorkoutType type, String title, String purpose, List<Block> blocks) {
        int seconds = blocks.stream().mapToInt(Block::totalSec).sum();
        int meters = blocks.stream().mapToInt(Block::totalM).sum();
        return new PlannedWorkout(date, sport, type, title, purpose, Math.round(seconds / 60f), meters == 0 ? null : (Integer) meters, blocks, null);
    }
}
