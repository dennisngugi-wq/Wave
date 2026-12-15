package ddd.wave.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.PublicHoliday;

public interface PublicHolidayRepository extends JpaRepository<PublicHoliday, Long> {
	List<PublicHoliday> findAllByOrderByDateAsc();
}
