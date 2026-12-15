package fr.ttrainer.coach;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Choix du fournisseur d'IA. Sans clé d'API, aucun modèle : le coach est désactivé. */
@Configuration
class CoachConfig {
    @Bean
    @ConditionalOnExpression("!'${ttrainer.ai.api-key:}'.isBlank()")
    CoachModel coachModel(@Value("${ttrainer.ai.api-key}") String apiKey, @Value("${ttrainer.ai.model:claude-haiku-5-5}") String model) {
        // Pour Gemini : une autre implémentation de CoachModel, choisie ici selon une propriété ttrainer.ai.provider.
        return new ClaudeCoachModel(apiKey, model);
    }
}
