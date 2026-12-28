package ddd.wave.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "project_comment")
public class ProjectComment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	public Long getId() { return id; }

	@Column(nullable = false)
	private Long projectId;

	@Column(length = 120)
	private String author;

	@Column(nullable = false, length = 2000)
	private String body;

	@Column(nullable = false)
	private LocalDateTime createdAt;

	public Long getProjectId() { return projectId; }
	public void setProjectId(Long v) { this.projectId = v; }
	public String getAuthor() { return author; }
	public void setAuthor(String v) { this.author = v; }
	public String getBody() { return body; }
	public void setBody(String v) { this.body = v; }
	public LocalDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(LocalDateTime v) { this.createdAt = v; }
}
