package ddd.wave.repo;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.PerformanceScore;

public interface PerformanceScoreRepository extends JpaRepository<PerformanceScore, Long> {
	List<PerformanceScore> findByProjectIdAndScoreMonth(Long projectId, String month);
	Optional<PerformanceScore> findByEmployeeIdAndProjectIdAndScoreMonth(Long employeeId, Long projectId, String month);
	List<PerformanceScore> findByEmployeeIdOrderByScoreMonthDesc(Long employeeId);
}
