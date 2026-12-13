package fr.ttrainer.engine;

/** Modèle de Daniels et Gilbert : d'une performance vers des allures d'entraînement et des temps prédits. */
public final class Paces {
    private Paces() {}

    /** Coût en oxygène (ml/kg/min) à une vitesse en m/min. */
    private static double cost(double v) { return -4.60 + 0.182258 * v + 0.000104 * v * v; }

    /** Part de VO2max soutenable pendant t minutes. */
    private static double sustainable(double t) {
        return 0.8 + 0.1894393 * Math.exp(-0.012778 * t) + 0.2989558 * Math.exp(-0.1932605 * t);
    }

    public static double vdot(int distanceM, int timeSec) {
        double t = timeSec / 60.0;
        return cost(distanceM / t) / sustainable(t);
    }

    /** Allure en s/km à une fraction de VO2max. */
    public static int secPerKm(double vdot, double fraction) {
        double a = 0.000104, b = 0.182258, c = -4.60 - vdot * fraction;
        double v = (-b + Math.sqrt(b * b - 4 * a * c)) / (2 * a);
        return (int) Math.round(60000 / v);
    }

    public static int predictSec(double vdot, int distanceM) {
        double lo = distanceM / 500.0, hi = distanceM / 40.0; // minutes
        for (int i = 0; i < 60; i++) {
            double mid = (lo + hi) / 2;
            if (cost(distanceM / mid) / sustainable(mid) > vdot) lo = mid; else hi = mid;
        }
        return (int) Math.round(hi * 60);
    }
}
