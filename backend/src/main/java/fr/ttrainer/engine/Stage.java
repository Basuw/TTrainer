package fr.ttrainer.engine;

/**
 * Où en est la semaine dans sa phase : sert à faire progresser les séances clés et à varier les séances.
 *
 * @param week    rang de la semaine dans la phase, à partir de 0
 * @param weeks   nombre de semaines de la phase
 * @param lighter semaine allégée : la progression redescend d'un cran
 * @param turn    nombre de semaines normales déjà faites dans la phase : fait tourner les séances clés sans en sauter une
 */
record Stage(Phase phase, int week, int weeks, boolean lighter, int turn) {
    Stage(Phase phase, int week, int weeks, boolean lighter) { this(phase, week, weeks, lighter, week); }

    /** Cran de progression parmi {@code rungs}, du premier (début de phase) au dernier (fin de phase). */
    int rung(int rungs) {
        int top = rungs - 1;
        int rung = weeks <= 1 ? top / 2 : (int) Math.round((double) week / (weeks - 1) * top);
        return Math.clamp(rung - (lighter ? 1 : 0), 0, top);
    }

    boolean gentle() { return lighter || phase == Phase.RECOVERY; }
}
