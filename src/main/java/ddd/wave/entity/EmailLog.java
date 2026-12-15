package ddd.wave.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** One email WAVE tried to send, and what happened to it. Shown on Settings › Email › Activity. */
@Entity
@Table(name = "email_log", indexes = { @Index(name = "ix_email_log_created", columnList = "created_at"),
		@Index(name = "ix_email_log_batch", columnList = "batch") })
public class EmailLog {

	/** QUEUED: waiting to go. SENT: the mail server accepted it. FAILED: it was refused. OFF: email was switched off. */
	public static final String QUEUED = "QUEUED", SENT = "SENT", FAILED = "FAILED", OFF = "OFF";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "to_address", length = 200) private String toAddress;
	@Column(name = "to_name", length = 200) private String toName;
	@Column(length = 400) private String subject;
	@Column(length = 60) private String kind;
	@Column(length = 40) private String batch;
	@Column(name = "sent_by", length = 120) private String sentBy;
	@Column(length = 12, nullable = false) private String status = QUEUED;
	@Column(length = 1000) private String error;
	@Column(name = "created_at", nullable = false) private LocalDateTime createdAt = LocalDateTime.now();
	@Column(name = "done_at") private LocalDateTime doneAt;

	public Long getId() { return id; }
	public String getToAddress() { return toAddress; }
	public void setToAddress(String v) { toAddress = v; }
	public String getToName() { return toName; }
	public void setToName(String v) { toName = v; }
	public String getSubject() { return subject; }
	public void setSubject(String v) { subject = v == null ? null : v.length() > 400 ? v.substring(0, 400) : v; }
	public String getKind() { return kind; }
	public void setKind(String v) { kind = v; }
	public String getBatch() { return batch; }
	public void setBatch(String v) { batch = v; }
	public String getSentBy() { return sentBy; }
	public void setSentBy(String v) { sentBy = v; }
	public String getStatus() { return status; }
	public void setStatus(String v) { status = v; }
	public String getError() { return error; }
	public void setError(String v) { error = v == null ? null : v.length() > 1000 ? v.substring(0, 1000) : v; }
	public LocalDateTime getCreatedAt() { return createdAt; }
	public LocalDateTime getDoneAt() { return doneAt; }
	public void setDoneAt(LocalDateTime v) { doneAt = v; }
}
