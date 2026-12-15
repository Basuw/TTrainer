package fr.ttrainer.plan;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface WorkoutRepository extends JpaRepository<Workout, Long> {
    List<Workout> findByUserIdOrderByDateAscIdAsc(long userId);

    Optional<Workout> findByIdAndUserId(long id, long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Workout w where w.userId = :userId and w.date >= :from and w.status = fr.ttrainer.plan.Workout.Status.PLANNED and w.locked = false")
    void deleteUpcoming(long userId, LocalDate from);
}
