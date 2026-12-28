package ddd.wave.repo;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import ddd.wave.entity.ProjectRevenue;

public interface ProjectRevenueRepository extends JpaRepository<ProjectRevenue, Long> {
	List<ProjectRevenue> findByProjectIdOrderByMonthDesc(Long projectId);
}
