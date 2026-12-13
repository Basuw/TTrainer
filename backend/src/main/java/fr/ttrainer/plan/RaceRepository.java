package fr.ttrainer.plan;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

interface RaceRepository extends JpaRepository<Race, Long> {
    List<Race> findByUserIdOrderByDate(long userId);

    Optional<Race> findByIdAndUserId(long id, long userId);
}
