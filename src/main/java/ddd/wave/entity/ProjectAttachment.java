package ddd.wave.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "project_attachment")
public class ProjectAttachment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	public Long getId() { return id; }

	@Column(nullable = false)
	private Long projectId;

	@Column(nullable = false, length = 255)
	private String fileName;

	@Column(nullable = false, length = 80)
	private String storedName;

	private long sizeBytes;

	@Column(length = 120)
	private String uploadedBy;

	@Column(nullable = false)
	private LocalDateTime uploadedAt;

	public Long getProjectId() { return projectId; }
	public void setProjectId(Long v) { this.projectId = v; }
	public String getFileName() { return fileName; }
	public void setFileName(String v) { this.fileName = v; }
	public String getStoredName() { return storedName; }
	public void setStoredName(String v) { this.storedName = v; }
	public long getSizeBytes() { return sizeBytes; }
	public void setSizeBytes(long v) { this.sizeBytes = v; }
	public String getUploadedBy() { return uploadedBy; }
	public void setUploadedBy(String v) { this.uploadedBy = v; }
	public LocalDateTime getUploadedAt() { return uploadedAt; }
	public void setUploadedAt(LocalDateTime v) { this.uploadedAt = v; }
}
