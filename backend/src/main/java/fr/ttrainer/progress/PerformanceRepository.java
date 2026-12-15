package fr.ttrainer.progress;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PerformanceRepository extends JpaRepository<Performance, Long> {
    List<Performance> findByUserIdOrderByDateDesc(long userId);

    Optional<Performance> findByIdAndUserId(long id, long userId);
}
