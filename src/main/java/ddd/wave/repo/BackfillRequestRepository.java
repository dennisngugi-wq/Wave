package ddd.wave.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.BackfillRequest;

public interface BackfillRequestRepository extends JpaRepository<BackfillRequest, Long> {
	List<BackfillRequest> findByEmployeeIdOrderByRequestedAtDesc(Long employeeId);
	List<BackfillRequest> findByStatusOrderByRequestedAtAsc(String status);
	List<BackfillRequest> findTop50ByStatusNotOrderByDecidedAtDesc(String status);
}
