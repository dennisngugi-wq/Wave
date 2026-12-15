package ddd.wave.repo;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.LiveSession;

public interface LiveSessionRepository extends JpaRepository<LiveSession, Long> {
}
