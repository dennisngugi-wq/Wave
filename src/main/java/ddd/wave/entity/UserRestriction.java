package ddd.wave.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** One page or action that has been switched OFF for one user. No row means the role's normal access. */
@Entity
@Table(name = "user_restriction", uniqueConstraints = @UniqueConstraint(columnNames = { "userId", "code" }))
public class UserRestriction {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private long userId;
	private String code;

	public UserRestriction() {
	}

	public UserRestriction(long userId, String code) {
		this.userId = userId;
		this.code = code;
	}

	public long getUserId() {
		return userId;
	}

	public String getCode() {
		return code;
	}
}
