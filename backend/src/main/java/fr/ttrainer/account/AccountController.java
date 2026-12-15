package fr.ttrainer.account;

import fr.ttrainer.activity.ActivityService;
import fr.ttrainer.coach.CoachService;
import fr.ttrainer.progress.ProgressService;
import fr.ttrainer.common.ApiException;
import fr.ttrainer.plan.PlanService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api")
class AccountController {
    record Registration(
            @NotNull(message = "Indique ton adresse e-mail.") @Email(message = "Cette adresse e-mail n'est pas valide.")
            @NotBlank(message = "Indique ton adresse e-mail.") @Size(max = 254, message = "Cette adresse e-mail est trop longue.") String email,
            @NotNull(message = "Choisis un mot de passe.") @Size(min = 10, message = "Le mot de passe doit faire au moins 10 caractères.") String password,
            @AssertTrue(message = "Ton accord est nécessaire pour enregistrer tes données d'entraînement.") boolean consent) {}

    record Credentials(@NotNull(message = "Indique ton adresse e-mail.") String email,
                       @NotNull(message = "Indique ton mot de passe.") String password) {}

    record Deletion(@NotNull(message = "Indique ton mot de passe.") String password) {}

    record Me(String email, boolean hasProfile, boolean subscribed, boolean admin) {}

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final SecurityContextRepository contexts;
    private final RateLimiter limiter;
    private final PlanService plans;
    private final ActivityService activities;
    private final ProgressService progress;
    private final CoachService coach;
    private final Access access;
    private final Clock clock;
    private final String decoyHash;

    AccountController(UserRepository users, PasswordEncoder encoder, SecurityContextRepository contexts, RateLimiter limiter,
                      PlanService plans, ActivityService activities, ProgressService progress, CoachService coach, Clock clock, Access access) {
        this.access = access;
        this.activities = activities;
        this.progress = progress;
        this.coach = coach;
        this.users = users;
        this.encoder = encoder;
        this.contexts = contexts;
        this.limiter = limiter;
        this.plans = plans;
        this.clock = clock;
        this.decoyHash = encoder.encode("decoy");
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    Me register(@Valid @RequestBody Registration body, HttpServletRequest request, HttpServletResponse response) {
        limiter.hit("register:" + request.getRemoteAddr(), 10);
        if (body.password.getBytes(StandardCharsets.UTF_8).length > 72) { // limite de bcrypt
            throw ApiException.invalid("Le mot de passe est trop long (72 caractères maximum, moins avec des accents).");
        }
        User user = new User();
        user.email = normalize(body.email);
        user.passwordHash = encoder.encode(body.password);
        user.calendarToken = newToken();
        user.createdAt = clock.instant();
        user.consentAt = user.createdAt;
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "Un compte existe déjà avec cette adresse. Connecte-toi.");
        }
        open(user, request, response);
        return new Me(user.email, false, access.subscribed(user), access.admin(user));
    }

    @PostMapping("/auth/login")
    Me login(@Valid @RequestBody Credentials body, HttpServletRequest request, HttpServletResponse response) {
        String email = normalize(body.email);
        String key = "login:" + request.getRemoteAddr() + ":" + email;
        limiter.hit("login:" + request.getRemoteAddr(), 60);
        limiter.hit(key, 10);
        User user = users.findByEmail(email).orElse(null);
        // Même temps de calcul, que le compte existe ou non.
        boolean ok = matches(body.password, user == null ? decoyHash : user.passwordHash);
        if (user == null || !ok) throw new ApiException(HttpStatus.UNAUTHORIZED, "Adresse e-mail ou mot de passe incorrect.");
        limiter.reset(key);
        open(user, request, response);
        return new Me(user.email, plans.profile(user.id).isPresent(), access.subscribed(user), access.admin(user));
    }

    @GetMapping("/me")
    Me me(@AuthenticationPrincipal String userId) {
        User user = find(userId);
        return new Me(user.email, plans.profile(user.id).isPresent(), access.subscribed(user), access.admin(user));
    }

    @GetMapping("/me/export")
    ResponseEntity<Map<String, Object>> export(@AuthenticationPrincipal String userId) {
        User user = find(userId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("email", user.email);
        data.put("createdAt", user.createdAt);
        data.put("consentAt", user.consentAt);
        data.put("profile", plans.profile(user.id).orElse(null));
        data.put("races", plans.races(user.id));
        data.put("workouts", plans.workouts(user.id));
        data.put("activities", activities.list(user.id));
        data.put("results", progress.results(user.id));
        data.put("coach", coach.status(user.id).messages());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ttrainer-donnees.json\"")
                .body(data);
    }

    /** Supprime le compte et, en cascade, toutes ses données. */
    @PostMapping("/me/delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal String userId, @Valid @RequestBody Deletion body, HttpServletRequest request) {
        User user = find(userId);
        limiter.hit("delete:" + userId, 10);
        if (!matches(body.password, user.passwordHash)) throw ApiException.invalid("Mot de passe incorrect.");
        users.deleteById(user.id);
        request.getSession().invalidate();
        SecurityContextHolder.clearContext();
    }

    @GetMapping("/calendar")
    Map<String, String> calendar(@AuthenticationPrincipal String userId) { return feed(find(userId)); }

    /** Invalide l'ancien lien d'abonnement. */
    @PostMapping("/calendar/rotate")
    Map<String, String> rotate(@AuthenticationPrincipal String userId) {
        User user = find(userId);
        user.calendarToken = newToken();
        return feed(users.save(user));
    }

    private static Map<String, String> feed(User user) { return Map.of("path", "/api/calendar/feed/" + user.calendarToken + ".ics"); }

    /** Le compte peut avoir été supprimé depuis un autre appareil alors que la session vit encore. */
    private User find(String userId) {
        return users.findById(Long.valueOf(userId)).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Reconnecte-toi."));
    }

    private boolean matches(String password, String hash) {
        return password.getBytes(StandardCharsets.UTF_8).length <= 72 && encoder.matches(password, hash);
    }

    private void open(User user, HttpServletRequest request, HttpServletResponse response) {
        if (request.getSession(false) != null) request.changeSessionId();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user.id.toString(), null, List.of()));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }

    private static String normalize(String email) { return email.trim().toLowerCase(Locale.ROOT); }

    private static String newToken() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
