package ddd.wave.repo;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.ApprovalLink;

public interface ApprovalLinkRepository extends JpaRepository<ApprovalLink, Long> {
	Optional<ApprovalLink> findByToken(String token);
}
