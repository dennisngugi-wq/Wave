package ddd.wave.repo;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import ddd.wave.entity.ProjectManager;

public interface ProjectManagerRepository extends JpaRepository<ProjectManager, Long> {

	@Query("""
			SELECT p
			  FROM ProjectManager p
			 WHERE LOWER(p.fullName)   LIKE LOWER(CONCAT('%', :query, '%'))
			    OR LOWER(p.username)   LIKE LOWER(CONCAT('%', :query, '%'))
			    OR LOWER(p.email)      LIKE LOWER(CONCAT('%', :query, '%'))
			""")
	Page<ProjectManager> searchByNameEmailOrUsername(@Param("query") String query, Pageable pageable);

	Optional<ProjectManager> findByUsername(String username);

	@Query("""
			   SELECT p
			     FROM ProjectManager p
			    WHERE p.username <> :excludedUsername
			""")
	List<ProjectManager> findAllExceptUsername(@Param("excludedUsername") String excludedUsername);

	@Query("""
			    SELECT pm
			    FROM ProjectManager pm
			    JOIN pm.tasks t
			    WHERE t.id = :taskId
			""")
	Page<ProjectManager> findAllByTaskId(@Param("taskId") Long taskId, Pageable pageable);

	ProjectManager findByEmail(String email);
}