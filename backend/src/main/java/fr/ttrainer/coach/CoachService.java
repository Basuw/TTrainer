package fr.ttrainer.coach;

import fr.ttrainer.account.Access;
import fr.ttrainer.account.RateLimiter;
import fr.ttrainer.activity.ActivityService;
import fr.ttrainer.common.ApiException;
import fr.ttrainer.plan.Dto.WeekReviewDto;
import fr.ttrainer.plan.PlanService;
import fr.ttrainer.progress.ProgressService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Le coach : un échange = le message de l'athlète, la réponse et les changements faits sur le plan.
 * Pas de transaction autour de l'appel au modèle (il peut durer) : chaque changement est enregistré par PlanService.
 */
@Service
public class CoachService {
    private static final Logger LOG = LoggerFactory.getLogger(CoachService.class);
    private static final int HISTORY = 20; // messages renvoyés au modèle ; les plus anciens restent affichés
    private static final int REVIEW_DAYS = 7; // la relecture du bilan ne touche que la semaine qui vient
    private static final JsonMapper JSON = JsonMapper.shared();

    public record Message(long id, String role, String content, List<CoachTools.Action> actions, Instant createdAt) {
        static Message of(CoachMessage m) {
            return new Message(m.id, m.role, m.content, JSON.readValue(m.actions, new TypeReference<>() {}), m.createdAt);
        }
    }

    /**
     * @param enabled le serveur a une clé d'API
     * @param subscribed le compte a l'abonnement (le coach lui est ouvert)
     * @param remainingToday messages encore possibles aujourd'hui ; null pour l'administrateur, sans limite
     */
    public record Status(boolean enabled, boolean subscribed, Integer remainingToday, List<Message> messages) {}

    private final CoachMessageRepository messages;
    private final PlanService plans;
    private final ActivityService activities;
    private final ProgressService progress;
    private final RateLimiter limiter;
    private final Clock clock;
    private final CoachModel model;
    private final Access access;
    private final int dailyMessages;

    CoachService(CoachMessageRepository messages, PlanService plans, ActivityService activities, ProgressService progress, RateLimiter limiter,
                 Clock clock, ObjectProvider<CoachModel> model, Access access, @Value("${ttrainer.coach.daily-messages:20}") int dailyMessages) {
        this.access = access;
        this.dailyMessages = dailyMessages;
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
        boolean admin = access.admin(userId);
        return new Status(model != null, access.subscribed(userId), admin ? null : Math.max(0, dailyMessages - access.coachToday(userId)), list);
    }

    public List<Message> send(long userId, String text) {
        if (model == null) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Le coach n'est pas activé sur ce serveur : il manque la clé d'API.");
        if (text == null || text.isBlank() || text.length() > 2000) throw ApiException.invalid("Écris un message de 2000 caractères au plus.");
        if (!access.subscribed(userId)) throw new ApiException(HttpStatus.FORBIDDEN, "Le coach IA fait partie de l'abonnement.");
        if (!access.admin(userId)) {
            limiter.hit("coach:" + userId, 10); // rafale : 10 messages par quart d'heure
            if (!access.useCoach(userId, dailyMessages)) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Tu as envoyé " + dailyMessages + " messages au coach aujourd'hui. Reviens demain.");
            }
        }
        var profile = plans.profile(userId).orElseThrow(() -> ApiException.invalid("Remplis d'abord ton profil."));
        LocalDate today = LocalDate.now(clock);
        // Deux messages du coach peuvent se suivre (relecture du bilan) : l'API attend des tours alternés, on les fusionne.
        List<CoachModel.Turn> history = new ArrayList<>();
        for (CoachMessage m : messages.findByUserIdOrderByIdDesc(userId, Limit.of(HISTORY)).reversed()) {
            if (!history.isEmpty() && history.getLast().role().equals(m.role)) {
                history.set(history.size() - 1, new CoachModel.Turn(m.role, history.getLast().text() + "\n\n" + m.content));
            } else {
                history.add(new CoachModel.Turn(m.role, m.content));
            }
        }
        // L'historique commence toujours par un message de l'athlète.
        if (!history.isEmpty() && !"user".equals(history.getFirst().role())) history = history.subList(1, history.size());
        String context = CoachContext.build(today, profile, plans.races(userId), plans.workouts(userId), activities.list(userId),
                progress.results(userId), clock.getZone(), plans.health(userId));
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

    /**
     * Relecture de la semaine qui commence, juste après le bilan : un appel, changements limités aux 7 prochains jours,
     * hors quota. Le message va dans le chat. Rien sans clé, sans abonnement, ou si le modèle échoue sans rien changer.
     */
    public Message reviewWeek(long userId, WeekReviewDto review) {
        if (model == null || review.message() == null || !access.subscribed(userId)) return null;
        var profile = plans.profile(userId).orElse(null);
        if (profile == null) return null;
        LocalDate today = LocalDate.now(clock);
        String context = CoachContext.build(today, profile, plans.races(userId), plans.workouts(userId), activities.list(userId),
                progress.results(userId), clock.getZone(), plans.health(userId));
        String ask = """
                <bilan_automatique>
                Message envoyé par l'app, pas par l'athlète. %s
                </bilan_automatique>
                Relis les séances des 7 prochains jours avec ce bilan et les ressentis notés. Le volume de la semaine est déjà réglé :
                ne change une séance que pour une vraie raison (douleur, fatigue, séance clé ratée à replacer) ; sinon ne change rien.
                Puis écris à l'athlète 3 phrases au plus : le bilan, et ce que tu as changé s'il y a lieu.""".formatted(review.message());
        CoachTools tools = new CoachTools(plans, userId, today, REVIEW_DAYS);
        String reply;
        try {
            reply = model.reply(CoachContext.SYSTEM, List.of(), context + "\n\n" + ask, CoachTools.SPECS, tools);
        } catch (RuntimeException e) {
            LOG.warn("Le coach n'a pas relu la semaine", e);
            if (tools.actions.isEmpty()) return null;
            reply = "J'ai ajusté ta semaine après ton bilan.";
        }
        return save(userId, "assistant", reply.isBlank() ? review.message() : reply, tools.actions);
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
