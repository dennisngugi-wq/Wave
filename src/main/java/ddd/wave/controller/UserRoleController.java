package ddd.wave.controller;

import java.security.Principal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import ddd.wave.config.Permission;
import ddd.wave.entity.Role;
import ddd.wave.entity.User;
import ddd.wave.entity.UserRestriction;
import ddd.wave.repo.RoleRepository;
import ddd.wave.repo.UserRepository;
import ddd.wave.repo.UserRestrictionRepository;
import jakarta.servlet.http.HttpSession;

/** Users and Roles: Super Admins and Admins see who has which role and what they may do. */
@Controller
public class UserRoleController {

	/** type key -> label, security role, and the value stored in user.user_type. Highest first. */
	public enum Kind {
		SUPERADMIN("Super Admin", "ROLE_SUPERADMIN", "SuperAdmin"), ADMIN("Admin", "ROLE_ADMIN", "Admin"),
		SUPERVISOR("Supervisor", "ROLE_SUPERVISOR", "Supervisor"), PM("Project Manager", "ROLE_MANAGER", "ProjectManager"),
		SOLUTIONS("Solutions Manager", "ROLE_SOLUTIONS", "SolutionsManager"), EMPLOYEE("Employee", "ROLE_EMPLOYEE", "Employee");

		private final String label;
		private final String role;
		private final String type;

		Kind(String label, String role, String type) {
			this.label = label;
			this.role = role;
			this.type = type;
		}

		public String getLabel() {
			return label;
		}

		static Kind of(User user) {
			Set<String> names = user.getRoles().stream().map(Role::getName).collect(Collectors.toSet());
			return Arrays.stream(values()).filter(k -> names.contains(k.role)).findFirst().orElse(EMPLOYEE);
		}
	}

	public record Row(long id, String staffId, String name, String email, Kind kind, boolean active, long off,
			boolean editable) {
	}

	private final UserRepository users;
	private final RoleRepository roles;
	private final UserRestrictionRepository restrictions;
	private final JdbcTemplate jdbc;
	private final ddd.wave.service.PeopleOffices peopleOffices;

	public UserRoleController(UserRepository users, RoleRepository roles, UserRestrictionRepository restrictions,
			JdbcTemplate jdbc, ddd.wave.service.PeopleOffices peopleOffices) {
		this.peopleOffices = peopleOffices;
		this.users = users;
		this.roles = roles;
		this.restrictions = restrictions;
		this.jdbc = jdbc;
	}

	/** Nobody edits themselves or a Super Admin; only a Super Admin edits Admins. */
	private static boolean mayEdit(User actor, User target) {
		Kind a = Kind.of(actor), t = Kind.of(target);
		if (actor.getId() == target.getId() || t == Kind.SUPERADMIN) return false;
		return a == Kind.SUPERADMIN || (a == Kind.ADMIN && t != Kind.ADMIN);
	}

	private User actor(Principal principal) {
		return users.findByUsername(principal.getName()).orElseThrow();
	}

	@GetMapping("/admin/users")
	public String list(Principal principal, Model model) {
		User actor = actor(principal);
		Map<Long, Long> off = restrictions.findAll().stream()
				.collect(Collectors.groupingBy(UserRestriction::getUserId, Collectors.counting()));
		List<Row> rows = users.findAll().stream()
				.filter(u -> Kind.of(actor) == Kind.SUPERADMIN || Kind.of(u) != Kind.SUPERADMIN)
				.filter(u -> !u.getUsername().startsWith("DddDefault") && !u.isArchived())
				.sorted(Comparator.<User, Kind>comparing(Kind::of).thenComparing(User::getFullName, String.CASE_INSENSITIVE_ORDER))
				.map(u -> new Row(u.getId(), u.getUsername(), u.getFullName(), u.getEmail(), Kind.of(u), u.isActive(),
						off.getOrDefault(u.getId(), 0L), mayEdit(actor, u)))
				.toList();
		model.addAttribute("rows", rows);
		return "admin-users";
	}

	@GetMapping("/admin/users/archived")
	public String archived(Principal principal, Model model) {
		User actor = actor(principal);
		model.addAttribute("rows", users.findAll().stream().filter(User::isArchived)
				.sorted(Comparator.comparing(User::getFullName, String.CASE_INSENSITIVE_ORDER))
				.map(u -> new Row(u.getId(), u.getUsername(), u.getFullName(), u.getEmail(), Kind.of(u), false, 0,
						mayEdit(actor, u)))
				.toList());
		return "admin-users-archived";
	}

	/**
	 * Quick office change from the people lists. Blank clears it: the office then comes from the person's projects
	 * again (for admins, blank means every office). Answers with what the Office cell should now show.
	 */
	@PostMapping("/admin/users/{id}/office")
	@org.springframework.web.bind.annotation.ResponseBody
	@Transactional
	public org.springframework.http.ResponseEntity<Map<String, Object>> setOffice(@PathVariable long id,
			@org.springframework.web.bind.annotation.RequestParam(defaultValue = "") String office, Principal principal) {
		User target = users.findById(id).orElse(null);
		if (target == null || !mayEdit(actor(principal), target)) {
			return org.springframework.http.ResponseEntity.status(403)
					.body(Map.of("error", "You cannot change the office of that account."));
		}
		ddd.wave.util.Office picked;
		try {
			picked = office.isBlank() ? null : ddd.wave.util.Office.valueOf(office.trim().toUpperCase());
		} catch (IllegalArgumentException e) {
			return org.springframework.http.ResponseEntity.badRequest().body(Map.of("error", "Unknown office."));
		}
		jdbc.update("UPDATE user SET office = ? WHERE id = ?", picked == null ? null : picked.name(), id);
		List<String> now = peopleOffices.all().getOrDefault(id, List.of());
		return org.springframework.http.ResponseEntity.ok(Map.of("own", picked == null ? "" : picked.name(), "offices", now));
	}

	@PostMapping("/admin/users/{id}/archive")
	public String archive(@PathVariable long id, Principal principal, HttpSession session,
			@RequestHeader(value = "Referer", required = false) String from) {
		return setArchived(id, true, principal, session, from);
	}

	@PostMapping("/admin/users/{id}/restore")
	public String restore(@PathVariable long id, Principal principal, HttpSession session) {
		return setArchived(id, false, principal, session, null);
	}

	/** Permanent removal, only for archived accounts that no work records point at. */
	@PostMapping("/admin/users/{id}/delete")
	@Transactional
	public String delete(@PathVariable long id, Principal principal, HttpSession session) {
		String back = "/admin/users/archived";
		User target = users.findById(id).orElse(null);
		if (target == null || !target.isArchived() || !mayEdit(actor(principal), target)) {
			return notice(session, "error", "You cannot delete that account.", back);
		}
		if (count("select count(*) from productivity where employee_id = ?", id) > 0
				|| count("select count(*) from supervisor_subtask where supervisor_id = ?", id) > 0
				|| count("select count(*) from project_manager_task where project_manager_id = ?", id) > 0) {
			return notice(session, "error", target.getFullName()
					+ " has work records, so the account cannot be deleted. It stays archived.", back);
		}
		String name = target.getFullName();
		restrictions.deleteAll(restrictions.findByUserId(id));
		restrictions.flush();
		jdbc.update("delete from subtask_employee where employee_id = ?", id);
		jdbc.update("delete from user_roles where user_id = ?", id);
		jdbc.update("delete from `user` where id = ?", id);
		return notice(session, "success", name + " deleted permanently.", back);
	}

	private String setArchived(long id, boolean archive, Principal principal, HttpSession session, String from) {
		String back = archive ? "/admin/users" : "/admin/users/archived";
		if (from != null) {
			String path = java.net.URI.create(from).getRawPath();
			if (path != null && path.matches("/(admin|supervisor|superadmin)/[A-Za-z0-9/_-]*")) back = path;
		}
		User target = users.findById(id).orElse(null);
		if (target == null || !mayEdit(actor(principal), target)) {
			return notice(session, "error", "You cannot change that account.", back);
		}
		target.setArchived(archive);
		target.setActive(!archive);
		users.save(target);
		return notice(session, "success", target.getFullName() + (archive ? " archived. They can no longer sign in."
				: " restored. They can sign in again."), back);
	}

	@GetMapping("/admin/users/{id}")
	public String edit(@PathVariable long id, Principal principal, HttpSession session, Model model) {
		User actor = actor(principal);
		User target = users.findById(id).orElse(null);
		if (target == null || !mayEdit(actor, target)) {
			return notice(session, "error", "You cannot change that account.", "/admin/users");
		}
		List<Kind> kinds = new ArrayList<>(List.of(Kind.values()));
		kinds.remove(Kind.SUPERADMIN);
		if (Kind.of(actor) != Kind.SUPERADMIN) kinds.remove(Kind.ADMIN);
		model.addAttribute("person", target);
		model.addAttribute("kind", Kind.of(target));
		model.addAttribute("kinds", kinds);
		model.addAttribute("areas", Arrays.stream(Permission.values())
				.collect(Collectors.groupingBy(Permission::getArea, LinkedHashMap::new, Collectors.toList())));
		model.addAttribute("off", codes(id));
		model.addAttribute("locked", codes(actor.getId()));
		return "admin-user-edit";
	}

	@PostMapping("/admin/users/{id}")
	@Transactional
	public String save(@PathVariable long id, @RequestParam Kind kind,
			@RequestParam(required = false) List<Permission> allowed, Principal principal, HttpSession session) {
		User actor = actor(principal);
		User target = users.findById(id).orElse(null);
		if (target == null || !mayEdit(actor, target) || kind == Kind.SUPERADMIN
				|| (kind == Kind.ADMIN && Kind.of(actor) != Kind.SUPERADMIN)) {
			return notice(session, "error", "You cannot make that change.", "/admin/users");
		}
		Kind before = Kind.of(target);
		Set<String> had = codes(id);
		Set<String> mine = codes(actor.getId());

		if (kind != before) {
			String blocker = blocker(id, before);
			if (blocker != null) return notice(session, "error", blocker, "/admin/users/" + id);
		}
		Role role = roles.findByName(kind.role);
		if (role == null) {
			role = new Role();
			role.setName(kind.role);
			role = roles.save(role);
		}

		restrictions.deleteAll(restrictions.findByUserId(id));
		restrictions.flush();
		for (Permission p : Permission.values()) {
			if (!p.appliesTo(kind.name())) continue;
			// Nobody can hand out, or take back, a permission they do not hold themselves.
			boolean off = mine.contains(p.name()) ? had.contains(p.name()) || kind != before
					: allowed == null || !allowed.contains(p);
			if (off) restrictions.save(new UserRestriction(id, p.name()));
		}

		if (kind != before) {
			if (before == Kind.EMPLOYEE) jdbc.update("delete from subtask_employee where employee_id = ?", id);
			jdbc.update("delete from user_roles where user_id = ?", id);
			jdbc.update("insert into user_roles (user_id, role_id) select ?, id from role where name = ? limit 1", id,
					kind.role);
			jdbc.update("update `user` set user_type = ? where id = ?", kind.type, id);
		}
		return notice(session, "success", "Access for " + target.getFullName() + " saved successfully", "/admin/users");
	}

	/** Why this account cannot move to another role without breaking records that point at it. */
	private String blocker(long id, Kind from) {
		if (from == Kind.EMPLOYEE && count("select count(*) from productivity where employee_id = ?", id) > 0) {
			return "This employee has productivity entries, so their role cannot be changed. Create a separate account for the new role.";
		}
		if (from == Kind.SUPERVISOR && count("select count(*) from supervisor_subtask where supervisor_id = ?", id) > 0) {
			return "This supervisor still has subtasks. Give those subtasks to another supervisor first.";
		}
		if (from == Kind.PM && count("select count(*) from project_manager_task where project_manager_id = ?", id) > 0) {
			return "This project manager still has tasks. Give those tasks to another project manager first.";
		}
		return null;
	}

	private long count(String sql, long id) {
		return jdbc.queryForObject(sql, Long.class, id);
	}

	private Set<String> codes(long userId) {
		return restrictions.findByUserId(userId).stream().map(UserRestriction::getCode).collect(Collectors.toSet());
	}

	private static String notice(HttpSession session, String type, String text, String url) {
		session.setAttribute("waveNotice", text);
		session.setAttribute("waveNoticeType", type);
		return "redirect:" + url;
	}
}
