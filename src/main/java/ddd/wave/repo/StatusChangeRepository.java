package ddd.wave.repo;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import ddd.wave.entity.StatusChange;

public interface StatusChangeRepository extends JpaRepository<StatusChange, Long> {
	List<StatusChange> findByProjectIdOrderByChangedAtDesc(Long projectId);
	List<StatusChange> findByKindAndTargetIdOrderByChangedAtDesc(String kind, Long targetId);
	java.util.Optional<StatusChange> findFirstByKindAndTargetIdAndEnabledOrderByChangedAtDesc(String kind, Long targetId, boolean enabled);
}
