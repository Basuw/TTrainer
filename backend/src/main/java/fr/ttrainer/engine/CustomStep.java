package fr.ttrainer.engine;

/** Une étape d'une séance écrite à la main ou par le coach. Les cibles (allure, watts, FC) viennent du profil. */
public record CustomStep(String label, Zone zone, int seconds) {}
