package ddd.wave.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * A message for one person inside WAVE: a QA score or follow-up, or a note from their supervisor ("you are moving to
 * project X"). Shown in their bell and on their Messages page; it may also have gone out by email.
 */
@Entity
@Table(name = "user_notice", indexes = @Index(name = "ix_user_notice_user", columnList = "user_id, read_at"))
public class UserNotice {
	public static final String QA = "QA", MESSAGE = "MESSAGE", UPDATE = "UPDATE", SCORE = "SCORE"; // UPDATE: written by WAVE itself; SCORE: AC and QA scores

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "user_id", nullable = false) private Long userId;
	@Column(nullable = false, length = 12) private String kind = MESSAGE;
	@Column(nullable = false, length = 200) private String title;
	@Column(length = 4000) private String body;
	@Column(name = "score") private Integer score; // QA score in percent, when one was given
	@Column(name = "subtask_name") private String subtaskName;
	@Column(name = "from_user_id") private Long fromUserId;
	@Column(name = "from_name") private String fromName;
	@Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
	@Column(name = "read_at") private LocalDateTime readAt;
	@Column(nullable = false) private boolean emailed;
	/** The first message of a conversation (null: this one is the first). */
	@Column(name = "thread_id") private Long threadId;
	/** Where an automatic message points to, e.g. /approvals. */
	@Column(name = "link", length = 300) private String link;

	/** Facts shown as a grid above the message, one "Label<TAB>Value" per line. */
	@Column(name = "details", length = 1000) private String details;

	public String getDetails() { return details; }
	public void setDetails(String details) { this.details = details; }
	public java.util.List<String[]> getDetailRows() {
		if (details == null || details.isBlank()) return java.util.List.of();
		return java.util.Arrays.stream(details.split("\n")).map(l -> l.split("\t", 2)).filter(a -> a.length == 2).toList();
	}

	public Long getThreadId() { return threadId; }
	public void setThreadId(Long threadId) { this.threadId = threadId; }
	public Long getRoot() { return threadId != null ? threadId : id; }
	public String getLink() { return link; }
	public void setLink(String link) { this.link = link; }
	public boolean isUpdate() { return UPDATE.equals(kind); }

	public Long getId() { return id; }
	public Long getUserId() { return userId; }
	public void setUserId(Long userId) { this.userId = userId; }
	public String getKind() { return kind; }
	public void setKind(String kind) { this.kind = kind; }
	public String getTitle() { return title; }
	public void setTitle(String title) { this.title = title; }
	public String getBody() { return body; }
	public void setBody(String body) { this.body = body; }
	public Integer getScore() { return score; }
	public void setScore(Integer score) { this.score = score; }
	public String getSubtaskName() { return subtaskName; }
	public void setSubtaskName(String subtaskName) { this.subtaskName = subtaskName; }
	public Long getFromUserId() { return fromUserId; }
	public void setFromUserId(Long fromUserId) { this.fromUserId = fromUserId; }
	public String getFromName() { return fromName; }
	public void setFromName(String fromName) { this.fromName = fromName; }
	public LocalDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
	/** When it reached the person's WAVE (any page open); read_at is when they saw it. */
	@Column(name = "delivered_at") private LocalDateTime deliveredAt;
	public LocalDateTime getDeliveredAt() { return deliveredAt; }
	public void setDeliveredAt(LocalDateTime deliveredAt) { this.deliveredAt = deliveredAt; }

	public LocalDateTime getReadAt() { return readAt; }
	public void setReadAt(LocalDateTime readAt) { this.readAt = readAt; }
	public boolean isEmailed() { return emailed; }
	public void setEmailed(boolean emailed) { this.emailed = emailed; }
	public boolean isUnread() { return readAt == null; }
	public boolean isQa() { return QA.equals(kind); }

	/** good / warn / bad for the score badge. */
	public String getScoreTone() {
		return score == null ? "" : score >= 90 ? "good" : score >= 75 ? "warn" : "bad";
	}
}
