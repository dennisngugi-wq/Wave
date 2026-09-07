package ddd.wave.repo;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.entity.Employee;
import ddd.wave.entity.Productivity;
import ddd.wave.entity.Subtask;
import jakarta.persistence.QueryHint;

public interface ProductivityRepository extends JpaRepository<Productivity, Long> {

	Page<Productivity> findByEmployee(Employee employee, Pageable pageable);

	boolean existsByEmployeeAndDate(Employee employee, LocalDate date);

	@QueryHints(@QueryHint(name = org.hibernate.jpa.QueryHints.HINT_FLUSH_MODE, value = "COMMIT"))
	List<Productivity> findBySubtask(Subtask sub);

	List<Productivity> findBySubtaskId(Long subtaskId);

	@Modifying
	@Transactional
	@Query("delete from Productivity p where p.subtask.id = :subtaskId")
	int deleteBySubtaskId(@Param("subtaskId") Long subtaskId);

	List<Productivity> findByEmployeeIdAndSubtaskIdAndDateBetween(Long employeeId, Long subtaskId, LocalDate start,
			LocalDate end);

	List<Productivity> findBySubtaskIdAndDateBetween(Long subtaskId, LocalDate start, LocalDate end);

	List<Productivity> findByAffectedSubtaskIdAndDateBetween(Long affectedSubtaskId, LocalDate start, LocalDate end);

	Page<Productivity> findByAffectedSubtaskIdAndDateBetween(Long affectedSubtaskId, LocalDate start, LocalDate end,
			Pageable pageable);

	// This will filter by Id
	List<Productivity> findByEmployeeIdAndAffectedSubtaskIdAndDateBetween(Long employeeId, Long affectedSubtaskId,
			LocalDate start, LocalDate end);

}
