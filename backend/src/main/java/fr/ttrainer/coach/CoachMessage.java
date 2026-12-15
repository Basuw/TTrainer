package fr.ttrainer.coach;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

import java.time.Instant;

@Entity
public class CoachMessage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    public Instant createdAt;
    /** "user" ou "assistant". */
    public String role;
    public String content;
    /** Les changements faits sur le plan pendant ce message, en JSON. */
    public String actions = "[]";
}
