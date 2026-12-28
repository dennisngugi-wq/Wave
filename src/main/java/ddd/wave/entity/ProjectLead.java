package ddd.wave.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * A supervisor or manager of one whole project. Tasks and subtasks are shared between projects, so this is kept per
 * project rather than on them.
 */
@Entity
@Table(name = "project_lead", uniqueConstraints = @UniqueConstraint(columnNames = { "project_id", "user_id", "kind" }))
public class ProjectLead {

	public static final String SUPERVISOR = "SUPERVISOR", MANAGER = "MANAGER";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false)
	private Long projectId;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(nullable = false, length = 12)
	private String kind;

	public Long getId() {
		return id;
	}
}
