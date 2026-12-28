package ddd.wave.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** An Admin a Super Admin has allowed to change other admins' roles. */
@Entity
@Table(name = "admin_role_right")
public class AdminRoleRight {

	@Id
	private Long userId;

	public AdminRoleRight() {
	}

	public AdminRoleRight(Long userId) {
		this.userId = userId;
	}

	public Long getUserId() {
		return userId;
	}
}
