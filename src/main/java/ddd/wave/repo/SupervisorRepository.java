package ddd.wave.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import ddd.wave.entity.ProjectManager;
import ddd.wave.entity.Supervisor;

public interface SupervisorRepository extends JpaRepository<Supervisor, Long> {

	Supervisor findByUsername(String username);

	List<Supervisor> findByUsernameNot(String excludedUsername);

	@Query("""
			   SELECT s
			     FROM Supervisor s
			    WHERE s.username <> :excludedUsername
			""")
	List<ProjectManager> findAllExceptUsername(@Param("excludedUsername") String excludedUsername);

	Supervisor findByEmail(String email);
}
