package ddd.wave.repo;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import ddd.wave.entity.ProjectComment;

public interface ProjectCommentRepository extends JpaRepository<ProjectComment, Long> {
	List<ProjectComment> findByProjectIdOrderByCreatedAtDesc(Long projectId);
}
