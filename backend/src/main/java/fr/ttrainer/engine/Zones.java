package fr.ttrainer.engine;

import java.util.List;

/**
 * Zones choisies par l'athlète, de Z1 à Z5 ; une mesure absente (null) garde le calcul depuis les repères du profil.
 *
 * @param run  allure en s/km ; {@code low} est la plus rapide
 * @param bike puissance en watts
 * @param swim allure en s/100 m ; {@code low} est la plus rapide
 * @param hr   fréquence cardiaque en battements par minute, tous sports
 */
public record Zones(List<Range> run, List<Range> bike, List<Range> swim, List<Range> hr) {
    public record Range(int low, int high) {}

    public static final Zones NONE = new Zones(null, null, null, null);

    /** La zone choisie pour une séance de ce sport, ou null. */
    public Range of(Sport sport, Zone zone) {
        List<Range> list = switch (sport) {
            case RUN -> run;
            case BIKE -> bike;
            case SWIM -> swim;
            default -> null;
        };
        return pick(list, zone);
    }

    public Range hr(Zone zone) { return pick(hr, zone); }

    private static Range pick(List<Range> list, Zone zone) {
        return list == null || zone == null || zone == Zone.RACE ? null : list.get(zone.ordinal());
    }
}
