package ddd.wave.repo;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ddd.wave.entity.User;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

	long countByArchivedTrue();
	Optional<User> findByUsername(String username);

	java.util.List<User> findAllByUsernameIgnoreCase(String username);

	Optional<User> findByEmail(String email);

	java.util.List<User> findAllByEmailIgnoreCase(String email);
	
	boolean existsByEmail(String email);

	@org.springframework.data.jpa.repository.Query("select s from SuperAdmin s where s.archived = false")
	java.util.List<ddd.wave.entity.SuperAdmin> findSuperAdmins();

}
