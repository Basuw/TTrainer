package fr.ttrainer.engine;

/**
 * @param durationSec durée prescrite, ou estimée quand {@code byDistance} est vrai
 * @param low         borne basse de la cible ; pour une allure, c'est la plus rapide
 */
public record Step(String label, Zone zone, int durationSec, Integer distanceM, boolean byDistance,
                   Metric metric, Integer low, Integer high, Integer hrLow, Integer hrHigh, String rpe) {}
