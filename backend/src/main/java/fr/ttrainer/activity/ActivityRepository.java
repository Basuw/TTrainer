package fr.ttrainer.activity;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;

public interface ActivityRepository extends JpaRepository<Activity, Long> {
    List<Activity> findByUserIdOrderByStartTimeDesc(long userId);

    List<Activity> findByUserIdAndStartTimeAfterOrderByStartTime(long userId, Instant after);

    @Modifying
    @Query("delete from Activity a where a.userId = :userId")
    void deleteAllOf(long userId);
}
