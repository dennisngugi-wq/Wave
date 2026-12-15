package ddd.wave.repo;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.QaNote;

public interface QaNoteRepository extends JpaRepository<QaNote, Long> {
	List<QaNote> findBySubtaskIdInOrderByCreatedAtDesc(Collection<Long> subtaskIds);
}
