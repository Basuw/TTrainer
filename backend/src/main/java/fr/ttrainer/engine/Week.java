package fr.ttrainer.engine;

import java.time.LocalDate;

public record Week(LocalDate start, Phase phase, boolean lighter, int plannedMinutes, long goalId) {}
