package fr.ttrainer.engine;

import java.util.List;

public record Plan(List<Week> weeks, List<PlannedWorkout> workouts, List<String> warnings) {}
