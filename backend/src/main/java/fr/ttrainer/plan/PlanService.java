package fr.ttrainer.plan;

import fr.ttrainer.account.UserRepository;
import fr.ttrainer.common.ApiException;
import fr.ttrainer.engine.Athlete;
import fr.ttrainer.engine.CustomStep;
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
import fr.ttrainer.plan.Dto.ProfileDto;
import fr.ttrainer.plan.Dto.RaceDto;
import fr.ttrainer.plan.Dto.WorkoutDto;
import fr.ttrainer.plan.Dto.WorkoutPatch;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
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
    private final Clock clock;

    PlanService(UserRepository users, ProfileRepository profiles, RaceRepository races, WorkoutRepository workouts, Clock clock) {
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
        Plan plan = profiles.findById(userId).map(p -> compute(userId, p)).orElseGet(() -> new Plan(List.of(), List.of(), List.of()));
        return new PlanDto(today(), plan.weeks(), plan.warnings(), races(userId), workouts(userId));
    }

    public WorkoutDto patch(long userId, long id, WorkoutPatch patch) {
        lock(userId);
        Workout w = workout(userId, id);
        if (patch.date() != null && !patch.date().equals(w.date)) {
            if (w.type == WorkoutType.RACE) throw ApiException.invalid("Pour changer la date d'une course, modifie-la dans « Courses ».");
            if (w.status != Workout.Status.PLANNED) throw ApiException.invalid("Seule une séance à faire peut être déplacée.");
            if (patch.date().isBefore(today())) throw ApiException.invalid("Choisis une date à partir d'aujourd'hui.");
            if (Math.abs(ChronoUnit.DAYS.between(w.date, patch.date())) > 14) throw ApiException.invalid("Une séance peut être déplacée de 14 jours au maximum.");
            w.date = patch.date();
            w.locked = true; // un recalcul du plan ne doit pas la remettre à sa place
        }
        if (patch.status() != null) {
            if (patch.status() == Workout.Status.DONE && w.date.isAfter(today())) throw ApiException.invalid("Cette séance est prévue plus tard : déplace-la à aujourd'hui pour la valider.");
            w.status = patch.status();
        }
        if (patch.feedbackRpe() != null || patch.feedbackFeel() != null || patch.feedbackNote() != null) {
            if (w.status != Workout.Status.DONE) throw ApiException.invalid("Valide d'abord la séance comme faite pour donner ton ressenti.");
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
        Workout next = build(userId, in, in.date() == null ? w.date : in.date(), origin);
        w.date = next.date;
        w.sport = next.sport;
        w.type = next.type;
        w.title = next.title;
        w.purpose = next.purpose;
        w.durationMin = next.durationMin;
        w.distanceM = next.distanceM;
        w.blocks = next.blocks;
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
        if (date.isBefore(today()) || date.isAfter(today().plusMonths(6))) throw ApiException.invalid("Choisis une date entre aujourd'hui et dans 6 mois.");
        if (in.sport() == null || in.sport() == Sport.TRIATHLON) throw ApiException.invalid("Choisis le sport de la séance.");
        if (in.title() == null || in.title().isBlank() || in.title().length() > 80) throw ApiException.invalid("Donne un titre à la séance (80 caractères maximum).");
        if (in.purpose() != null && in.purpose().length() > 1000) throw ApiException.invalid("La description est trop longue (1000 caractères maximum).");
        if (in.steps() == null || in.steps().isEmpty() || in.steps().size() > 40) throw ApiException.invalid("Une séance compte entre 1 et 40 étapes.");
        int total = 0;
        for (StepInput step : in.steps()) {
            if (step == null || step.zone() == null || step.zone() == Zone.RACE) throw ApiException.invalid("Chaque étape a besoin d'une zone d'effort, de Z1 à Z5.");
            if (step.minutes() < 1 || step.minutes() > 300) throw ApiException.invalid("Une étape dure entre 1 minute et 5 heures.");
            if (step.label() != null && step.label().length() > 120) throw ApiException.invalid("Le nom d'une étape est trop long (120 caractères maximum).");
            total += step.minutes();
        }
        if (total > 480) throw ApiException.invalid("Une séance dure 8 heures au maximum.");
        String title = in.title().trim();
        List<CustomStep> steps = in.steps().stream()
                .map(s -> new CustomStep(s.label() == null || s.label().isBlank() ? title : s.label().trim(), s.zone(), s.minutes() * 60)).toList();
        String purpose = in.purpose() == null || in.purpose().isBlank()
                ? (origin == Workout.Origin.COACH ? "Séance proposée par ton coach." : "Séance que tu as ajoutée.") : in.purpose().trim();
        Workout w = Workout.of(userId, PlanEngine.custom(athlete(profile), date, in.sport(), title, purpose, steps));
        w.origin = origin;
        w.locked = true;
        return w;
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
                .map(r -> new Goal(r.id, r.name, r.date, r.format, r.customDistanceM, r.priority, r.targetSec)).toList();
        return PlanEngine.generate(athlete(p), goals, start);
    }

    private static Athlete athlete(Profile p) {
        return new Athlete(p.level, p.weeklyMinutes, p.maxWeeklyMinutes, ProfileDto.parseDays(p.days), p.longDay,
                p.refDistanceM, p.refTimeSec, p.ftp, p.cssSec, p.maxHr, p.sessions, p.fixedActivities, p.levels);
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
