package ddd.wave.repo;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ddd.wave.entity.TaskNameOption;

@Repository
public interface TaskNameOptionRepository extends JpaRepository<TaskNameOption, Long> {
	Optional<TaskNameOption> findByNameIgnoreCase(String name);
	List<TaskNameOption> findAllByOrderByNameAsc();
}