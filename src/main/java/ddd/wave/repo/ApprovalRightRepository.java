package ddd.wave.repo;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.ApprovalRight;

public interface ApprovalRightRepository extends JpaRepository<ApprovalRight, Long> {
}
