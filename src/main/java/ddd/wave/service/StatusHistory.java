package ddd.wave.service;

import java.time.LocalDateTime;

import org.springframework.stereotype.Service;

import ddd.wave.entity.StatusChange;
import ddd.wave.repo.StatusChangeRepository;

/** Keeps a log of who switched a project, task or subtask on or off, and when. */
@Service
public class StatusHistory {

	private final StatusChangeRepository changes;

	public StatusHistory(StatusChangeRepository changes) {
		this.changes = changes;
	}

	/** A reason is needed to switch something off, so people can see later why. */
	public static final int MIN_REASON = 5;

	public static String cleanReason(String reason) {
		String t = reason == null ? "" : reason.trim().replaceAll("\\s+", " ");
		return t.length() > 500 ? t.substring(0, 500) : t;
	}

	public static boolean validReason(String reason) {
		return cleanReason(reason).length() >= MIN_REASON;
	}

	/** Why it is switched off now: the reason given the last time it was disabled. For templates. */
	public String reason(String kind, Long targetId) {
		return changes.findFirstByKindAndTargetIdAndEnabledOrderByChangedAtDesc(kind, targetId, false)
				.map(StatusChange::getReason).orElse(null);
	}

	public void record(String kind, Long targetId, Long projectId, String name, boolean enabled, String by) {
		record(kind, targetId, projectId, name, enabled, by, null);
	}

	public void record(String kind, Long targetId, Long projectId, String name, boolean enabled, String by, String reason) {
		StatusChange c = new StatusChange();
		c.setKind(kind);
		c.setTargetId(targetId);
		c.setProjectId(projectId);
		c.setTargetName(name);
		c.setEnabled(enabled);
		c.setChangedBy(by);
		c.setChangedAt(LocalDateTime.now());
		c.setReason(cleanReason(reason).isEmpty() ? null : cleanReason(reason));
		changes.save(c);
	}
}
