package fr.ttrainer.engine;

/** Réglage d'une semaine après le bilan de la précédente. Sans réglage, le volume progresse normalement. */
public enum Adjust {
    /** Même volume que la semaine d'avant : pas de progression. */
    HOLD,
    /** Pas de progression et une semaine allégée de 20 %. */
    EASE
}
