package fr.ttrainer.engine;

/** Zones d'intensité, de la récupération (Z1) à la puissance aérobie (Z5), plus l'allure de course. */
public enum Zone {
    Z1("2/10"), Z2("3-4/10"), Z3("5-6/10"), Z4("7-8/10"), Z5("9/10"), RACE("allure objectif");

    public final String rpe;

    Zone(String rpe) { this.rpe = rpe; }
}
