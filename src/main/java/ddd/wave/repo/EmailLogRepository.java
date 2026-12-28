package ddd.wave.repo;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.EmailLog;

public interface EmailLogRepository extends JpaRepository<EmailLog, Long> {
	List<EmailLog> findTop1000ByCreatedAtAfterOrderByIdDesc(LocalDateTime after);

	List<EmailLog> findByBatchOrderByIdAsc(String batch);

	@org.springframework.data.jpa.repository.Modifying
	@org.springframework.data.jpa.repository.Query("delete from EmailLog e where e.createdAt < :before")
	int deleteOlderThan(@org.springframework.data.repository.query.Param("before") LocalDateTime before);
}
