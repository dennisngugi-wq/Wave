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
		DIRECTOR("Office Director", "ROLE_DIRECTOR", "OfficeDirector"),
		SUPERVISOR("Supervisor", "ROLE_SUPERVISOR", "Supervisor"),
		// A project manager with task management holds both roles; it must be listed before plain PM so it matches first.
		PMTM("Project Manager with Task Management", "ROLE_PMTM", "ProjectManager"),
		PM("Project Manager", "ROLE_MANAGER", "ProjectManager"),
		SOLUTIONS("Solutions Manager", "ROLE_SOLUTIONS", "SolutionsManager"), HR("HR Team", "ROLE_HR", "HrTeam"),
		EMPLOYEE("Associate", "ROLE_EMPLOYEE", "Employee"), CLIENT("Client", "ROLE_CLIENT", "ClientUser");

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
			boolean editable, String offices) {
	}

	private final UserRepository users;
	private final RoleRepository roles;
	private final UserRestrictionRepository restrictions;
	private final JdbcTemplate jdbc;
	private final ddd.wave.service.PeopleOffices peopleOffices;
	private final ddd.wave.repo.ClientRepository clients;

	public UserRoleController(UserRepository users, RoleRepository roles, UserRestrictionRepository restrictions,
			JdbcTemplate jdbc, ddd.wave.service.PeopleOffices peopleOffices, ddd.wave.repo.ClientRepository clients) {
		this.clients = clients;
		this.peopleOffices = peopleOffices;
		this.users = users;
		this.roles = roles;
		this.restrictions = restrictions;
		this.jdbc = jdbc;
	}

	private static boolean manages(User actor) {
		return Kind.of(actor) == Kind.SUPERADMIN || actor.getRoles().stream().anyMatch(r -> r.getName().equals("ROLE_SOLUTIONS"));
	}

	/** Nobody edits themselves or a Super Admin; only a Super Admin or Solutions Manager edits Admins. */
	private static boolean mayEdit(User actor, User target) {
		Kind a = Kind.of(actor), t = Kind.of(target);
		if (actor.getId() == target.getId() || t == Kind.SUPERADMIN) return false;
		if (manages(actor)) return true;
		return a == Kind.ADMIN && t != Kind.ADMIN;
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.repo.AdminRoleRightRepository adminRoleRights;

	/** Role and permissions only: an Admin picked by a Super Admin may also change another Admin's. */
	private boolean mayChangeRole(User actor, User target) {
		return mayEdit(actor, target) || (actor.getId() != target.getId() && Kind.of(actor) == Kind.ADMIN
				&& Kind.of(target) == Kind.ADMIN && adminRoleRights.existsById(actor.getId()));
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.activity.ActivityLogService activity;

	private User actor(Principal principal) {
		return users.findByUsername(principal.getName()).orElseThrow();
	}

	/** The Users list, filtered the way the old system did: status, group (role) and office, plus quick search. */
	private List<Row> filtered(User actor, String status, String group, String office, String q, boolean readOnly) {
		Map<Long, Long> off = restrictions.findAll().stream()
				.collect(Collectors.groupingBy(UserRestriction::getUserId, Collectors.counting()));
		Map<Long, List<String>> offices = peopleOffices.all();
		String needle = q == null ? "" : q.trim().toLowerCase();
		return users.findAll().stream()
				.filter(u -> Kind.of(actor) == Kind.SUPERADMIN || Kind.of(u) != Kind.SUPERADMIN)
				.filter(u -> !u.getUsername().startsWith("DddDefault") && !u.isArchived())
				.filter(u -> "all".equals(status) || ("inactive".equals(status) ? !u.isActive() : u.isActive()))
				.filter(u -> group == null || group.isEmpty() || "all".equals(group) || Kind.of(u).name().equals(group))
				.filter(u -> {
					if (office == null || office.isEmpty() || "all".equals(office)) return true;
					List<String> mine = offices.getOrDefault(u.getId(), List.of());
					return "none".equals(office) ? mine.isEmpty() : mine.contains(office);
				})
				.filter(u -> needle.isEmpty() || (u.getUsername() + " " + u.getFullName() + " " + u.getEmail())
						.toLowerCase().contains(needle))
				.sorted(Comparator.<User, Kind>comparing(Kind::of).thenComparing(User::getFullName, String.CASE_INSENSITIVE_ORDER))
				.map(u -> new Row(u.getId(), u.getUsername(), u.getFullName(), u.getEmail(), Kind.of(u), u.isActive(),
						off.getOrDefault(u.getId(), 0L), !readOnly && mayChangeRole(actor, u),
						String.join(", ", offices.getOrDefault(u.getId(), List.of()))))
				.toList();
	}

	private String render(String base, boolean readOnly, String status, String group, String office, String q, int page,
			Principal principal, Model model) {
		User actor = actor(principal);
		// An office director only ever sees their own office.
		if (Kind.of(actor) == Kind.DIRECTOR && actor.getOffice() != null) office = actor.getOffice().name();
		List<Row> all = filtered(actor, status, group, office, q, readOnly);
		final int size = 25;
		int pages = Math.max(1, (all.size() + size - 1) / size);
		int current = Math.min(Math.max(page, 0), pages - 1);
		model.addAttribute("rows", all.subList(current * size, Math.min(all.size(), current * size + size)));
		model.addAttribute("total", all.size());
		model.addAttribute("pageNo", current);
		model.addAttribute("pages", pages);
		model.addAttribute("shownFrom", all.isEmpty() ? 0 : current * size + 1);
		model.addAttribute("shownTo", Math.min(all.size(), current * size + size));
		model.addAttribute("status", status);
		model.addAttribute("group", group);
		model.addAttribute("office", office);
		model.addAttribute("q", q == null ? "" : q.trim());
		model.addAttribute("kinds", Kind.values());
		model.addAttribute("base", base);
		model.addAttribute("readOnly", readOnly);
		return "admin-users";
	}

	@GetMapping("/admin/users")
	public String list(@RequestParam(defaultValue = "active") String status, @RequestParam(defaultValue = "all") String group,
			@RequestParam(defaultValue = "all") String office, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") int page, Principal principal, Model model) {
		return render("/admin/users", false, status, group, office, q, page, principal, model);
	}

	/** The same list, read only, for HR and office directors. */
	@GetMapping("/staff")
	public String staff(@RequestParam(defaultValue = "active") String status, @RequestParam(defaultValue = "all") String group,
			@RequestParam(defaultValue = "all") String office, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") int page, Principal principal, Model model) {
		return render("/staff", true, status, group, office, q, page, principal, model);
	}

	@GetMapping("/staff/export")
	public org.springframework.http.ResponseEntity<byte[]> staffExport(@RequestParam(required = false) List<Long> ids,
			@RequestParam(defaultValue = "active") String status, @RequestParam(defaultValue = "all") String group,
			@RequestParam(defaultValue = "all") String office, @RequestParam(required = false) String q,
			Principal principal) {
		return export(ids, status, group, office, q, principal);
	}

	/** Export selected: the ticked people, or everyone the current filters show when nothing is ticked. */
	@GetMapping("/admin/users/export")
	public org.springframework.http.ResponseEntity<byte[]> export(@RequestParam(required = false) List<Long> ids,
			@RequestParam(defaultValue = "active") String status, @RequestParam(defaultValue = "all") String group,
			@RequestParam(defaultValue = "all") String office, @RequestParam(required = false) String q,
			Principal principal) {
		User actor = actor(principal);
		if (Kind.of(actor) == Kind.DIRECTOR && actor.getOffice() != null) office = actor.getOffice().name();
		List<Row> rows = filtered(actor, status, group, office, q, true).stream()
				.filter(r -> ids == null || ids.isEmpty() || ids.contains(r.id())).toList();
		// Where each office came from, so missing ones can be corrected by Staff ID.
		Set<Long> onProfile = users.findAll().stream().filter(u -> u.getOffice() != null).map(User::getId)
				.collect(Collectors.toSet());
		StringBuilder sb = new StringBuilder("Id,Staff ID,Name,Email,Group,Office,Office source,Status\n");
		for (Row r : rows) {
			sb.append(r.id()).append(',').append(csv(r.staffId())).append(',').append(csv(r.name())).append(',')
					.append(csv(r.email())).append(',').append(csv(r.kind().getLabel())).append(',')
					.append(csv(r.offices())).append(',')
					.append(csv(onProfile.contains(r.id()) ? "Profile" : r.offices().isEmpty() ? "Missing" : "From projects"))
					.append(',').append(r.active() ? "Active" : "Inactive").append('\n');
		}
		return org.springframework.http.ResponseEntity.ok()
				.header("Content-Disposition", "attachment; filename=\"wave-users.csv\"")
				.contentType(org.springframework.http.MediaType.parseMediaType("text/csv; charset=UTF-8"))
				.body(sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	/** Quotes a cell, and defuses spreadsheet formulas (a name starting with = + - @ must not run when opened). */
	private static String csv(String v) {
		String t = v == null ? "" : v;
		if (!t.isEmpty() && "=+-@".indexOf(t.charAt(0)) >= 0) t = "'" + t;
		return '"' + t.replace("\"", "\"\"") + '"';
	}

	@GetMapping("/admin/users/archived")
	public String archived(Principal principal, Model model) {
		User actor = actor(principal);
		model.addAttribute("rows", users.findAll().stream().filter(User::isArchived)
				.sorted(Comparator.comparing(User::getFullName, String.CASE_INSENSITIVE_ORDER))
				.map(u -> new Row(u.getId(), u.getUsername(), u.getFullName(), u.getEmail(), Kind.of(u), false, 0,
						mayEdit(actor, u), ""))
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
		if (target.isActive() && !target.isArchived()) {
			var taken = officeAdmins.refusal(target, picked);
			if (taken.isPresent()) {
				return org.springframework.http.ResponseEntity.badRequest().body(Map.of("error", taken.get()));
			}
		}
		jdbc.update("UPDATE user SET office = ? WHERE id = ?", picked == null ? null : picked.name(), id);
		List<String> now = peopleOffices.all().getOrDefault(id, List.of());
		return org.springframework.http.ResponseEntity.ok(Map.of("own", picked == null ? "" : picked.name(), "offices", now));
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.OfficeAdmins officeAdmins;

	@PostMapping("/admin/users/{id}/archive")
	public String archive(@PathVariable long id, Principal principal, HttpSession session,
			@RequestHeader(value = "Referer", required = false) String from) {
		return setArchived(id, true, principal, session, from);
	}

	@PostMapping("/admin/users/{id}/restore")
	public String restore(@PathVariable long id, Principal principal, HttpSession session) {
		return setArchived(id, false, principal, session, null);
	}

	/**
	 * Permanent removal of one or many accounts together with their own records (time, leave, assignments). Projects,
	 * tasks and subtasks stay. Only a Super Admin or Solutions Manager, and only after typing DELETE. Their own
	 * account, Super Admins and the system's default accounts are never removed.
	 */
	@PostMapping("/admin/users/delete")
	@Transactional
	public String deleteMany(@RequestParam(required = false) List<Long> ids,
			@RequestParam(defaultValue = "false") boolean allMatching, @RequestParam(defaultValue = "") String confirm,
			@RequestParam(defaultValue = "active") String status, @RequestParam(defaultValue = "all") String group,
			@RequestParam(defaultValue = "all") String office, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "false") boolean archivedList, Principal principal, HttpSession session) {
		String back = archivedList ? "/admin/users/archived" : "/admin/users";
		User actor = actor(principal);
		if (!manages(actor)) return notice(session, "error", "Only a Super Admin or Solutions Manager can delete accounts.", back);
		if (!"DELETE".equals(confirm.trim())) return notice(session, "error", "Nothing was deleted. Type DELETE to confirm.", back);
		java.util.Set<Long> wanted = new java.util.HashSet<>();
		if (allMatching && !archivedList) filtered(actor, status, group, office, q, true).forEach(r -> wanted.add(r.id()));
		else if (ids != null) wanted.addAll(ids);
		List<User> targets = users.findAllById(wanted).stream()
				.filter(u -> mayEdit(actor, u) && !u.getUsername().startsWith("DddDefault")).toList();
		if (targets.isEmpty()) return notice(session, "error", "Nothing was deleted: choose accounts you are allowed to delete.", back);
		String who = targets.stream().map(User::getUsername).collect(Collectors.joining(", "));
		String name = targets.size() == 1 ? targets.get(0).getFullName() : targets.size() + " accounts";
		List<Long> gone = targets.stream().map(User::getId).toList();
		users.flush();
		for (int from = 0; from < gone.size(); from += 500) remove(gone.subList(from, Math.min(gone.size(), from + 500)));
		activity.record(actor.getUsername(), "Deleted accounts", targets.size() + ": " + (who.length() > 900 ? who.substring(0, 900) + "..." : who),
				true, null, null);
		return notice(session, "success", name + " deleted permanently.", back);
	}

	/** Everything that is only about these people, then the accounts themselves. */
	private void remove(List<Long> ids) {
		String in = "(" + String.join(",", java.util.Collections.nCopies(ids.size(), "?")) + ")";
		Object[] a = ids.toArray();
		for (String[] t : new String[][] { { "productivity", "employee_id" }, { "leave_period", "employee_id" },
				{ "live_session", "employee_id" }, { "backfill_request", "employee_id" }, { "performance_score", "employee_id" },
				{ "project_assignment", "employee_id" }, { "project_lead", "user_id" }, { "qa_note", "employee_id" },
				{ "subtask_employee", "employee_id" }, { "supervisor_subtask", "supervisor_id" },
				{ "project_manager_task", "project_manager_id" }, { "user_notice", "user_id" }, { "approval_link", "user_id" },
				{ "password_reset_token", "user_id" }, { "user_restriction", "user_id" }, { "admin_role_right", "user_id" }, { "user_roles", "user_id" } }) {
			jdbc.update("delete from " + t[0] + " where " + t[1] + " in " + in, a);
		}
		jdbc.update("update user_notice set from_user_id = null where from_user_id in " + in, a); // what they sent stays
		jdbc.update("delete from `user` where id in " + in, a);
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
		if (!archive) {
			var taken = officeAdmins.refusal(target, target.getOffice());
			if (taken.isPresent()) return notice(session, "error", taken.get(), back);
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
		if (target == null || !mayChangeRole(actor, target)) {
			return notice(session, "error", "You cannot change that account.", "/admin/users");
		}
		List<Kind> kinds = new ArrayList<>(List.of(Kind.values()));
		kinds.remove(Kind.SUPERADMIN);
		if (!manages(actor) && Kind.of(target) != Kind.ADMIN) kinds.remove(Kind.ADMIN);
		model.addAttribute("person", target);
		model.addAttribute("kind", Kind.of(target));
		model.addAttribute("kinds", kinds);
		model.addAttribute("areas", Arrays.stream(Permission.values())
				.collect(Collectors.groupingBy(Permission::getArea, LinkedHashMap::new, Collectors.toList())));
		model.addAttribute("off", codes(id));
		model.addAttribute("locked", codes(actor.getId()));
		model.addAttribute("clientOptions", clients.findAll());
		Long linked = jdbc.query("select client_user_client_id from `user` where id = ?",
				rs -> rs.next() ? (Long) rs.getObject(1) : null, id);
		model.addAttribute("clientId", linked);
		model.addAttribute("mayGrantAdminRoles", Kind.of(actor) == Kind.SUPERADMIN && Kind.of(target) == Kind.ADMIN);
		model.addAttribute("changesAdminRoles", adminRoleRights.existsById(id));
		model.addAttribute("officeNow", target.getOffice() == null ? "" : target.getOffice().name());
		return "admin-user-edit";
	}

	@PostMapping("/admin/users/{id}")
	@Transactional
	public String save(@PathVariable long id, @RequestParam Kind kind,
			@RequestParam(required = false) List<Permission> allowed, @RequestParam(required = false) Long clientId,
			@RequestParam(required = false) String office, @RequestParam(defaultValue = "false") boolean adminRoles,
			Principal principal, HttpSession session) {
		User actor = actor(principal);
		User target = users.findById(id).orElse(null);
		if (target == null || !mayChangeRole(actor, target) || kind == Kind.SUPERADMIN
				|| (kind == Kind.ADMIN && !manages(actor) && Kind.of(target) != Kind.ADMIN)) {
			return notice(session, "error", "You cannot make that change.", "/admin/users");
		}
		Kind before = Kind.of(target);
		Set<String> had = codes(id);
		Set<String> mine = codes(actor.getId());

		boolean pmFamily = (before == Kind.PM || before == Kind.PMTM) && (kind == Kind.PM || kind == Kind.PMTM);
		if (kind != before && !pmFamily) {
			String blocker = blocker(id, before);
			if (blocker != null) return notice(session, "error", blocker, "/admin/users/" + id);
		}
		for (String name : kind == Kind.PMTM ? List.of("ROLE_MANAGER", "ROLE_PMTM") : List.of(kind.role)) {
			if (roles.findByName(name) == null) {
				Role created = new Role();
				created.setName(name);
				roles.save(created);
			}
		}

		restrictions.deleteAll(restrictions.findByUserId(id));
		restrictions.flush();
		for (Permission p : Permission.values()) {
			if (!p.appliesTo(kind == Kind.PMTM ? "PM" : kind.name())) continue;
			// Nobody can hand out, or take back, a permission they do not hold themselves.
			boolean off = mine.contains(p.name()) ? had.contains(p.name()) || kind != before
					: allowed == null || !allowed.contains(p);
			if (off) restrictions.save(new UserRestriction(id, p.name()));
		}

		if (kind != before) {
			if (before == Kind.EMPLOYEE) jdbc.update("delete from subtask_employee where employee_id = ?", id);
			jdbc.update("delete from user_roles where user_id = ?", id);
			for (String name : kind == Kind.PMTM ? List.of("ROLE_MANAGER", "ROLE_PMTM") : List.of(kind.role)) {
				jdbc.update("insert into user_roles (user_id, role_id) select ?, id from role where name = ? limit 1", id, name);
			}
			jdbc.update("update `user` set user_type = ? where id = ?", kind.type, id);
		}
		// Only a Super Admin gives this, and it goes when the person stops being an Admin.
		if (kind != Kind.ADMIN) {
			adminRoleRights.findById(id).ifPresent(adminRoleRights::delete);
		} else if (Kind.of(actor) == Kind.SUPERADMIN) {
			if (adminRoles) adminRoleRights.save(new ddd.wave.entity.AdminRoleRight(id));
			else adminRoleRights.findById(id).ifPresent(adminRoleRights::delete);
		}
		if (kind == Kind.CLIENT) {
			jdbc.update("update `user` set client_user_client_id = ? where id = ?",
					clientId != null && clients.existsById(clientId) ? clientId : null, id);
		}
		if (kind == Kind.DIRECTOR) {
			String o = office == null ? "" : office.trim();
			jdbc.update("update `user` set office = ? where id = ?", o.matches("NBO|PNH|VTE") ? o : null, id);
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
		if ((from == Kind.PM || from == Kind.PMTM) && count("select count(*) from project_manager_task where project_manager_id = ?", id) > 0) {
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
