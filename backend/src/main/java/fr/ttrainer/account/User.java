package fr.ttrainer.account;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "app_user")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public String email;
    public String passwordHash;
    public String calendarToken;
    public Instant consentAt;
    public Instant createdAt;
    /** Fin de l'abonnement, incluse ; null sans abonnement. */
    public LocalDate subscribedUntil;
    public LocalDate coachDay;
    public int coachCount;
}
