package ddd.wave.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.WorkCatalogue;

public interface WorkCatalogueRepository extends JpaRepository<WorkCatalogue, Long> {
	List<WorkCatalogue> findAllByOrderBySourceAscTaskNameAscSubtaskNameAsc();
}
