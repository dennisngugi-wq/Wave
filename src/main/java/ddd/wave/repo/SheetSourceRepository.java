package ddd.wave.repo;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.SheetSource;

public interface SheetSourceRepository extends JpaRepository<SheetSource, Long> {
}
