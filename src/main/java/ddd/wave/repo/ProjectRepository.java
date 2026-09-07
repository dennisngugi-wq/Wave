package ddd.wave.repo;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ddd.wave.entity.Project;
import ddd.wave.entity.Task;
import ddd.wave.util.SubTaskStatus;

@Repository
public interface ProjectRepository extends JpaRepository<Project, Long> {
	List<Project> findBySubTaskStatus(SubTaskStatus subTaskStatus);

	Page<Project> findByClientId(Long clientId, Pageable pageable);

	Optional<Project> findByProjectCode(String projectCode);

	@Query("""
			    SELECT p
			      FROM Project p
			     WHERE p.client.id = :clientId
			       AND (
			              LOWER(p.projectName)   LIKE LOWER(CONCAT('%', :term, '%'))
			           OR CAST(p.projectCode AS string) LIKE CONCAT('%', :term, '%')
			           OR LOWER(p.office)        LIKE LOWER(CONCAT('%', :term, '%'))
			       )
			""")
	Page<Project> searchByNameCodeOrOffice(@Param("term") String term, @Param("clientId") Long clientId,
			Pageable pageable);

	@Query("""
			   SELECT p
			     FROM Project p
			    WHERE LOWER(p.projectName)   LIKE LOWER(CONCAT('%', :term, '%'))
			       OR CAST(p.projectCode AS string) LIKE CONCAT('%', :term, '%')
			       OR LOWER(p.office)        LIKE LOWER(CONCAT('%', :term, '%'))
			""")
	Page<Project> searchByNameCodeOrOffice(@Param("term") String term, Pageable pageable);

	@Query("""
			    SELECT t
			      FROM Project p
			      JOIN p.tasks t
			     WHERE p.id = :projectId
			       AND LOWER(t.taskName) = LOWER(:taskName)
			""")
	List<Task> findTasksByProjectIdAndTaskName(@Param("projectId") Long projectId, @Param("taskName") String taskName);

	@Query("""
			    SELECT t
			      FROM Project p
			      JOIN p.tasks t
			     WHERE p.projectCode = :code
			       AND LOWER(t.taskName) = LOWER(:taskName)
			""")
	List<Task> findTasksByProjectCodeAndTaskName(@Param("code") String code, @Param("taskName") String taskName);

	/**
	 * Fuzzy search tasks within a project by name substring.
	 */
	@Query("""
			    SELECT t
			      FROM Project p
			      JOIN p.tasks t
			     WHERE p.id = :projectId
			       AND LOWER(t.taskName) LIKE LOWER(CONCAT('%', :term, '%'))
			""")
	List<Task> searchTasksByProjectAndName(@Param("projectId") Long projectId, @Param("term") String term,
			Pageable pageable);
	
	Page<Project> findByArchivedFalse(Pageable pageable);
	Page<Project> findByArchivedTrue(Pageable pageable);
	Page<Project> findByClientIdAndArchivedFalse(Long clientId, Pageable pageable);

}
