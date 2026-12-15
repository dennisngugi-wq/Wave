package ddd.wave.repo;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import ddd.wave.entity.SubtaskNameOption;

@Repository
public interface SubtaskNameOptionRepository extends JpaRepository<SubtaskNameOption, Long> {
	Optional<SubtaskNameOption> findByNameIgnoreCase(String name);
	List<SubtaskNameOption> findAllByOrderByNameAsc();
}