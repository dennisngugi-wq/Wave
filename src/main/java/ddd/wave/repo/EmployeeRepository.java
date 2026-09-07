package ddd.wave.repo;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import ddd.wave.entity.Employee;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {

	Page<Employee> findBySubtasksId(Long subtaskId, Pageable pageable);

	Employee findByUsername(String username);

	Employee findByEmail(String email);

	 @Query("""
		        SELECT e
		        FROM Employee e
		        WHERE LOWER(e.fullName) LIKE LOWER(CONCAT('%', :term, '%'))
		           OR LOWER(e.username) LIKE LOWER(CONCAT('%', :term, '%'))
		           OR LOWER(e.email) LIKE LOWER(CONCAT('%', :term, '%'))
		    """)
		    Page<Employee> searchByFullNameOrUsernameOrEmail(@Param("term") String term, Pageable pageable);
}
