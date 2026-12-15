package fr.ttrainer.engine;

/**
 * @param durationSec durée prescrite, ou estimée quand {@code byDistance} est vrai
 * @param low         borne basse de la cible ; pour une allure, c'est la plus rapide
 * @param exercise    exercice de renforcement de la base {@link Exercises}, pour afficher ses conseils
 */
public record Step(String label, Zone zone, int durationSec, Integer distanceM, boolean byDistance,
                   Metric metric, Integer low, Integer high, Integer hrLow, Integer hrHigh, String rpe, String exercise) {

    public Step(String label, Zone zone, int durationSec, Integer distanceM, boolean byDistance,
                Metric metric, Integer low, Integer high, Integer hrLow, Integer hrHigh, String rpe) {
        this(label, zone, durationSec, distanceM, byDistance, metric, low, high, hrLow, hrHigh, rpe, null);
    }
}
