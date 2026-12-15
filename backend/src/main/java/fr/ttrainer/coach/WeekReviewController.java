package fr.ttrainer.coach;

import fr.ttrainer.plan.Dto.WeekReviewDto;
import fr.ttrainer.plan.PlanService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Bilan de la semaine, appelé à l'ouverture de l'app : fait une fois par semaine, puis renvoyé tel quel. */
@RestController
class WeekReviewController {
    /**
     * @param created le bilan vient d'être fait : le plan a pu changer
     * @param coach   le message du coach qui a relu la semaine, s'il l'a fait maintenant
     */
    record Result(WeekReviewDto review, boolean created, CoachService.Message coach) {}

    private final PlanService plans;
    private final CoachService coach;

    WeekReviewController(PlanService plans, CoachService coach) {
        this.plans = plans;
        this.coach = coach;
    }

    @PostMapping("/api/week-review")
    ResponseEntity<Result> review(@AuthenticationPrincipal String user) {
        long id = Long.parseLong(user);
        // Hors transaction : l'appel au modèle peut durer, le bilan est déjà enregistré.
        return plans.reviewWeek(id)
                .map(r -> ResponseEntity.ok(new Result(r.review(), r.created(), r.created() ? coach.reviewWeek(id, r.review()) : null)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
