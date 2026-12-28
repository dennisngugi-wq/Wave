package ddd.wave.activity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** Who did what, from where. No passwords or form contents are ever stored. */
@Entity
@Table(name = "activity_log", indexes = { @Index(name = "ix_activity_at", columnList = "at"),
		@Index(name = "ix_activity_user", columnList = "username,at") })
public class ActivityLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(nullable = false) private LocalDateTime at = LocalDateTime.now();
	@Column(length = 120) private String username;
	@Column(length = 60, nullable = false) private String action;
	@Column(length = 300) private String detail;
	@Column(nullable = false) private boolean ok;
	@Column(length = 64) private String ip;
	@Column(length = 40) private String browser;
	@Column(length = 90) private String device;

	protected ActivityLog() {
	}

	public ActivityLog(String username, String action, String detail, boolean ok, String ip, String browser) {
		this.username = cut(username, 120);
		this.action = cut(action, 60);
		this.detail = cut(detail, 300);
		this.ok = ok;
		this.ip = cut(ip, 64);
		this.browser = cut(browser, 40);
	}

	private static String cut(String v, int max) {
		return v == null || v.length() <= max ? v : v.substring(0, max);
	}

	public Long getId() { return id; }
	public LocalDateTime getAt() { return at; }
	public String getUsername() { return username; }
	public String getAction() { return action; }
	public String getDetail() { return detail; }
	public boolean isOk() { return ok; }
	public String getIp() { return ip; }
	public String getBrowser() { return browser; }
	public String getDevice() { return device; }

	/** "Chrome 141 on Windows · #b5f2": the tag tells two computers with the same browser apart. */
	public String getComputer() {
		String tag = browser == null || browser.length() < 4 ? "" : "#" + browser.substring(0, 4);
		if (device == null) return tag.isEmpty() ? "Not recorded" : "Browser " + tag;
		return tag.isEmpty() ? device : device + " \u00b7 " + tag;
	}
	void setDevice(String v) { device = cut(v, 90); }
}
