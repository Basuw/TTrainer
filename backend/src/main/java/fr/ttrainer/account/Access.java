package fr.ttrainer.account;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Droits d'un compte. L'abonnement ouvre le coach IA. L'administrateur (ADMIN_EMAIL) a l'abonnement
 * et passe outre les garde-fous : quota du coach, objectif impossible, temps maximum trop court.
 */
@Component
public class Access {
    private final UserRepository users;
    private final Clock clock;
    private final String adminEmail;

    Access(UserRepository users, Clock clock, @Value("${ttrainer.admin-email:}") String adminEmail) {
        this.users = users;
        this.clock = clock;
        this.adminEmail = adminEmail.trim().toLowerCase(Locale.ROOT);
    }

    public boolean admin(long userId) { return users.findById(userId).map(this::admin).orElse(false); }

    public boolean subscribed(long userId) { return users.findById(userId).map(this::subscribed).orElse(false); }

    /** Compte un message au coach. Faux si le quota du jour est atteint ; l'administrateur n'a pas de quota. */
    public boolean useCoach(long userId, int max) { return admin(userId) || users.countCoachMessage(userId, LocalDate.now(clock), max) == 1; }

    /** Messages envoyés au coach aujourd'hui. */
    public int coachToday(long userId) {
        return users.findById(userId).filter(u -> LocalDate.now(clock).equals(u.coachDay)).map(u -> u.coachCount).orElse(0);
    }

    boolean admin(User u) { return !adminEmail.isEmpty() && adminEmail.equals(u.email); }

    boolean subscribed(User u) { return admin(u) || u.subscribedUntil != null && !u.subscribedUntil.isBefore(LocalDate.now(clock)); }
}
