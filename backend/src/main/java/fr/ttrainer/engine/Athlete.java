package fr.ttrainer.engine;

import java.time.DayOfWeek;
import java.util.Set;

/** Les repères (performance, FTP, CSS, FC max) sont facultatifs : sans eux, les séances se règlent au ressenti. */
public record Athlete(Level level, int weeklyMinutes, int maxWeeklyMinutes, Set<DayOfWeek> days, DayOfWeek longDay,
                      Integer refDistanceM, Integer refTimeSec, Integer ftp, Integer cssSec, Integer maxHr) {}
