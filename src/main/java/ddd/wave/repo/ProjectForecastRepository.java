package ddd.wave.repo;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import ddd.wave.entity.ProjectForecast;

public interface ProjectForecastRepository extends JpaRepository<ProjectForecast, Long> {
	List<ProjectForecast> findByProjectIdOrderByMonthAsc(Long projectId);
}
