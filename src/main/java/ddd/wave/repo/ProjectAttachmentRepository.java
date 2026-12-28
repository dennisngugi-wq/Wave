package ddd.wave.repo;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import ddd.wave.entity.ProjectAttachment;

public interface ProjectAttachmentRepository extends JpaRepository<ProjectAttachment, Long> {
	List<ProjectAttachment> findByProjectIdOrderByUploadedAtDesc(Long projectId);
}
