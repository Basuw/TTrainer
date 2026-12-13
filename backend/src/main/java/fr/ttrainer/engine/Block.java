package fr.ttrainer.engine;

import java.util.List;

public record Block(int repeat, List<Step> steps) {
    public int totalSec() { return repeat * steps.stream().mapToInt(Step::durationSec).sum(); }

    public int totalM() { return repeat * steps.stream().mapToInt(s -> s.distanceM() == null ? 0 : s.distanceM()).sum(); }
}
