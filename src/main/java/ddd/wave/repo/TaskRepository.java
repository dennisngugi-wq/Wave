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
import ddd.wave.entity.Task;

@Repository
public interface TaskRepository extends JpaRepository<Task, Long> {

	Optional<Task> findByTaskName(String taskName);

	@Query("""
			    SELECT t
			    FROM Task t
			    JOIN t.projects p
			    WHERE p.id = :projectId
			""")
	Page<Task> findByProjectId(@Param("projectId") Long projectId, Pageable pageable);
	
	@Query("""
		    SELECT t
		    FROM Task t
		    JOIN t.projects p
		    WHERE p.id = :projectId
		""")
		List<Task> findByProjectId(@Param("projectId") Long projectId);

	@Query("""
			    SELECT t
			    FROM Task t
			    JOIN t.projects p
			    WHERE LOWER(t.taskName) LIKE LOWER(CONCAT('%', :term, '%'))
			       OR LOWER(p.projectName) LIKE LOWER(CONCAT('%', :term, '%'))
			       OR LOWER(p.office) LIKE LOWER(CONCAT('%', :term, '%'))
			""")
	Page<Task> searchByTaskNameProjectNameOrOffice(@Param("term") String term, Pageable pageable);

	@Query("""
			    SELECT t
			    FROM Task t
			    JOIN t.managers pm
			    WHERE pm.username = :username
			""")
	Page<Task> findAllByProjectManagerUsername(@Param("username") String username, Pageable pageable);

	List<Task> findBytaskNameNot(String excludedtaskName);

	   @Query("""
			      SELECT s
			        FROM Task t
			        JOIN t.subtasks s
			       WHERE t.id = :taskId
			         AND LOWER(s.subtaskName) = LOWER(:subtaskName)
			    """)
			    List<Subtask> findSubtasksByTaskIdAndSubtaskName(
			        @Param("taskId") Long taskId,
			        @Param("subtaskName") String subtaskName
			    );

			    /**
			     * Fuzzy (substring) search of that task’s subtasks (case‐insensitive).
			     */
			    @Query("""
			      SELECT s
			        FROM Task t
			        JOIN t.subtasks s
			       WHERE t.id = :taskId
			         AND LOWER(s.subtaskName) LIKE LOWER(CONCAT('%', :term, '%'))
			    """)
			    List<Subtask> searchSubtasksByTaskIdAndName(
			        @Param("taskId") Long taskId,
			        @Param("term") String term
			    );

			    /**
			     * Paginated exact‐match (case‐insensitive) lookup.
			     */
			    @Query("""
			      SELECT s
			        FROM Task t
			        JOIN t.subtasks s
			       WHERE t.id = :taskId
			         AND LOWER(s.subtaskName) = LOWER(:subtaskName)
			    """)
			    Page<Subtask> findSubtasksByTaskIdAndSubtaskName(
			        @Param("taskId") Long taskId,
			        @Param("subtaskName") String subtaskName,
			        Pageable pageable
			    );

			    /**
			     * Paginated fuzzy search.
			     */
			    @Query("""
			      SELECT s
			        FROM Task t
			        JOIN t.subtasks s
			       WHERE t.id = :taskId
			         AND LOWER(s.subtaskName) LIKE LOWER(CONCAT('%', :term, '%'))
			    """)
			    Page<Subtask> searchSubtasksByTaskIdAndName(
			        @Param("taskId") Long taskId,
			        @Param("term") String term,
			        Pageable pageable
			    );
}
