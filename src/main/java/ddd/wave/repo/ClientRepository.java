package ddd.wave.repo;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ddd.wave.entity.Client;

@Repository
public interface ClientRepository extends JpaRepository<Client, Long> {

	Optional<Client> findByClientName(String clientName);

	Optional<Client> findByClientCode(String clientCode);

	boolean existsByListedTrue();
	
	Page<Client> findByArchivedFalse(Pageable pageable);
	
	Page<Client> findByArchivedTrue(Pageable pageable);

	// For string or numeric input

	@Query("SELECT c FROM Client c WHERE c.archived = false AND (LOWER(CONCAT(c.clientCode, ' ', c.clientName)) LIKE LOWER(CONCAT('%', :query, '%')) OR CAST(c.clientCode AS string) LIKE CONCAT('%', :query, '%'))")
	Page<Client> searchByNameOrCode(@Param("query") String query, Pageable pageable);
}
