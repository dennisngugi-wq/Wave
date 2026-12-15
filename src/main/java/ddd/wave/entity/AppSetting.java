package ddd.wave.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One setting an admin changes in the app (Settings page) instead of in code or server files, e.g. "mail.host".
 * Keys are grouped by a prefix ("mail.", later "sms.", "sso." ...), so a new module only adds keys, never tables.
 * Secret values (passwords, API keys) are stored encrypted and never sent back to the browser.
 */
@Entity
@Table(name = "app_setting")
public class AppSetting {

	@Id
	@Column(name = "setting_key", length = 120)
	private String key;

	@Column(name = "setting_value", length = 4000)
	private String value;

	@Column(nullable = false)
	private boolean secret;

	@Column(name = "updated_at")
	private LocalDateTime updatedAt;

	@Column(name = "updated_by", length = 120)
	private String updatedBy;

	protected AppSetting() {
	}

	public AppSetting(String key) {
		this.key = key;
	}

	public String getKey() { return key; }
	public String getValue() { return value; }
	public void setValue(String value) { this.value = value; }
	public boolean isSecret() { return secret; }
	public void setSecret(boolean secret) { this.secret = secret; }
	public LocalDateTime getUpdatedAt() { return updatedAt; }
	public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
	public String getUpdatedBy() { return updatedBy; }
	public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
}
