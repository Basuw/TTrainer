package fr.ttrainer.engine;

import java.util.List;

/** Un bloc d'une séance libre, répété {@code repeat} fois (ex. 6 × 400 m vite + 1 min trot). */
public record CustomBlock(int repeat, List<CustomStep> steps) {}
