package ddd.wave.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

/** A Google sheet or Excel file that clients, projects, tasks and subtasks are read from. */
@Entity
public class SheetSource {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 150)
	private String name;

	/** Google sheet id; null for a source that is only an uploaded Excel file. */
	@Column(length = 120)
	private String sheetId;

	/** SHA-256 of the last content read, so an unchanged sheet is not processed again. */
	@Column(length = 64)
	private String lastHash;

	private LocalDateTime lastChecked;

	@Column(length = 1000)
	private String lastResult;

	private boolean lastFailed;

	/** Client codes this source listed, one per line. A client is offered while any source lists it. */
	@Column(columnDefinition = "mediumtext")
	private String clientKeys;

	/** What the source's tables hold (CLIENTS, TASKS); a replacement file or link has to hold the same. */
	@Column(length = 60)
	private String layout;

	/** Project codes this source held when last read, to report what has since been taken out of it. */
	@Column(columnDefinition = "mediumtext")
	private String projectKeys;

	/** Tasks, subtasks and names this source held when last read: what is missing next time is removed. */
	@Column(columnDefinition = "mediumtext")
	private String itemKeys;

	/** What was removed because it left a source, so it comes back if the source lists it again. */
	@Column(columnDefinition = "mediumtext")
	private String droppedKeys;

	/** What the source holds: CLIENTS, TASKS or PEOPLE. Empty on sources added before this was chosen. */
	@Column(length = 20)
	private String kind;

	/** New data read but not yet saved: somebody looks at it first. */
	@jakarta.persistence.Lob
	@Column(columnDefinition = "longblob")
	private byte[] pendingFile;

	@Column(length = 64)
	private String pendingHash;

	/** Added by a batch upload: it only adds. */
	@Column(columnDefinition = "boolean default false")
	private Boolean pendingPartial;

	/** A change somebody discarded, so it is not offered again. */
	@Column(length = 64)
	private String skippedHash;

	public byte[] getPendingFile() { return pendingFile; }
	public void setPendingFile(byte[] v) { pendingFile = v; }
	public String getPendingHash() { return pendingHash; }
	public void setPendingHash(String v) { pendingHash = v; }
	public boolean isPendingPartial() { return Boolean.TRUE.equals(pendingPartial); }
	public void setPendingPartial(boolean v) { pendingPartial = v; }
	public String getSkippedHash() { return skippedHash; }
	public void setSkippedHash(String v) { skippedHash = v; }
	public boolean isWaiting() { return pendingHash != null; }
	public String getKind() { return kind; }
	public void setKind(String v) { kind = v; }
	public String getItemKeys() { return itemKeys; }
	public void setItemKeys(String v) { itemKeys = v; }
	public String getDroppedKeys() { return droppedKeys; }
	public void setDroppedKeys(String v) { droppedKeys = v; }
	public String getLayout() { return layout; }
	public void setLayout(String v) { layout = v; }
	public String getProjectKeys() { return projectKeys; }
	public void setProjectKeys(String v) { projectKeys = v; }
	public Long getId() { return id; }
	public String getName() { return name; }
	public void setName(String v) { name = v; }
	public String getSheetId() { return sheetId; }
	public void setSheetId(String v) { sheetId = v; }
	public String getLastHash() { return lastHash; }
	public void setLastHash(String v) { lastHash = v; }
	public LocalDateTime getLastChecked() { return lastChecked; }
	public void setLastChecked(LocalDateTime v) { lastChecked = v; }
	public String getLastResult() { return lastResult; }
	public void setLastResult(String v) { lastResult = v; }
	public boolean isLastFailed() { return lastFailed; }
	public void setLastFailed(boolean v) { lastFailed = v; }
	public String getClientKeys() { return clientKeys; }
	public void setClientKeys(String v) { clientKeys = v; }
}
