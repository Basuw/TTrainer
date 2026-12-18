package fr.ttrainer.coach;

import fr.ttrainer.common.ApiException;
import fr.ttrainer.engine.Sport;
import fr.ttrainer.engine.Zone;
import fr.ttrainer.plan.Dto.NewWorkout;
import fr.ttrainer.plan.Dto.StepInput;
import fr.ttrainer.plan.Dto.WorkoutDto;
import fr.ttrainer.plan.Dto.WorkoutPatch;
import fr.ttrainer.plan.PlanService;
import fr.ttrainer.plan.Workout;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Ce que le coach peut faire sur le plan. Chaque appel passe par les mêmes vérifications que l'interface,
 * plus deux garde-fous : pas plus de 8 semaines à l'avance, et 15 changements au plus par message.
 */
class CoachTools implements CoachModel.Tools {
    static final int MAX_CHANGES = 15;
    static final int HORIZON_DAYS = 56;
    static final int PAST_DAYS = 30;

    /** Un changement fait sur le plan, montré à l'utilisateur sous la réponse. */
    record Action(String type, Long workoutId, LocalDate date, String title) {}

    private static final Map<String, Object> STEPS = Map.of(
            "type", "array",
            "description", "Les étapes dans l'ordre (échauffement, corps de séance, retour au calme). Pour des fractions, écris chaque répétition et chaque récupération. 40 étapes au maximum.",
            "items", Map.of("type", "object", "properties", Map.of(
                    "label", Map.of("type", "string", "description", "Ce qu'il faut faire, en français, ex. « Échauffement progressif »."),
                    "minutes", Map.of("type", "integer", "minimum", 1, "maximum", 300),
                    "zone", Map.of("type", "string", "enum", List.of("Z1", "Z2", "Z3", "Z4", "Z5"))),
                    "required", List.of("label", "minutes", "zone")));
    private static final Map<String, Object> SPORT = Map.of("type", "string", "enum", List.of("RUN", "BIKE", "SWIM", "STRENGTH", "OTHER"),
            "description", "OTHER : un autre sport, le titre dit lequel.");
    private static final Map<String, Object> DATE = Map.of("type", "string", "description", "Date au format AAAA-MM-JJ.");
    private static final Map<String, Object> ID = Map.of("type", "integer", "description", "L'identifiant # de la séance, lu dans le contexte.");

    static final List<CoachModel.Tool> SPECS = List.of(
            new CoachModel.Tool("list_workouts",
                    "Liste les séances entre deux dates (identifiant, sport, durée, statut, ressenti). Le contexte donne déjà les 2 semaines passées et les 4 à venir.",
                    Map.of("properties", Map.of("from", DATE, "to", DATE), "required", List.of("from", "to"))),
            new CoachModel.Tool("move_workout", "Déplace une séance à faire à une autre date.",
                    Map.of("properties", Map.of("id", ID, "date", DATE), "required", List.of("id", "date"))),
            new CoachModel.Tool("add_workout",
                    "Ajoute une séance (y compris renforcement ou autre sport). Les allures, watts et fréquences cardiaques sont calculés depuis le profil pour chaque zone. "
                            + "Avec done=true, enregistre une séance déjà faite (aujourd'hui ou dans les " + PAST_DAYS + " derniers jours), "
                            + "avec l'effort ressenti si l'athlète le donne : elle compte pour sa forme.",
                    Map.of("properties", Map.of("date", DATE, "sport", SPORT, "title", Map.of("type", "string"),
                                    "purpose", Map.of("type", "string", "description", "Pourquoi cette séance, en une ou deux phrases."), "steps", STEPS,
                                    "done", Map.of("type", "boolean", "description", "Séance déjà faite par l'athlète."),
                                    "rpe", Map.of("type", "integer", "minimum", 1, "maximum", 10, "description", "Effort ressenti d'une séance faite, de 1 à 10.")),
                            "required", List.of("date", "sport", "title", "purpose", "steps"))),
            new CoachModel.Tool("update_workout", "Réécrit une séance à faire : titre, objectif et étapes. La date reste la même.",
                    Map.of("properties", Map.of("id", ID, "sport", SPORT, "title", Map.of("type", "string"),
                                    "purpose", Map.of("type", "string"), "steps", STEPS),
                            "required", List.of("id", "sport", "title", "purpose", "steps"))),
            new CoachModel.Tool("remove_workout",
                    "Retire une séance à faire. Une séance du plan est marquée « pas faite » ; une séance ajoutée est supprimée.",
                    Map.of("properties", Map.of("id", ID), "required", List.of("id"))));

    private final PlanService plans;
    private final long userId;
    private final LocalDate today;
    private final int horizon;
    final List<Action> actions = new ArrayList<>();

    CoachTools(PlanService plans, long userId, LocalDate today) { this(plans, userId, today, HORIZON_DAYS); }

    /** @param horizon jours à venir que le coach peut modifier */
    CoachTools(PlanService plans, long userId, LocalDate today, int horizon) {
        this.plans = plans;
        this.userId = userId;
        this.today = today;
        this.horizon = horizon;
    }

    @Override
    public String call(String name, Map<String, Object> in) throws CoachModel.ToolError {
        if (!"list_workouts".equals(name) && actions.size() >= MAX_CHANGES) {
            throw new CoachModel.ToolError("Limite de " + MAX_CHANGES + " changements par message atteinte. Résume ce qui a été fait.");
        }
        try {
            return switch (name) {
                case "list_workouts" -> {
                    LocalDate from = date(in, "from"), to = date(in, "to");
                    if (to.isBefore(from) || to.isAfter(from.plusDays(120))) throw new CoachModel.ToolError("Choisis une période de 120 jours au plus.");
                    StringBuilder out = new StringBuilder();
                    for (WorkoutDto w : plans.workouts(userId)) {
                        if (!w.date().isBefore(from) && !w.date().isAfter(to)) out.append(CoachContext.line(w)).append('\n');
                    }
                    yield out.isEmpty() ? "Aucune séance sur cette période." : out.toString();
                }
                case "move_workout" -> {
                    LocalDate date = future(date(in, "date"));
                    WorkoutDto w = plans.patch(userId, id(in), new WorkoutPatch(null, date));
                    yield done("MOVE", w);
                }
                case "add_workout" -> {
                    if (!Boolean.TRUE.equals(in.get("done"))) yield done("ADD", plans.addWorkout(userId, workout(in, future(date(in, "date"))), Workout.Origin.COACH));
                    LocalDate date = date(in, "date");
                    if (date.isAfter(today) || date.isBefore(today.minusDays(PAST_DAYS))) {
                        throw new CoachModel.ToolError("Une séance faite date d'aujourd'hui (" + today + ") ou des " + PAST_DAYS + " derniers jours.");
                    }
                    NewWorkout w = workout(in, date);
                    WorkoutDto added = plans.addWorkout(userId, new NewWorkout(date, w.sport(), w.title(), w.purpose(), w.steps(), true, null, null),
                            Workout.Origin.COACH);
                    if (in.get("rpe") instanceof Number rpe) {
                        added = plans.patch(userId, added.id(), new WorkoutPatch(null, null, rpe.intValue(), null, null, null, null));
                    }
                    yield done("ADD", added);
                }
                case "update_workout" -> done("UPDATE", plans.replaceWorkout(userId, id(in), workout(in, null), Workout.Origin.COACH));
                case "remove_workout" -> {
                    long id = id(in);
                    WorkoutDto before = plans.workouts(userId).stream().filter(w -> w.id() == id).findFirst()
                            .orElseThrow(() -> new CoachModel.ToolError("La séance #" + id + " n'existe pas."));
                    plans.removeWorkout(userId, id);
                    actions.add(new Action("REMOVE", id, before.date(), before.title()));
                    yield "Séance #" + id + " retirée.";
                }
                default -> throw new CoachModel.ToolError("Outil inconnu : " + name);
            };
        } catch (ApiException e) {
            throw new CoachModel.ToolError(e.getMessage()); // le modèle lit l'erreur et corrige sa demande
        }
    }

    private String done(String type, WorkoutDto w) {
        actions.add(new Action(type, w.id(), w.date(), w.title()));
        return "Fait : " + CoachContext.line(w);
    }

    private LocalDate future(LocalDate date) throws CoachModel.ToolError {
        if (date.isBefore(today) || date.isAfter(today.plusDays(horizon))) {
            throw new CoachModel.ToolError("Choisis une date entre aujourd'hui (" + today + ") et dans " + horizon + " jours.");
        }
        return date;
    }

    private static NewWorkout workout(Map<String, Object> in, LocalDate date) throws CoachModel.ToolError {
        Sport sport;
        try {
            sport = Sport.valueOf(text(in, "sport"));
        } catch (IllegalArgumentException e) {
            throw new CoachModel.ToolError("Sport inconnu : RUN, BIKE, SWIM, STRENGTH ou OTHER.");
        }
        List<StepInput> steps = new ArrayList<>();
        if (!(in.get("steps") instanceof List<?> list) || list.isEmpty()) throw new CoachModel.ToolError("Donne au moins une étape.");
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> step)) throw new CoachModel.ToolError("Chaque étape est un objet {label, minutes, zone}.");
            Zone zone;
            try {
                zone = Zone.valueOf(String.valueOf(step.get("zone")));
            } catch (IllegalArgumentException e) {
                throw new CoachModel.ToolError("Zone inconnue : Z1 à Z5.");
            }
            if (!(step.get("minutes") instanceof Number minutes)) throw new CoachModel.ToolError("Chaque étape a une durée en minutes.");
            steps.add(new StepInput(step.get("label") == null ? null : String.valueOf(step.get("label")), minutes.intValue(), zone));
        }
        return new NewWorkout(date, sport, text(in, "title"), in.get("purpose") == null ? null : String.valueOf(in.get("purpose")), steps);
    }

    private static long id(Map<String, Object> in) throws CoachModel.ToolError {
        if (in.get("id") instanceof Number n) return n.longValue();
        throw new CoachModel.ToolError("Donne l'identifiant de la séance.");
    }

    private static String text(Map<String, Object> in, String key) throws CoachModel.ToolError {
        Object value = in.get(key);
        if (value == null || String.valueOf(value).isBlank()) throw new CoachModel.ToolError("Le champ « " + key + " » manque.");
        return String.valueOf(value);
    }

    private static LocalDate date(Map<String, Object> in, String key) throws CoachModel.ToolError {
        try {
            return LocalDate.parse(text(in, key));
        } catch (DateTimeParseException e) {
            throw new CoachModel.ToolError("Date invalide pour « " + key + " » : utilise AAAA-MM-JJ.");
        }
    }
}
