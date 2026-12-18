package fr.ttrainer.plan;

import fr.ttrainer.account.User;
import fr.ttrainer.account.UserRepository;
import fr.ttrainer.common.ApiException;
import fr.ttrainer.engine.Exercises;
import fr.ttrainer.engine.Feasibility;
import fr.ttrainer.plan.Dto.PlanDto;
import fr.ttrainer.plan.Dto.ProfileDto;
import fr.ttrainer.plan.Dto.RaceDto;
import fr.ttrainer.plan.Dto.WorkoutDto;
import fr.ttrainer.plan.Dto.WorkoutPatch;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;

@RestController
@RequestMapping("/api")
class PlanController {
    private final PlanService service;
    private final UserRepository users;
    private final Clock clock;

    PlanController(PlanService service, UserRepository users, Clock clock) {
        this.service = service;
        this.users = users;
        this.clock = clock;
    }

    @GetMapping("/profile")
    ProfileDto profile(@AuthenticationPrincipal String user) {
        return service.profile(id(user)).orElseThrow(() -> ApiException.notFound("Profil non rempli."));
    }

    @PutMapping("/profile")
    ProfileDto saveProfile(@AuthenticationPrincipal String user, @Valid @RequestBody ProfileDto body) { return service.saveProfile(id(user), body); }

    /** Temps minimum par semaine pour les séances demandées, avant d'enregistrer le profil. */
    @PostMapping("/profile/check")
    Dto.ProfileCheck checkProfile(@AuthenticationPrincipal String user, @Valid @RequestBody ProfileDto body) { return service.checkProfile(id(user), body); }

    /** Faisabilité d'un objectif, avant de l'enregistrer. */
    @PostMapping("/races/check")
    Feasibility.Check checkRace(@AuthenticationPrincipal String user, @Valid @RequestBody RaceDto body) { return service.checkRace(id(user), body); }

    @GetMapping("/plan")
    PlanDto plan(@AuthenticationPrincipal String user) { return service.plan(id(user)); }

    @GetMapping("/zones")
    Dto.ZonesDto zones(@AuthenticationPrincipal String user) { return service.zones(id(user)); }

    @PutMapping("/zones")
    Dto.ZonesDto saveZones(@AuthenticationPrincipal String user, @RequestBody(required = false) fr.ttrainer.engine.Zones body) {
        return service.saveZones(id(user), body);
    }

    @GetMapping("/health")
    Dto.HealthDto health(@AuthenticationPrincipal String user) { return service.health(id(user)); }

    @PostMapping("/races")
    @ResponseStatus(HttpStatus.CREATED)
    RaceDto createRace(@AuthenticationPrincipal String user, @Valid @RequestBody RaceDto body) { return service.createRace(id(user), body); }

    @PutMapping("/races/{raceId}")
    RaceDto updateRace(@AuthenticationPrincipal String user, @PathVariable long raceId, @Valid @RequestBody RaceDto body) {
        return service.updateRace(id(user), raceId, body);
    }

    @DeleteMapping("/races/{raceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteRace(@AuthenticationPrincipal String user, @PathVariable long raceId) { service.deleteRace(id(user), raceId); }

    @PatchMapping("/workouts/{workoutId}")
    WorkoutDto patchWorkout(@AuthenticationPrincipal String user, @PathVariable long workoutId, @RequestBody WorkoutPatch body) {
        return service.patch(id(user), workoutId, body);
    }

    /** Base d'exercices de renforcement : muscles, matériel, conseils. */
    @GetMapping("/exercises")
    List<Exercises.Exercise> exercises() { return Exercises.all(); }

    @PostMapping("/workouts")
    @ResponseStatus(HttpStatus.CREATED)
    WorkoutDto addWorkout(@AuthenticationPrincipal String user, @RequestBody Dto.NewWorkout body) {
        return service.addWorkout(id(user), body, Workout.Origin.USER);
    }

    @PutMapping("/workouts/{workoutId}")
    WorkoutDto replaceWorkout(@AuthenticationPrincipal String user, @PathVariable long workoutId, @RequestBody Dto.NewWorkout body) {
        return service.replaceWorkout(id(user), workoutId, body, Workout.Origin.USER);
    }

    @DeleteMapping("/workouts/{workoutId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeWorkout(@AuthenticationPrincipal String user, @PathVariable long workoutId) { service.removeWorkout(id(user), workoutId); }

    @GetMapping("/calendar/download")
    ResponseEntity<byte[]> download(@AuthenticationPrincipal String user) { return ics(id(user), true); }

    /** Abonnement depuis Google Agenda, Apple Calendrier, etc. Le jeton secret du lien remplace la connexion. */
    @GetMapping("/calendar/feed/{file}")
    ResponseEntity<byte[]> feed(@PathVariable String file) {
        User user = users.findByCalendarToken(file.endsWith(".ics") ? file.substring(0, file.length() - 4) : file)
                .orElseThrow(() -> ApiException.notFound("Calendrier introuvable."));
        return ics(user.id, false);
    }

    private ResponseEntity<byte[]> ics(long userId, boolean attachment) {
        String body = IcsWriter.write(userId, service.workouts(userId), clock.instant());
        var disposition = (attachment ? ContentDisposition.attachment() : ContentDisposition.inline()).filename("ttrainer.ics").build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/calendar;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.noStore())
                .body(body.getBytes(StandardCharsets.UTF_8));
    }

    private static long id(String user) { return Long.parseLong(user); }
}
