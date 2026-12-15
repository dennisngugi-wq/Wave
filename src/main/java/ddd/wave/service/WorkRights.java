package ddd.wave.service;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Who may organise work. Admins and the super admin: everything, straight away. Project managers and office
 * supervisors: create clients, projects, tasks and subtasks for any office (each waits for an admin's approval), and
 * assign or move people and supervisors (no approval needed). Project supervisors: neither.
 */
@Service
public class WorkRights {

	private final SupervisorScope scope;

	public WorkRights(SupervisorScope scope) {
		this.scope = scope;
	}

	private static boolean has(Authentication a, String role) {
		return a != null && a.getAuthorities().stream().anyMatch(g -> g.getAuthority().equals(role));
	}

	public static Authentication current() {
		return SecurityContextHolder.getContext().getAuthentication();
	}

	public boolean isAdmin(Authentication a) {
		return has(a, "ROLE_ADMIN") || has(a, "ROLE_SUPERADMIN");
	}

	public boolean isOfficeSupervisor(Authentication a) {
		return a != null && has(a, "ROLE_SUPERVISOR") && scope.isOfficeSupervisor(a.getName());
	}

	/** Admin, project manager or office supervisor. */
	public boolean mayOrganise(Authentication a) {
		return isAdmin(a) || has(a, "ROLE_MANAGER") || isOfficeSupervisor(a);
	}

	public boolean mayOrganise() {
		return mayOrganise(current());
	}

	public boolean isAdmin() {
		return isAdmin(current());
	}
}
