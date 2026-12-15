package fr.ttrainer.plan;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

interface WeekReviewRepository extends JpaRepository<WeekReview, Long> {
    Optional<WeekReview> findByUserIdAndWeekStart(long userId, LocalDate weekStart);

    List<WeekReview> findByUserIdAndAdjustNotNull(long userId);
}
