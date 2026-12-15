package fr.ttrainer.account;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);

    Optional<User> findByCalendarToken(String token);

    /** Sérialise les modifications du plan d'un même utilisateur. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> lockById(long id);

    /** Compte un message au coach si le quota du jour le permet, en une requête (pas de course entre deux envois). 0 : quota atteint. */
    @Transactional
    @Modifying
    @Query("""
            update User u set u.coachCount = case when u.coachDay = :today then u.coachCount + 1 else 1 end, u.coachDay = :today
            where u.id = :id and (u.coachDay is null or u.coachDay <> :today or u.coachCount < :max)""")
    int countCoachMessage(long id, LocalDate today, int max);
}
