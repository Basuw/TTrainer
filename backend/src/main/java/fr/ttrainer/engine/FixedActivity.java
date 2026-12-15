package fr.ttrainer.engine;

import java.time.DayOfWeek;

/**
 * Activité qui revient chaque semaine le même jour : une séance d'une discipline du plan (club de natation…),
 * de la musculation ou un autre sport ({@link Sport#OTHER}, hors charge du plan).
 */
public record FixedActivity(DayOfWeek day, Sport sport, String label, int minutes, Intensity intensity) {}
