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

	List<Productivity> findByDateOrderByStartTimeAsc(LocalDate date);

	/** Everyone with an entry for this subtask in the period. */
	@Query("select distinct p.employee from Productivity p where p.affectedSubtaskId = :subtaskId and p.date between :from and :to")
	List<Employee> findWhoLogged(@Param("subtaskId") Long subtaskId, @Param("from") LocalDate from, @Param("to") LocalDate to);

	Page<Productivity> findByEmployee(Employee employee, Pageable pageable);

	List<Productivity> findByEmployee_IdAndDateBetweenOrderByDateAscStartTimeAsc(Long employeeId, LocalDate from, LocalDate to);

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


	/** Per project and subtask between two dates: [project_id, subtask_id, entries, duration (ns), units]. */
	@Query(value = "select project_id, subtask_id, count(*), coalesce(sum(duration), 0), coalesce(sum(units_completed), 0) "
			+ "from productivity where date between :from and :to group by project_id, subtask_id", nativeQuery = true)
	List<Object[]> totalsByProjectAndSubtask(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
