package ddd.wave.repo;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.SolutionsManager;

public interface SolutionsManagerRepository extends JpaRepository<SolutionsManager, Long> {

	SolutionsManager findByUsername(String username);

	SolutionsManager findByEmail(String email);
}
