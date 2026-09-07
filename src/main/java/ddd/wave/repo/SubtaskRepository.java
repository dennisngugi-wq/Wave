package ddd.wave.repo;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ddd.wave.entity.Subtask;
import ddd.wave.util.SubTaskStatus;

@Repository
public interface SubtaskRepository extends JpaRepository<Subtask, Long> {

	List<Subtask> findBySubTaskStatus(SubTaskStatus subTaskStatus);

	Page<Subtask> findByTasks_Id(Long taskId, Pageable pageable);

	List<Subtask> findByTasks_Id(Long taskId);

	List<Subtask> findByEmployees_Id(Long employeeId);

	List<Subtask> findByEmployees_IdAndSubTaskStatus(Long employeeId, SubTaskStatus subTaskStatus);

	Subtask findBySubtaskName(String subtaskName);

	@Query("""
			    SELECT s
			    FROM Subtask s
			    JOIN s.supervisors sup
			    WHERE sup.username = :username
			""")
	List<Subtask> findAllBySupervisorUsername(@Param("username") String username);

	@Query("""
			    SELECT DISTINCT s
			    FROM Subtask s
			    JOIN s.tasks t
			    JOIN t.projects p
			    WHERE LOWER(s.subtaskName) LIKE LOWER(CONCAT('%', :term, '%'))
			       OR LOWER(t.taskName) LIKE LOWER(CONCAT('%', :term, '%'))
			       OR LOWER(p.projectName) LIKE LOWER(CONCAT('%', :term, '%'))
			       OR LOWER(p.office) LIKE LOWER(CONCAT('%', :term, '%'))
			""")
	Page<Subtask> searchBySubTaskNameProjectNameTaskNameOrOffice(@Param("term") String term, Pageable pageable);

	@Query("""
			    SELECT s
			    FROM Subtask s
			    WHERE s.subtaskName NOT IN :excludedNames
			""")
	List<Subtask> findAllBySubtaskNameNotIn(@Param("excludedNames") List<String> excludedNames);

	@Query("""
			    SELECT s
			    FROM Subtask s
			    JOIN s.employees e
			    WHERE e.id = :employeeId
			""")
	Page<Subtask> findAllByEmployeeId(@Param("employeeId") Long employeeId, Pageable pageable);

	@Query("""
			    SELECT s FROM Subtask s
			    LEFT JOIN FETCH s.employees
			    WHERE s.id = :id
			""")
	Optional<Subtask> findByIdWithEmployees(@Param("id") Long id);

	List<Subtask> findByIsTargetsManagedTrue();

	List<Subtask> findBySubtaskNameIn(List<String> defaultSubtaskNames);
}
