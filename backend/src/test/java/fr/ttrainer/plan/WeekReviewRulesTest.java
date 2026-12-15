package fr.ttrainer.plan;

import fr.ttrainer.engine.Adjust;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WeekReviewRulesTest {
    @Test
    void reglageSelonLaSemainePassee() {
        assertNull(PlanService.adjust(0, 0, null), "rien de prévu : rien à juger");
        assertNull(PlanService.adjust(300, 270, 4.0), "90 % et en forme : on progresse");
        assertNull(PlanService.adjust(300, 240, null), "80 % pile : on progresse");
        assertEquals(Adjust.HOLD, PlanService.adjust(300, 200, null), "2 tiers : on maintient");
        assertEquals(Adjust.HOLD, PlanService.adjust(300, 300, 2.5), "tout fait mais forme moyenne basse");
        assertEquals(Adjust.EASE, PlanService.adjust(300, 120, null), "moins de la moitié : on allège");
        assertEquals(Adjust.EASE, PlanService.adjust(300, 300, 2.0), "forme mauvaise : on allège");
    }
}
