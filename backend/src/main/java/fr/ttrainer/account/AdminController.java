package fr.ttrainer.account;

import fr.ttrainer.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/** Espace administrateur (ADMIN_EMAIL) : voir les comptes et leur offrir l'abonnement. Pour tout autre compte : 404. */
@RestController
@RequestMapping("/api/admin")
class AdminController {
    record Account(long id, String email, Instant createdAt, LocalDate subscribedUntil, boolean subscribed, boolean admin) {}

    /** {@code until} : dernier jour d'abonnement, inclus ; null pour le retirer. */
    record Subscription(LocalDate until) {}

    private final UserRepository users;
    private final Access access;
    private final Clock clock;

    AdminController(UserRepository users, Access access, Clock clock) {
        this.users = users;
        this.access = access;
        this.clock = clock;
    }

    // shortcut: tous les comptes d'un coup, triés par e-mail ; ajouter recherche et pagination au-delà de quelques milliers.
    @GetMapping("/users")
    List<Account> users(@AuthenticationPrincipal String userId) {
        check(userId);
        return users.findAll().stream().sorted(Comparator.comparing(u -> u.email)).map(this::account).toList();
    }

    @PutMapping("/users/{id}/subscription")
    @Transactional
    Account subscribe(@AuthenticationPrincipal String userId, @PathVariable long id, @RequestBody Subscription body) {
        check(userId);
        LocalDate today = LocalDate.now(clock);
        if (body.until() != null && (body.until().isBefore(today) || body.until().isAfter(today.plusYears(10)))) {
            throw ApiException.invalid("Choisis une fin d'abonnement entre aujourd'hui et dans 10 ans.");
        }
        User user = users.findById(id).orElseThrow(() -> ApiException.notFound("Ce compte n'existe plus. Recharge la page."));
        user.subscribedUntil = body.until();
        return account(user);
    }

    private void check(String userId) {
        if (!access.admin(Long.parseLong(userId))) throw new ApiException(HttpStatus.NOT_FOUND, "Page introuvable.");
    }

    private Account account(User u) {
        return new Account(u.id, u.email, u.createdAt, u.subscribedUntil, access.subscribed(u), access.admin(u));
    }
}
