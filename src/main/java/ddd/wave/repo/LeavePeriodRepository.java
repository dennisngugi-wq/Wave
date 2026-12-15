package ddd.wave.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.Employee;
import ddd.wave.entity.LeavePeriod;

public interface LeavePeriodRepository extends JpaRepository<LeavePeriod, Long> {

	List<LeavePeriod> findByEmployee(Employee employee);
}
