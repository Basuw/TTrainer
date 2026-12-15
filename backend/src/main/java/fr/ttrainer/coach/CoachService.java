package fr.ttrainer.coach;

import fr.ttrainer.account.RateLimiter;
import fr.ttrainer.activity.ActivityService;
import fr.ttrainer.common.ApiException;
import fr.ttrainer.plan.PlanService;
import fr.ttrainer.progress.ProgressService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Le coach : un échange = le message de l'athlète, la réponse et les changements faits sur le plan.
 * Pas de transaction autour de l'appel au modèle (il peut durer) : chaque changement est enregistré par PlanService.
 */
@Service
public class CoachService {
    private static final Logger LOG = LoggerFactory.getLogger(CoachService.class);
    private static final int HISTORY = 20; // messages renvoyés au modèle ; les plus anciens restent affichés
    private static final JsonMapper JSON = JsonMapper.shared();

    public record Message(long id, String role, String content, List<CoachTools.Action> actions, Instant createdAt) {
        static Message of(CoachMessage m) {
            return new Message(m.id, m.role, m.content, JSON.readValue(m.actions, new TypeReference<>() {}), m.createdAt);
        }
    }

    public record Status(boolean enabled, List<Message> messages) {}

    private final CoachMessageRepository messages;
    private final PlanService plans;
    private final ActivityService activities;
    private final ProgressService progress;
    private final RateLimiter limiter;
    private final Clock clock;
    private final CoachModel model;

    CoachService(CoachMessageRepository messages, PlanService plans, ActivityService activities, ProgressService progress, RateLimiter limiter,
                 Clock clock, ObjectProvider<CoachModel> model) {
        this.messages = messages;
        this.plans = plans;
        this.activities = activities;
        this.progress = progress;
        this.limiter = limiter;
        this.clock = clock;
        this.model = model.getIfAvailable();
    }

    @Transactional(readOnly = true)
    public Status status(long userId) {
        List<Message> list = messages.findByUserIdOrderByIdDesc(userId, Limit.of(100)).reversed().stream().map(Message::of).toList();
        return new Status(model != null, list);
    }

    public List<Message> send(long userId, String text) {
        if (model == null) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Le coach n'est pas activé sur ce serveur : il manque la clé d'API.");
        if (text == null || text.isBlank() || text.length() > 2000) throw ApiException.invalid("Écris un message de 2000 caractères au plus.");
        limiter.hit("coach:" + userId, 20);
        var profile = plans.profile(userId).orElseThrow(() -> ApiException.invalid("Remplis d'abord ton profil."));
        LocalDate today = LocalDate.now(clock);
        List<CoachModel.Turn> history = messages.findByUserIdOrderByIdDesc(userId, Limit.of(HISTORY)).reversed().stream()
                .map(m -> new CoachModel.Turn(m.role, m.content)).toList();
        // L'historique commence toujours par un message de l'athlète.
        if (!history.isEmpty() && !"user".equals(history.getFirst().role())) history = history.subList(1, history.size());
        String context = CoachContext.build(today, profile, plans.races(userId), plans.workouts(userId), activities.list(userId),
                progress.results(userId), clock.getZone());
        CoachTools tools = new CoachTools(plans, userId, today);
        String reply;
        try {
            reply = model.reply(CoachContext.SYSTEM, history, context + "\n\n" + text.trim(), CoachTools.SPECS, tools);
        } catch (RuntimeException e) {
            LOG.warn("Le coach n'a pas répondu", e);
            if (tools.actions.isEmpty()) throw new ApiException(HttpStatus.BAD_GATEWAY, "Le coach ne répond pas pour le moment. Réessaie dans un instant.");
            reply = "Je n'ai pas pu terminer ma réponse, mais j'ai déjà fait ces changements.";
        }
        if (reply.isBlank()) reply = tools.actions.isEmpty() ? "Je n'ai rien à ajouter." : "C'est fait.";
        return List.of(save(userId, "user", text.trim(), List.of()), save(userId, "assistant", reply, tools.actions));
    }

    @Transactional
    public void clear(long userId) { messages.deleteAllOf(userId); }

    private Message save(long userId, String role, String content, List<CoachTools.Action> actions) {
        CoachMessage m = new CoachMessage();
        m.userId = userId;
        m.createdAt = clock.instant();
        m.role = role;
        m.content = content;
        m.actions = JSON.writeValueAsString(actions);
        return Message.of(messages.save(m));
    }
}
