package fr.ttrainer.coach;

import java.util.List;
import java.util.Map;

/**
 * Le modèle d'IA derrière le coach. Une implémentation par fournisseur (Claude aujourd'hui, Gemini ensuite) :
 * chacune gère son format de requête et sa boucle d'appels d'outils ; le reste de l'app n'en dépend pas.
 */
public interface CoachModel {
    /** Un message déjà échangé : {@code role} vaut "user" ou "assistant". */
    record Turn(String role, String text) {}

    /** Un outil que le modèle peut appeler. {@code schema} : JSON Schema de ses paramètres. */
    record Tool(String name, String description, Map<String, Object> schema) {}

    /** Exécute un appel d'outil. Lève {@link ToolError} pour renvoyer une erreur que le modèle peut corriger. */
    interface Tools {
        String call(String name, Map<String, Object> input) throws ToolError;
    }

    class ToolError extends Exception {
        public ToolError(String message) { super(message); }
    }

    /** Réponse finale du modèle, après tous ses appels d'outils. */
    String reply(String system, List<Turn> history, String message, List<Tool> tools, Tools executor);
}
