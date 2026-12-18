package fr.ttrainer.coach;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlockParam;
import com.anthropic.models.beta.messages.BetaTool;
import com.anthropic.models.beta.messages.BetaToolResultBlockParam;
import com.anthropic.models.beta.messages.BetaToolUseBlock;
import com.anthropic.models.beta.messages.MessageCreateParams;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Le coach avec Claude, par l'API Messages : la boucle d'appels d'outils tourne ici, sur ton serveur. */
class ClaudeCoachModel implements CoachModel {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ClaudeCoachModel.class);
    private static final int MAX_ROUNDS = 10; // garde-fou : au-delà, le modèle tourne en rond

    private final AnthropicClient client;
    private final String model;

    ClaudeCoachModel(String apiKey, String model) {
        this.client = AnthropicOkHttpClient.builder().apiKey(apiKey).build();
        this.model = model;
    }

    @Override
    public String reply(String system, List<Turn> history, String message, List<Tool> tools, Tools executor) {
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(16000L)
                // Le prompt système et les outils ne changent pas : mis en cache, ils coûtent beaucoup moins cher à chaque message.
                .systemOfBetaTextBlockParams(List.of(BetaTextBlockParam.builder().text(system)
                        .cacheControl(BetaCacheControlEphemeral.builder().build()).build()))
                .cacheControl(BetaCacheControlEphemeral.builder().build())
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.MEDIUM).build());
        // Si le modèle refuse pour une raison de sécurité, l'API réessaie avec un autre modèle. Haiku n'a pas ce repli.
        if (!model.contains("haiku")) params.fallbacksDefault().addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01);
        for (Tool t : tools) params.addTool(tool(t));
        for (Turn turn : history) {
            if ("user".equals(turn.role())) params.addUserMessage(turn.text());
            else params.addAssistantMessage(turn.text());
        }
        params.addUserMessage(message);

        for (int round = 0; round < MAX_ROUNDS; round++) {
            BetaMessage response = client.beta().messages().create(params.build());
            // Une ligne par appel facturé : de quoi suivre la consommation dans les logs.
            LOG.info("Appel IA {} : {} tokens en entrée (+ {} lus en cache, {} mis en cache), {} en sortie", model, response.usage().inputTokens(),
                    response.usage().cacheReadInputTokens().orElse(0L), response.usage().cacheCreationInputTokens().orElse(0L), response.usage().outputTokens());
            BetaStopReason stop = response.stopReason().orElse(null);
            if (BetaStopReason.REFUSAL.equals(stop)) return "Je ne peux pas t'aider sur ce point. Pose-moi une question sur ton entraînement.";
            params.addMessage(response);
            List<BetaToolUseBlock> calls = response.content().stream().flatMap(b -> b.toolUse().stream()).toList();
            if (calls.isEmpty() || !BetaStopReason.TOOL_USE.equals(stop)) return text(response);
            // Tous les résultats dans un seul message, comme l'API l'attend.
            List<BetaContentBlockParam> results = new ArrayList<>();
            for (BetaToolUseBlock call : calls) {
                String content;
                boolean error = false;
                try {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> input = call._input().convert(Map.class);
                    content = executor.call(call.name(), input);
                } catch (ToolError e) {
                    content = e.getMessage();
                    error = true;
                } catch (RuntimeException e) {
                    content = "Paramètres invalides : " + e.getMessage();
                    error = true;
                }
                results.add(BetaContentBlockParam.ofToolResult(BetaToolResultBlockParam.builder()
                        .toolUseId(call.id()).content(content).isError(error).build()));
            }
            params.addUserMessageOfContentBlockParams(results);
        }
        return "Je n'ai pas réussi à terminer. Reformule ta demande plus simplement.";
    }

    private static String text(BetaMessage response) {
        return response.content().stream().flatMap(b -> b.text().stream()).map(t -> t.text()).collect(Collectors.joining("\n\n")).trim();
    }

    @SuppressWarnings("unchecked")
    private static BetaTool tool(Tool t) {
        BetaTool.InputSchema.Builder schema = BetaTool.InputSchema.builder()
                .properties(JsonValue.from(t.schema().get("properties")));
        for (String name : (List<String>) t.schema().getOrDefault("required", List.of())) schema.addRequired(name);
        return BetaTool.builder().name(t.name()).description(t.description()).inputSchema(schema.build()).build();
    }
}
