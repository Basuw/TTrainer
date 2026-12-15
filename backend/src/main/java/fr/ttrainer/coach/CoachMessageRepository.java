package fr.ttrainer.coach;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

interface CoachMessageRepository extends JpaRepository<CoachMessage, Long> {
    List<CoachMessage> findByUserIdOrderByIdDesc(long userId, Limit limit);

    @Modifying
    @Query("delete from CoachMessage m where m.userId = :userId")
    void deleteAllOf(long userId);
}
