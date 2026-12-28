package ddd.wave.repo;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import ddd.wave.entity.CompletedUnit;

public interface CompletedUnitRepository extends JpaRepository<CompletedUnit, Long> {
	List<CompletedUnit> findByProjectId(Long projectId);
}
