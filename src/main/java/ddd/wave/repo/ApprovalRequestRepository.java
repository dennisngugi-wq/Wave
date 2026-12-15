package ddd.wave.repo;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.ApprovalRequest;

public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequest, Long> {
	Optional<ApprovalRequest> findByToken(String token);

	List<ApprovalRequest> findByStatusOrderByRequestedAtDesc(String status);

	List<ApprovalRequest> findTop200ByOrderByRequestedAtDesc();

	List<ApprovalRequest> findByRequestedByAndRequesterSeenFalseAndStatusNot(String requestedBy, String status);

	Optional<ApprovalRequest> findFirstByKindAndItemIdAndStatus(String kind, Long itemId, String status);

	long countByRequestedByAndStatus(String requestedBy, String status);
}
