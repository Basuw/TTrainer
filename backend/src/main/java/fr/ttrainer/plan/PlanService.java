package fr.ttrainer.plan;

import fr.ttrainer.account.Access;
import fr.ttrainer.activity.ActivityService;
import fr.ttrainer.engine.Adjust;
import fr.ttrainer.engine.Form;
import fr.ttrainer.plan.Dto.HealthDto;
import fr.ttrainer.plan.Dto.PainDto;
import fr.ttrainer.plan.Dto.ReviewResult;
import fr.ttrainer.plan.Dto.WeekReviewDto;
import fr.ttrainer.account.UserRepository;
import fr.ttrainer.common.ApiException;
import fr.ttrainer.engine.Athlete;
import fr.ttrainer.engine.CustomBlock;
import fr.ttrainer.engine.CustomStep;
import fr.ttrainer.engine.Zones;
import fr.ttrainer.engine.Exercises;
import fr.ttrainer.engine.Feasibility;
import fr.ttrainer.progress.ProgressService;
import fr.ttrainer.engine.Level;
import fr.ttrainer.engine.Zone;
import fr.ttrainer.plan.Dto.NewWorkout;
import fr.ttrainer.plan.Dto.StepInput;
import fr.ttrainer.engine.FixedActivity;
import fr.ttrainer.engine.Sport;
import fr.ttrainer.engine.Goal;
import fr.ttrainer.engine.Paces;
import fr.ttrainer.engine.Plan;
import fr.ttrainer.engine.PlanEngine;
import fr.ttrainer.engine.PlannedWorkout;
import fr.ttrainer.engine.RaceFormat;
import fr.ttrainer.engine.WorkoutType;
import fr.ttrainer.plan.Dto.PlanDto;
import fr.ttrainer.plan.Dto.ProfileCheck;
import fr.ttrainer.plan.Dto.ProfileDto;
import fr.ttrainer.plan.Dto.RaceDto;
import fr.ttrainer.plan.Dto.WorkoutDto;
import fr.ttrainer.plan.Dto.WorkoutPatch;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@Transactional
public class PlanService {
    private static final int MAX_RACES = 30;

    private final UserRepository users;
    private final ProfileRepository profiles;
    private final RaceRepository races;
    private final WorkoutRepository workouts;
    private final ProgressService progress;
    private final Clock clock;
    private final Access access;
    private final WeekReviewRepository reviews;
    private final ActivityService activities;

    PlanService(UserRepository users, ProfileRepository profiles, RaceRepository races, WorkoutRepository workouts,
                ProgressService progress, Clock clock, Access access, WeekReviewRepository reviews, ActivityService activities) {
        this.reviews = reviews;
        this.activities = activities;
        this.access = access;
        this.progress = progress;
        this.users = users;
        this.profiles = profiles;
        this.races = races;
        this.workouts = workouts;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Optional<ProfileDto> profile(long userId) { return profiles.findById(userId).map(ProfileDto::of); }

    @Transactional(readOnly = true)
    public List<RaceDto> races(long userId) { return races.findByUserIdOrderByDate(userId).stream().map(RaceDto::of).toList(); }

    @Transactional(readOnly = true)
    public List<WorkoutDto> workouts(long userId) {
        return workouts.findByUserIdOrderByDateAscIdAsc(userId).stream().map(WorkoutDto::of).toList();
    }

    ProfileDto saveProfile(long userId, ProfileDto dto) {
        lock(userId);
        if (dto.maxWeeklyMinutes() < dto.weeklyMinutes()) throw ApiException.invalid("Le temps maximum doit être au moins égal au volume actuel.");
        if (!dto.days().contains(dto.longDay())) throw ApiException.invalid("Le jour de la séance longue doit faire partie de tes jours d'entraînement.");
        if ((dto.refDistanceM() == null) != (dto.refTimeSec() == null)) throw ApiException.invalid("Indique la distance et le temps de ta course de référence.");
        if (dto.refDistanceM() != null) {
            double vdot = Paces.vdot(dto.refDistanceM(), dto.refTimeSec());
            if (!(vdot >= 15 && vdot <= 90)) throw ApiException.invalid("Ce temps de référence semble faux pour cette distance. Vérifie-le.");
        }
        Map<Sport, Integer> sessions = dto.sessions() == null ? Map.of() : dto.sessions();
        List<FixedActivity> fixed = dto.fixedActivities() == null ? List.of() : dto.fixedActivities();
        validate(sessions, fixed);
        Map<Sport, Level> levels = dto.levels() == null ? Map.of() : dto.levels();
        if (levels.keySet().stream().anyMatch(s -> s == null || !DISCIPLINES.contains(s)) || levels.values().stream().anyMatch(java.util.Objects::isNull)) {
            throw ApiException.invalid("Choisis un niveau pour chaque sport.");
        }
        ProfileCheck check = checkProfile(userId, dto);
        if (check.minimumWeekMinutes() > dto.maxWeeklyMinutes() && !access.admin(userId)) {
            throw ApiException.invalid("Tes séances demandent au moins " + hours(check.minimumWeekMinutes()) + " par semaine, plus que ton maximum de "
                    + hours(dto.maxWeeklyMinutes()) + ". Augmente ton temps maximum ou demande moins de séances.");
        }
        Profile p = profiles.findById(userId).orElseGet(Profile::new);
        // Un nouveau volume déclaré redéfinit le point de départ de la progression.
        if (p.userId == null || p.weeklyMinutes != dto.weeklyMinutes()) p.planStart = today();
        p.userId = userId;
        p.level = dto.level();
        p.weeklyMinutes = dto.weeklyMinutes();
        p.maxWeeklyMinutes = dto.maxWeeklyMinutes();
        p.days = dto.days().stream().sorted().map(Enum::name).collect(Collectors.joining(","));
        p.longDay = dto.longDay();
        p.refDistanceM = dto.refDistanceM();
        p.refTimeSec = dto.refTimeSec();
        p.ftp = dto.ftp();
        p.cssSec = dto.cssSec();
        p.maxHr = dto.maxHr();
        p.sessions = sessions;
        p.fixedActivities = fixed;
        p.levels = levels;
        profiles.saveAndFlush(p);
        regenerate(userId);
        return ProfileDto.of(p);
    }

    /** Temps minimum par semaine pour les séances voulues, selon la course principale (ou le sport suggéré par les séances). */
    @Transactional(readOnly = true)
    public ProfileCheck checkProfile(long userId, ProfileDto dto) {
        Athlete a = new Athlete(dto.level(), dto.weeklyMinutes(), dto.maxWeeklyMinutes(), dto.days(), dto.longDay(), dto.refDistanceM(), dto.refTimeSec(),
                dto.ftp(), dto.cssSec(), dto.maxHr(), dto.sessions() == null ? Map.of() : dto.sessions(),
                dto.fixedActivities() == null ? List.of() : dto.fixedActivities(), dto.levels() == null ? Map.of() : dto.levels());
        List<Race> upcoming = races.findByUserIdOrderByDate(userId).stream().filter(r -> !r.date.isBefore(today())).toList();
        RaceFormat format = upcoming.stream().filter(r -> r.priority == fr.ttrainer.engine.Priority.A).findFirst().or(() -> upcoming.stream().findFirst())
                .map(r -> goal(r).method())
                .orElse(a.sessions().getOrDefault(Sport.SWIM, 0) > 0 && a.sessions().getOrDefault(Sport.BIKE, 0) > 0 ? RaceFormat.TRI_M : RaceFormat.RUN_10K);
        return new ProfileCheck(PlanEngine.minimumWeek(a, format), format);
    }

    /** Ce temps est-il à ta portée ? D'après ton niveau, le temps de préparation et ton temps d'entraînement. */
    @Transactional(readOnly = true)
    public Feasibility.Check checkRace(long userId, RaceDto dto) {
        Profile p = profiles.findById(userId).orElseThrow(() -> ApiException.invalid("Remplis d'abord ton profil."));
        if (dto.format() == RaceFormat.RUN_OTHER && dto.customDistanceM() == null) throw ApiException.invalid("Indique une distance entre 3 et 50 km.");
        return Feasibility.of(athlete(p), vdot(userId, p), new Goal(0, dto.name(), dto.date(), dto.format(), dto.customDistanceM(), dto.priority(), dto.targetSec()), today());
    }

    /** Meilleur niveau en course à pied : la course de référence du profil ou un résultat des 12 derniers mois. */
    private Double vdot(long userId, Profile p) {
        Double ref = p.refDistanceM != null && p.refTimeSec != null ? (Double) Paces.vdot(p.refDistanceM, p.refTimeSec) : null;
        ProgressService.Level level = progress.progress(userId).level();
        Double recent = level == null ? null : level.vdot();
        return ref == null ? recent : recent == null ? ref : Math.max(ref, recent);
    }

    private static Goal goal(Race r) { return new Goal(r.id, r.name, r.date, r.format, r.customDistanceM, r.priority, r.targetSec); }

    private static String hours(int minutes) { return minutes / 60 + " h" + (minutes % 60 == 0 ? "" : String.format(" %02d", minutes % 60)); }

    private static final Set<Sport> DISCIPLINES = EnumSet.of(Sport.RUN, Sport.BIKE, Sport.SWIM, Sport.STRENGTH);

    private static void validate(Map<Sport, Integer> sessions, List<FixedActivity> fixed) {
        sessions.forEach((sport, n) -> {
            if (sport == null || !DISCIPLINES.contains(sport) || n == null || n < 0 || n > 10) {
                throw ApiException.invalid("Choisis entre 0 et 10 séances par semaine pour chaque discipline.");
            }
        });
        if (fixed.size() > 14) throw ApiException.invalid("Tu peux indiquer 14 activités fixes au maximum.");
        Set<String> seen = new HashSet<>();
        for (FixedActivity a : fixed) {
            if (a == null || a.day() == null || a.sport() == null || a.intensity() == null || a.sport() == Sport.TRIATHLON) {
                throw ApiException.invalid("Une activité fixe est incomplète : choisis le jour, le sport et l'intensité.");
            }
            if (a.minutes() < 10 || a.minutes() > 480) throw ApiException.invalid("Une activité fixe doit durer entre 10 minutes et 8 heures.");
            if (a.label() != null && a.label().length() > 60) throw ApiException.invalid("Le nom d'une activité fixe est trop long (60 caractères maximum).");
            if (a.sport() == Sport.OTHER && (a.label() == null || a.label().isBlank())) throw ApiException.invalid("Donne un nom à ton autre sport, par exemple « Foot ».");
            if (!seen.add(a.day() + "" + a.sport())) throw ApiException.invalid("Tu as deux activités fixes du même sport le même jour.");
        }
    }

    RaceDto createRace(long userId, RaceDto dto) {
        lock(userId);
        Profile profile = profiles.findById(userId).orElseThrow(() -> ApiException.invalid("Remplis d'abord ton profil."));
        List<Race> existing = races.findByUserIdOrderByDate(userId);
        List<Race> upcoming = existing.stream().filter(r -> !r.date.isBefore(today())).toList();
        if (upcoming.size() >= MAX_RACES) throw ApiException.invalid("Tu as atteint la limite de " + MAX_RACES + " courses à venir.");
        if (upcoming.isEmpty()) profile.planStart = today(); // nouvelle préparation
        Race race = new Race();
        race.userId = userId;
        return store(race, dto, existing);
    }

    RaceDto updateRace(long userId, long id, RaceDto dto) {
        lock(userId);
        return store(upcomingRace(userId, id), dto, races.findByUserIdOrderByDate(userId));
    }

    void deleteRace(long userId, long id) {
        lock(userId);
        Race race = upcomingRace(userId, id);
        // Une séance « course » déjà cochée aujourd'hui n'a plus de sens sans sa course.
        workouts.findByUserIdOrderByDateAscIdAsc(userId).stream().filter(w -> race.id.equals(w.raceId)).forEach(workouts::delete);
        workouts.flush();
        races.delete(race);
        races.flush();
        regenerate(userId);
    }

    @Transactional(readOnly = true)
    public PlanDto plan(long userId) {
        Optional<Profile> profile = profiles.findById(userId);
        Plan plan = profile.map(p -> compute(userId, p)).orElseGet(() -> new Plan(List.of(), List.of(), List.of()));
        Map<Long, Feasibility.Check> feasibility = new java.util.HashMap<>();
        profile.ifPresent(p -> {
            List<Race> upcoming = races.findByUserIdOrderByDate(userId).stream().filter(r -> !r.date.isBefore(today())).toList();
            if (upcoming.isEmpty()) return;
            Athlete a = athlete(p);
            Double vdot = vdot(userId, p);
            upcoming.forEach(r -> feasibility.put(r.id, Feasibility.of(a, vdot, goal(r), today())));
        });
        List<Workout> all = workouts.findByUserIdOrderByDateAscIdAsc(userId);
        HealthDto health = profile.map(p -> health(userId, p.maxHr, all)).orElse(null);
        Map<Long, String> advice = new java.util.HashMap<>();
        if (health != null) {
            all.stream().filter(w -> w.date.equals(today()) && w.status == Workout.Status.PLANNED).forEach(w -> {
                String text = health.form().advice(w.type, health.pain(), health.painArea());
                if (text != null) advice.put(w.id, text);
            });
        }
        return new PlanDto(today(), plan.weeks(), plan.warnings(), races(userId), all.stream().map(WorkoutDto::of).toList(), feasibility,
                health == null ? null : health.form(), advice);
    }

    @Transactional(readOnly = true)
    public HealthDto health(long userId) {
        Integer maxHr = profiles.findById(userId).map(p -> p.maxHr).orElse(null);
        return health(userId, maxHr, workouts.findByUserIdOrderByDateAscIdAsc(userId));
    }

    /**
     * Forme et douleurs depuis les séances faites des 90 derniers jours (effort ressenti noté, sinon estimé d'après le type)
     * et les activités de la montre sans séance cochée le même jour dans le même sport (effort estimé d'après la FC).
     */
    private HealthDto health(long userId, Integer maxHr, List<Workout> all) {
        LocalDate today = today();
        LocalDateTime now = LocalDateTime.now(clock);
        ZoneId zone = clock.getZone();
        List<Workout> done = all.stream()
                .filter(w -> w.status == Workout.Status.DONE && !w.date.isBefore(today.minusDays(90)) && !w.date.isAfter(today)).toList();
        List<Form.Session> sessions = new ArrayList<>();
        for (Workout w : done) {
            // shortcut: pas d'heure sur une séance cochée : fin supposée à 19 h (maintenant si c'est aujourd'hui) ; à revoir avec l'heure réelle.
            sessions.add(new Form.Session(w.date.equals(today) ? now : w.date.atTime(19, 0), w.durationMin,
                    w.feedbackRpe != null ? w.feedbackRpe : Form.defaultRpe(w.type)));
        }
        for (ActivityService.Summary a : activities.list(userId)) {
            LocalDate d = LocalDate.ofInstant(a.startTime(), zone);
            if (d.isBefore(today.minusDays(90)) || done.stream().anyMatch(w -> w.sport == a.sport() && w.date.equals(d))) continue;
            sessions.add(new Form.Session(LocalDateTime.ofInstant(a.startTime().plusSeconds(a.durationSec()), zone), a.durationSec() / 60,
                    Form.rpeFromHeartRate(a.avgHr(), maxHr)));
        }
        List<Workout> recent = done.stream().filter(w -> !w.date.isBefore(today.minusDays(3))).toList().reversed();
        Integer feel = recent.stream().map(w -> w.feedbackFeel).filter(Objects::nonNull).findFirst().orElse(null);
        Workout painful = recent.stream().filter(w -> w.feedbackPain != null).findFirst().orElse(null);
        List<PainDto> pains = done.stream().filter(w -> w.feedbackPain != null && w.feedbackPain > 0)
                .map(w -> new PainDto(w.id, w.date, w.title, w.sport, w.feedbackPain, w.feedbackPainArea, w.feedbackNote)).toList().reversed();
        return new HealthDto(Form.of(sessions, now, feel), painful == null ? null : painful.feedbackPain,
                painful == null ? null : painful.feedbackPainArea, pains);
    }

    public WorkoutDto patch(long userId, long id, WorkoutPatch patch) {
        lock(userId);
        Workout w = workout(userId, id);
        if (patch.date() != null && !patch.date().equals(w.date)) {
            if (w.type == WorkoutType.RACE) throw ApiException.invalid("Pour changer la date d'une course, modifie-la dans « Courses ».");
            // Faite : on corrige son jour, dans le passé. À faire ou pas faite : on la (re)programme, et une pas faite redevient à faire.
            if (w.status == Workout.Status.DONE && patch.date().isAfter(today())) throw ApiException.invalid("Une séance faite ne peut pas aller dans le futur.");
            if (w.status != Workout.Status.DONE && patch.date().isBefore(today())) throw ApiException.invalid("Choisis une date à partir d'aujourd'hui.");
            if (Math.abs(ChronoUnit.DAYS.between(w.date, patch.date())) > 14) throw ApiException.invalid("Une séance peut être déplacée de 14 jours au maximum.");
            if (w.status == Workout.Status.SKIPPED) w.status = Workout.Status.PLANNED;
            w.date = patch.date();
            w.locked = true; // un recalcul du plan ne doit pas la remettre à sa place
        }
        if (patch.status() != null) {
            if (patch.status() == Workout.Status.DONE && w.date.isAfter(today())) throw ApiException.invalid("Cette séance est prévue plus tard : déplace-la à aujourd'hui pour la valider.");
            w.status = patch.status();
        }
        if (patch.feedbackRpe() != null || patch.feedbackFeel() != null || patch.feedbackNote() != null || patch.feedbackPain() != null) {
            if (w.status != Workout.Status.DONE) throw ApiException.invalid("Valide d'abord la séance comme faite pour donner ton ressenti.");
            if (patch.feedbackPain() != null) {
                if (patch.feedbackPain() < 0 || patch.feedbackPain() > 10) throw ApiException.invalid("La douleur va de 0 (aucune) à 10.");
                if (patch.feedbackPain() > 0 && (patch.feedbackPainArea() == null || !Workout.PAIN_AREAS.contains(patch.feedbackPainArea()))) throw ApiException.invalid("Indique où tu as mal.");
                w.feedbackPain = patch.feedbackPain();
                w.feedbackPainArea = patch.feedbackPain() > 0 ? patch.feedbackPainArea() : null;
            }
            if (patch.feedbackRpe() != null && (patch.feedbackRpe() < 1 || patch.feedbackRpe() > 10)) throw ApiException.invalid("L'effort ressenti va de 1 à 10.");
            if (patch.feedbackFeel() != null && (patch.feedbackFeel() < 1 || patch.feedbackFeel() > 5)) throw ApiException.invalid("La forme va de 1 à 5.");
            if (patch.feedbackNote() != null && patch.feedbackNote().length() > 1000) throw ApiException.invalid("Ta note est trop longue (1000 caractères maximum).");
            if (patch.feedbackRpe() != null) w.feedbackRpe = patch.feedbackRpe();
            if (patch.feedbackFeel() != null) w.feedbackFeel = patch.feedbackFeel();
            if (patch.feedbackNote() != null) w.feedbackNote = patch.feedbackNote().isBlank() ? null : patch.feedbackNote().trim();
        }
        return WorkoutDto.of(w);
    }

    /** Ajoute une séance hors du calcul du plan : le recalcul la garde. */
    public WorkoutDto addWorkout(long userId, NewWorkout in, Workout.Origin origin) {
        lock(userId);
        if (in.date() == null) throw ApiException.invalid("Choisis la date de la séance.");
        Workout w = build(userId, in, in.date(), origin);
        w.slot = "x-" + UUID.randomUUID(); // jamais en conflit avec une séance du plan
        return WorkoutDto.of(workouts.save(w));
    }

    /** Réécrit une séance à faire. La date reste la même si elle n'est pas donnée. */
    public WorkoutDto replaceWorkout(long userId, long id, NewWorkout in, Workout.Origin origin) {
        lock(userId);
        Workout w = workout(userId, id);
        if (w.type == WorkoutType.RACE) throw ApiException.invalid("Une course ne se modifie que dans « Courses ».");
        if (w.status != Workout.Status.PLANNED) throw ApiException.invalid("Seule une séance à faire peut être modifiée.");
        if (in.isDone()) throw ApiException.invalid("Une séance du plan se coche comme faite ; ajoute une activité faite à part.");
        Workout next = build(userId, in, in.date() == null ? w.date : in.date(), origin);
        w.date = next.date;
        w.sport = next.sport;
        w.type = next.type;
        w.title = next.title;
        w.purpose = next.purpose;
        w.durationMin = next.durationMin;
        w.distanceM = next.distanceM;
        w.blocks = next.blocks;
        w.log = next.log;
        w.elevationM = next.elevationM;
        w.origin = origin;
        w.locked = true;
        return WorkoutDto.of(w);
    }

    /** Une séance ajoutée disparaît ; une séance du plan est marquée « pas faite », pour garder la trace. */
    public void removeWorkout(long userId, long id) {
        lock(userId);
        Workout w = workout(userId, id);
        if (w.type == WorkoutType.RACE) throw ApiException.invalid("Pour retirer une course, supprime-la dans « Courses ».");
        if (w.status == Workout.Status.DONE) throw ApiException.invalid("Une séance faite ne peut pas être retirée.");
        if (w.origin == Workout.Origin.PLAN) {
            w.status = Workout.Status.SKIPPED;
            w.locked = true;
        } else {
            workouts.delete(w);
        }
    }

    private Workout build(long userId, NewWorkout in, LocalDate date, Workout.Origin origin) {
        Profile profile = profiles.findById(userId).orElseThrow(() -> ApiException.invalid("Remplis d'abord ton profil."));
        if (in.isDone()) {
            if (date.isAfter(today()) || date.isBefore(today().minusYears(1))) throw ApiException.invalid("Une activité faite date d'aujourd'hui ou de l'année passée.");
        } else if (date.isBefore(today()) || date.isAfter(today().plusMonths(6))) {
            throw ApiException.invalid("Choisis une date entre aujourd'hui et dans 6 mois.");
        }
        if (in.sport() == null || in.sport() == Sport.TRIATHLON) throw ApiException.invalid("Choisis le sport de la séance.");
        if (in.title() == null || in.title().isBlank() || in.title().length() > 80) throw ApiException.invalid("Donne un titre à la séance (80 caractères maximum).");
        if (in.purpose() != null && in.purpose().length() > 1000) throw ApiException.invalid("La description est trop longue (1000 caractères maximum).");
        String title = in.title().trim();
        List<CustomBlock> steps = blocks(in, title);
        String purpose = in.purpose() == null || in.purpose().isBlank()
                ? (origin == Workout.Origin.COACH ? "Séance proposée par ton coach." : "Séance que tu as ajoutée.") : in.purpose().trim();
        Workout w = Workout.of(userId, PlanEngine.custom(athlete(profile), date, in.sport(), title, purpose, steps));
        if (w.durationMin > 480) throw ApiException.invalid("Une séance dure 8 heures au maximum.");
        w.origin = origin;
        w.locked = true;
        if (in.distanceM() != null) {
            if (in.sport() == Sport.STRENGTH) throw ApiException.invalid("Le renforcement n'a pas de distance.");
            if (in.distanceM() < 1 || in.distanceM() > 1_000_000) throw ApiException.invalid("Indique une distance entre 1 m et 1000 km.");
            w.distanceM = in.distanceM();
        }
        if (in.elevationM() != null) {
            if (in.sport() != Sport.RUN && in.sport() != Sport.BIKE) throw ApiException.invalid("Le D+ se note pour la course et le vélo.");
            if (in.elevationM() < 0 || in.elevationM() > 20_000) throw ApiException.invalid("Indique un D+ entre 0 et 20 000 m.");
            w.elevationM = in.elevationM();
        }
        w.log = checkLog(in.log());
        if (in.isDone()) w.status = Workout.Status.DONE;
        return w;
    }

    /** Blocs de la séance (ou ses étapes simples, une fois chacune), vérifiés : zones, durées, distances, répétitions. */
    private static List<CustomBlock> blocks(NewWorkout in, String title) {
        List<Dto.BlockInput> input = in.blocks() != null && !in.blocks().isEmpty() ? in.blocks()
                : in.steps() == null ? List.of() : in.steps().stream().map(s -> new Dto.BlockInput(1, java.util.Collections.singletonList(s))).toList();
        if (input.isEmpty() || input.size() > 40) throw ApiException.invalid("Une séance compte entre 1 et 40 blocs.");
        boolean distances = in.sport() == Sport.RUN || in.sport() == Sport.BIKE || in.sport() == Sport.SWIM;
        int count = 0;
        List<CustomBlock> blocks = new ArrayList<>();
        for (Dto.BlockInput block : input) {
            if (block == null || block.steps() == null || block.steps().isEmpty() || block.steps().size() > 10) throw ApiException.invalid("Un bloc compte entre 1 et 10 étapes.");
            int repeat = block.repeat() == null ? 1 : block.repeat();
            if (repeat < 1 || repeat > 50) throw ApiException.invalid("Un bloc se répète entre 1 et 50 fois.");
            List<CustomStep> steps = new ArrayList<>();
            for (StepInput step : block.steps()) {
                if (step == null || step.zone() == null || step.zone() == Zone.RACE) throw ApiException.invalid("Chaque étape a besoin d'une zone d'effort, de Z1 à Z5.");
                if (step.label() != null && step.label().length() > 120) throw ApiException.invalid("Le nom d'une étape est trop long (120 caractères maximum).");
                Integer seconds = step.seconds() != null ? step.seconds() : step.minutes() != null ? (Integer) (step.minutes() * 60) : null;
                if ((seconds == null) == (step.meters() == null)) throw ApiException.invalid("Chaque étape a une durée ou une distance, pas les deux.");
                if (step.meters() != null && !distances) throw ApiException.invalid("Les étapes en distance sont pour la course, le vélo et la natation.");
                if (seconds != null && (seconds < 5 || seconds > 18_000)) throw ApiException.invalid("Une étape dure entre 5 secondes et 5 heures.");
                if (step.meters() != null && (step.meters() < 25 || step.meters() > 300_000)) throw ApiException.invalid("Une étape fait entre 25 m et 300 km.");
                String label = step.label() == null || step.label().isBlank() ? title : step.label().trim();
                steps.add(new CustomStep(label, step.zone(), seconds == null ? 0 : seconds, step.meters()));
            }
            count += repeat * steps.size();
            blocks.add(new CustomBlock(repeat, steps));
        }
        if (count > 300) throw ApiException.invalid("Une séance compte 300 étapes au maximum, répétitions comprises.");
        return blocks;
    }

    @Transactional(readOnly = true)
    public Dto.ZonesDto zones(long userId) {
        Profile p = profiles.findById(userId).orElseThrow(() -> ApiException.invalid("Remplis d'abord ton profil."));
        return new Dto.ZonesDto(p.zones, PlanEngine.computedZones(athlete(p)));
    }

    /** Enregistre les zones choisies (une mesure null : calcul auto) et recalcule les séances à venir du plan. */
    public Dto.ZonesDto saveZones(long userId, Zones zones) {
        lock(userId);
        Profile p = profiles.findById(userId).orElseThrow(() -> ApiException.invalid("Remplis d'abord ton profil."));
        if (zones != null) {
            checkZones(zones.run(), 120, 1200, "allures de course (de 2:00 à 20:00 /km)");
            checkZones(zones.bike(), 20, 2500, "puissances à vélo (de 20 à 2500 W)");
            checkZones(zones.swim(), 40, 400, "allures de natation (de 0:40 à 6:40 /100 m)");
            checkZones(zones.hr(), 50, 230, "fréquences cardiaques (de 50 à 230)");
        }
        p.zones = zones == null || zones.equals(Zones.NONE) ? null : zones;
        regenerate(userId);
        return new Dto.ZonesDto(p.zones, PlanEngine.computedZones(athlete(p)));
    }

    private static void checkZones(List<Zones.Range> list, int min, int max, String what) {
        if (list == null) return;
        if (list.size() != 5 || list.stream().anyMatch(r -> r == null || r.low() < min || r.high() > max || r.low() > r.high())) {
            throw ApiException.invalid("Vérifie tes " + what + " : 5 zones, chacune avec un minimum et un maximum.");
        }
    }

    /** Valide le détail d'une activité : muscles connus, exercices de la base, séries réalistes. */
    private static Dto.WorkoutLog checkLog(Dto.WorkoutLog log) {
        if (log == null) return null;
        List<String> muscles = log.muscles() == null ? List.of() : log.muscles();
        List<Dto.ExerciseLog> exercises = log.exercises() == null ? List.of() : log.exercises();
        if (muscles.size() > Exercises.MUSCLES.size() || muscles.stream().anyMatch(m -> m == null || !Exercises.MUSCLES.contains(m))
                || muscles.stream().distinct().count() != muscles.size()) {
            throw ApiException.invalid("Un des muscles choisis est inconnu.");
        }
        if (exercises.size() > 30) throw ApiException.invalid("Une séance compte 30 exercices au maximum.");
        for (Dto.ExerciseLog e : exercises) {
            if (e == null || e.exercise() == null || !Exercises.exists(e.exercise())) throw ApiException.invalid("Un des exercices est inconnu.");
            List<Dto.SetLog> sets = e.sets() == null ? List.of() : e.sets();
            if (sets.size() > 20) throw ApiException.invalid("Un exercice compte 20 séries au maximum.");
            for (Dto.SetLog set : sets) {
                if (set == null) throw ApiException.invalid("Une série est vide.");
                if (set.reps() != null && (set.reps() < 1 || set.reps() > 1000)) throw ApiException.invalid("Une série compte entre 1 et 1000 répétitions.");
                if (set.weightKg() != null && (set.weightKg() < 0 || set.weightKg() > 500 || set.weightKg().isNaN())) throw ApiException.invalid("Indique une charge entre 0 et 500 kg.");
                if (set.seconds() != null && (set.seconds() < 1 || set.seconds() > 3600)) throw ApiException.invalid("Une série dure entre 1 seconde et 1 heure.");
            }
        }
        if (muscles.isEmpty() && exercises.isEmpty()) return null;
        return new Dto.WorkoutLog(List.copyOf(muscles), exercises.stream()
                .map(e -> new Dto.ExerciseLog(e.exercise(), e.sets() == null ? List.of() : List.copyOf(e.sets()))).toList());
    }

    private Workout workout(long userId, long id) {
        return workouts.findByIdAndUserId(id, userId).orElseThrow(() -> ApiException.notFound("Cette séance n'existe plus. Recharge la page."));
    }

    private RaceDto store(Race race, RaceDto dto, List<Race> existing) {
        LocalDate today = today();
        if (dto.date().isBefore(today)) throw ApiException.invalid("La date de la course est passée.");
        if (dto.date().isAfter(today.plusMonths(18))) throw ApiException.invalid("Choisis une course dans les 18 prochains mois.");
        if (existing.stream().anyMatch(r -> r.date.equals(dto.date()) && !r.id.equals(race.id))) {
            throw new ApiException(HttpStatus.CONFLICT, "Tu as déjà une course à cette date.");
        }
        boolean custom = dto.format() == RaceFormat.RUN_OTHER;
        if (custom && (dto.customDistanceM() == null || dto.customDistanceM() < 3000 || dto.customDistanceM() > 50000)) {
            throw ApiException.invalid("Indique une distance entre 3 et 50 km.");
        }
        int distance = custom ? dto.customDistanceM() : dto.format().distanceM;
        if (dto.targetSec() != null) {
            double speed = dto.targetSec() <= 0 ? 99 : (double) distance / dto.targetSec(); // m/s
            if (speed < 1 || speed > (dto.format().triathlon() ? 12 : 7)) throw ApiException.invalid("Le temps visé semble faux pour cette distance. Vérifie-le.");
        }
        Profile profile = profiles.findById(race.userId).orElseThrow(() -> ApiException.invalid("Remplis d'abord ton profil."));
        Feasibility.Check check = Feasibility.of(athlete(profile), vdot(race.userId, profile),
                new Goal(0, dto.name(), dto.date(), dto.format(), custom ? dto.customDistanceM() : null, dto.priority(), dto.targetSec()), today);
        if (check.verdict() == Feasibility.Verdict.IMPOSSIBLE && !access.admin(race.userId)) throw ApiException.invalid(check.message());
        race.name = dto.name().trim();
        race.date = dto.date();
        race.format = dto.format();
        race.customDistanceM = custom ? dto.customDistanceM() : null;
        race.priority = dto.priority();
        race.targetSec = dto.targetSec();
        Race saved = races.saveAndFlush(race);
        regenerate(race.userId);
        return RaceDto.of(saved);
    }

    /** Recalcule les séances à venir. Le passé et les séances déjà faites ou passées ne changent pas. */
    private void regenerate(long userId) {
        LocalDate today = today();
        workouts.deleteUpcoming(userId, today);
        Profile profile = profiles.findById(userId).orElse(null);
        if (profile == null) return;
        List<Workout> kept = workouts.findByUserIdOrderByDateAscIdAsc(userId);
        workouts.saveAll(compute(userId, profile).workouts().stream()
                .filter(p -> !p.date().isBefore(today))
                .filter(p -> kept.stream().noneMatch(k -> k.slot.equals(Workout.slot(p)) || k.date.equals(p.date()) && k.sport == p.sport()))
                .map((PlannedWorkout p) -> Workout.of(userId, p)).toList());
    }

    private Plan compute(long userId, Profile p) {
        LocalDate start = PlanEngine.monday(p.planStart);
        List<Goal> goals = races.findByUserIdOrderByDate(userId).stream().filter(r -> !r.date.isBefore(start))
                .map(PlanService::goal).toList();
        Map<LocalDate, Adjust> adjustments = reviews.findByUserIdAndAdjustNotNull(userId).stream()
                .collect(Collectors.toMap(r -> r.weekStart, r -> r.adjust));
        return PlanEngine.generate(athlete(p), goals, start, adjustments);
    }

    /**
     * Bilan de la semaine passée, une fois par semaine (à la première ouverture) : séances du plan faites, minutes, forme notée.
     * Il règle la semaine qui commence (voir {@link #adjust}) et recalcule le plan. Renvoie le bilan de la semaine, nouveau ou déjà fait ;
     * vide sans profil.
     */
    public Optional<ReviewResult> reviewWeek(long userId) {
        lock(userId);
        if (profiles.findById(userId).isEmpty()) return Optional.empty();
        LocalDate week = PlanEngine.monday(today());
        Optional<WeekReview> existing = reviews.findByUserIdAndWeekStart(userId, week);
        if (existing.isPresent()) return Optional.of(new ReviewResult(WeekReviewDto.of(existing.get()), false));

        LocalDate from = week.minusWeeks(1);
        ZoneId zone = clock.getZone();
        List<Workout> last = workouts.findByUserIdOrderByDateAscIdAsc(userId).stream()
                .filter(w -> !w.date.isBefore(from) && w.date.isBefore(week) && w.type != WorkoutType.RACE).toList();
        List<ActivityService.Summary> watch = activities.list(userId).stream().filter(a -> {
            LocalDate d = LocalDate.ofInstant(a.startTime(), zone);
            return !d.isBefore(from) && d.isBefore(week);
        }).toList();
        WeekReview r = new WeekReview();
        r.userId = userId;
        r.weekStart = week;
        r.createdAt = clock.instant();
        for (Workout w : last) {
            boolean synced = watch.stream().anyMatch(a -> a.sport() == w.sport && LocalDate.ofInstant(a.startTime(), zone).equals(w.date));
            if (w.origin != Workout.Origin.USER) { // séance du plan ou du coach
                r.sessionsPlanned++;
                r.plannedMin += w.durationMin;
                if (w.status == Workout.Status.DONE || synced) r.sessionsDone++;
            }
            if (w.status == Workout.Status.DONE) r.doneMin += w.durationMin;
        }
        // Activités de la montre : comptées si aucune séance du même sport n'est cochée ce jour-là (pas de double compte).
        for (ActivityService.Summary a : watch) {
            LocalDate d = LocalDate.ofInstant(a.startTime(), zone);
            if (last.stream().noneMatch(w -> w.status == Workout.Status.DONE && w.sport == a.sport() && w.date.equals(d))) r.doneMin += a.durationSec() / 60;
        }
        var feel = last.stream().map(w -> w.feedbackFeel).filter(Objects::nonNull).mapToInt(Integer::intValue).average();
        r.feel = feel.isPresent() ? feel.getAsDouble() : null;
        r.adjust = adjust(r.plannedMin, r.doneMin, r.feel);
        r.message = r.plannedMin == 0 ? null : message(r);
        reviews.save(r);
        if (r.adjust != null) regenerate(userId);
        return Optional.of(new ReviewResult(WeekReviewDto.of(r), true));
    }

    /**
     * Réglage de la semaine selon la précédente : moins de la moitié des minutes faites ou forme mauvaise (2/5 ou moins) : allégée ;
     * moins de 80 % ou forme moyenne sous 3/5 : volume maintenu ; sinon la progression continue. Rien à juger sans séance prévue.
     */
    static Adjust adjust(int plannedMin, int doneMin, Double feel) {
        if (plannedMin == 0) return null;
        double ratio = (double) doneMin / plannedMin;
        if (ratio < .5 || feel != null && feel <= 2) return Adjust.EASE;
        if (ratio < .8 || feel != null && feel < 3) return Adjust.HOLD;
        return null;
    }

    private static String message(WeekReview r) {
        String done = "Semaine passée : " + r.sessionsDone + " séance" + (r.sessionsDone > 1 ? "s" : "") + " sur " + r.sessionsPlanned
                + ", " + hours(r.doneMin) + " sur " + hours(r.plannedMin)
                + (r.feel == null ? "" : ", forme moyenne " + String.format(Locale.FRANCE, "%.1f", r.feel) + "/5") + ". ";
        return done + (r.adjust == null ? "Tout est en ordre : la progression continue."
                : r.adjust == Adjust.HOLD ? "Cette semaine garde le même volume, sans l'augmenter."
                : "Cette semaine est allégée : on récupère avant de repartir.");
    }

    private static Athlete athlete(Profile p) {
        return new Athlete(p.level, p.weeklyMinutes, p.maxWeeklyMinutes, ProfileDto.parseDays(p.days), p.longDay,
                p.refDistanceM, p.refTimeSec, p.ftp, p.cssSec, p.maxHr, p.sessions, p.fixedActivities, p.levels,
                p.zones == null ? Zones.NONE : p.zones);
    }

    private Race upcomingRace(long userId, long id) {
        Race race = races.findByIdAndUserId(id, userId).orElseThrow(() -> ApiException.notFound("Cette course n'existe plus. Recharge la page."));
        if (race.date.isBefore(today())) throw ApiException.invalid("Une course passée ne peut plus être modifiée.");
        return race;
    }

    private void lock(long userId) {
        users.lockById(userId).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Reconnecte-toi."));
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
