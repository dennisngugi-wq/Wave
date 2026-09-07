package ddd.wave.repo;

import ddd.wave.entity.TargetLevel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TargetLevelRepository extends JpaRepository<TargetLevel, Long> {
    Optional<TargetLevel> findByLevelName(String levelName);
}
