package ddd.wave.config;

import java.util.List;
import java.util.regex.Pattern;

/**
 * The pages and actions that can be switched off for a user. A permission only ever takes access away:
 * what a role may reach at all is still decided by SecurityConfig. The first matching entry wins.
 */
public enum Permission {
	USERS("Users & Roles", "Manage user roles and permissions", "^/admin/users(/.*)?$", "ADMIN"),
	PEOPLE_VIEW("People", "View people", "^/admin/(view|search)[a-z-]*(employee|supervisor|project-manager|solutions-manager).*|^/superadmin/view-.*|^/supervisor/view-employees/.*", "ADMIN", "SUPERVISOR"),
	PEOPLE_MANAGE("People", "Add, edit, lock and archive people", "^/admin/(add|edit|delete|toggle|reset)-(employee|supervisor|project-manager|solutions-manager).*|^/supervisor/(add-employee|edit-employee|toggle-employee|reset-employee|batch-employee-upload).*", "ADMIN", "SUPERVISOR"),
	PASSWORDS("Passwords", "Reset other users' passwords", "^/manage/.*", "ADMIN", "SUPERVISOR"),
	REPORTS("Reports", "Generate and download reports", ".*/(pull|request|download)-[a-z-]*(report|reports)(/.*)?$|.*reports?-status/.*", "ADMIN", "SUPERVISOR", "PM"),
	CLIENTS_VIEW("Clients", "View clients", "^/admin/(view-clients|view-archived-clients|search-clients|view-projects/).*", "ADMIN"),
	CLIENTS_MANAGE("Clients", "Add, edit, archive and delete clients", "^/admin/(add|edit|delete|archive|unarchive)-client.*", "ADMIN"),
	TASKS_VIEW("Tasks & subtasks", "View tasks and subtasks", "^/admin/(view|search)[a-z-]*(task|subtask).*|^/project-manager/view-(tasks|subtasks).*", "ADMIN", "PM"),
	TASKS_MANAGE("Tasks & subtasks", "Add, edit, assign and delete tasks and subtasks", "^/admin/((add|edit|delete|assign)[a-z-]*(task|subtask|employees)|assign-supervisors).*", "ADMIN"),
	PROJECTS_VIEW("Projects", "View projects", "^/admin/(view-all-projects|view-archived-projects|search-projects|search-all-projects).*", "ADMIN"),
	PROJECTS_MANAGE("Projects", "Add, edit, clone, upload, archive and delete projects", "^/admin/(add-project$|edit-project/|delete-project/|archive-project|unarchive-project|clone-project|batch-upload-projects).*", "ADMIN"),
	EMAIL_TEMPLATES("Settings", "Change the wording of emails", "^/settings/email/templates(/.*)?$", "ADMIN", "SOLUTIONS", "PM"),
	SETTINGS("Settings", "Change system settings (email server, links)", "^/settings(/.*)?$", "ADMIN", "SOLUTIONS"),
	TARGETS("Targets", "Set productivity targets", "^/solutions-manager/set-.*", "SOLUTIONS"),
	ENTRY("Productivity", "Create productivity entries", "^/employee/fill-productivity.*", "EMPLOYEE"),
	LOGS("Productivity", "View own productivity logs", "^/employee/view-productivity-logs.*", "EMPLOYEE");

	private final String area;
	private final String label;
	private final Pattern path;
	private final List<String> types;

	Permission(String area, String label, String path, String... types) {
		this.area = area;
		this.label = label;
		this.path = Pattern.compile(path);
		this.types = List.of(types);
	}

	public String getArea() {
		return area;
	}

	public String getLabel() {
		return label;
	}

	public String getRegex() {
		return path.pattern();
	}

	/** Role keys this permission means something for. */
	public String getTypes() {
		return String.join(" ", types);
	}

	public boolean appliesTo(String type) {
		return types.contains(type);
	}

	public static Permission forPath(String uri) {
		for (Permission p : values()) {
			if (p.path.matcher(uri).matches()) return p;
		}
		return null;
	}
}
