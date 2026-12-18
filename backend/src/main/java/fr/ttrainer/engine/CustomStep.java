package fr.ttrainer.engine;

/**
 * Une étape d'une séance écrite à la main ou par le coach. Les cibles (allure, watts, FC) viennent du profil.
 *
 * @param meters distance de l'étape (course, vélo, natation) ; null : l'étape se fait au temps ({@code seconds})
 */
public record CustomStep(String label, Zone zone, int seconds, Integer meters) {
    public CustomStep(String label, Zone zone, int seconds) { this(label, zone, seconds, null); }
}
