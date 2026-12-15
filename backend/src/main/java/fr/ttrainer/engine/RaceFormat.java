package fr.ttrainer.engine;

/** Caractéristiques d'entraînement de chaque format. Volumes en minutes par semaine, parts en fraction du volume. */
public enum RaceFormat {
    RUN_5K(5000, 2, 1, 6, v(180, 270, 400), 75, 0, 0, 0),
    RUN_10K(10000, 2, 1, 8, v(210, 300, 450), 90, 0, 0, 0),
    HALF_MARATHON(21097, 2, 1, 12, v(240, 330, 480), 120, 0, 0, 0),
    MARATHON(42195, 3, 2, 14, v(270, 390, 560), 165, 0, 0, 0),
    /** Distance libre : la méthode vient du format standard le plus proche. */
    RUN_OTHER(0, 0, 0, 0, v(0, 0, 0), 0, 0, 0, 0),
    TRI_S(25750, 2, 1, 8, v(270, 390, 540), 60, 90, .22, .43),
    TRI_M(51500, 2, 1, 12, v(330, 480, 660), 80, 150, .20, .45),
    TRI_L(112997, 2, 2, 16, v(480, 630, 840), 115, 210, .17, .50),
    TRI_XL(226195, 3, 3, 24, v(600, 780, 1020), 150, 330, .15, .55);

    public final int distanceM;
    public final int taperWeeks;
    public final int recoveryWeeks;
    public final int recommendedWeeks;
    private final int[] peakMinutes;
    public final int longRunCap;
    public final int longBikeCap;
    public final double swimShare;
    public final double bikeShare;

    RaceFormat(int distanceM, int taperWeeks, int recoveryWeeks, int recommendedWeeks, int[] peakMinutes,
               int longRunCap, int longBikeCap, double swimShare, double bikeShare) {
        this.distanceM = distanceM;
        this.taperWeeks = taperWeeks;
        this.recoveryWeeks = recoveryWeeks;
        this.recommendedWeeks = recommendedWeeks;
        this.peakMinutes = peakMinutes;
        this.longRunCap = longRunCap;
        this.longBikeCap = longBikeCap;
        this.swimShare = swimShare;
        this.bikeShare = bikeShare;
    }

    private static int[] v(int... values) { return values; }

    public boolean triathlon() { return bikeShare > 0; }

    public int peakMinutes(Level level) { return peakMinutes[level.ordinal()]; }

    public static RaceFormat closestRun(int distanceM) {
        if (distanceM <= 7500) return RUN_5K;
        if (distanceM <= 15000) return RUN_10K;
        if (distanceM <= 30000) return HALF_MARATHON;
        return MARATHON;
    }
}
