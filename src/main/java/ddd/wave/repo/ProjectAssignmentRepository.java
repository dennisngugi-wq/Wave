package ddd.wave.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.ProjectAssignment;

public interface ProjectAssignmentRepository extends JpaRepository<ProjectAssignment, Long> {
	List<ProjectAssignment> findByProjectId(Long projectId);
	List<ProjectAssignment> findByEmployeeId(Long employeeId);
	boolean existsByProjectIdAndEmployeeId(Long projectId, Long employeeId);
	void deleteByProjectIdAndEmployeeId(Long projectId, Long employeeId);
}
