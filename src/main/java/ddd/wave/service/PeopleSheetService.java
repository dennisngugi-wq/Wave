package ddd.wave.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import ddd.wave.entity.Admin;
import ddd.wave.entity.Employee;
import ddd.wave.entity.HrTeam;
import ddd.wave.entity.OfficeDirector;
import ddd.wave.entity.ProjectManager;
import ddd.wave.entity.Role;
import ddd.wave.entity.SheetSource;
import ddd.wave.entity.SolutionsManager;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Supervisor;
import ddd.wave.entity.User;
import ddd.wave.repo.RoleRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.UserRepository;
import ddd.wave.util.Office;

/**
 * A "People" data source: Staff ID, Full Name, Email, User Type, Office. It creates accounts, keeps names, emails and
 * offices in step, and archives the accounts it listed earlier and no longer does. It never sends email, never deletes
 * and never touches a Super Admin. Every tab that has the headings is read.
 */
@Service
public class PeopleSheetService {

	/** What a row's User Type means; anything not listed here is an associate. */
	private enum Type {
		ASSOCIATE("associate", "ROLE_EMPLOYEE"), SOLUTIONS("solution engineer", "ROLE_SOLUTIONS"), PM("manager", "ROLE_MANAGER"),
		PMTM("project manager with task management", "ROLE_MANAGER", "ROLE_PMTM"), SUPERVISOR("supervisor", "ROLE_SUPERVISOR"),
		ADMIN("admin", "ROLE_ADMIN"), HR("HR", "ROLE_HR"), DIRECTOR("office director", "ROLE_DIRECTOR");

		final String label;
		final List<String> roles;

		Type(String label, String... roles) {
			this.label = label;
			this.roles = List.of(roles);
		}

		User create() {
			return switch (this) {
				case ASSOCIATE -> new Employee();
				case SOLUTIONS -> new SolutionsManager();
				case PM, PMTM -> new ProjectManager();
				case SUPERVISOR -> new Supervisor();
				case ADMIN -> new Admin();
				case HR -> new HrTeam();
				case DIRECTOR -> new OfficeDirector();
			};
		}
	}

	private static final Map<String, String> HEADINGS = new HashMap<>();
	static {
		for (String h : new String[] { "staff id", "staffid", "staff no", "staff number", "employee id", "employeeid", "username" }) HEADINGS.put(h, "id");
		for (String h : new String[] { "full name", "fullname", "name" }) HEADINGS.put(h, "name");
		for (String h : new String[] { "email", "email address" }) HEADINGS.put(h, "email");
		for (String h : new String[] { "user type", "usertype", "type", "role" }) HEADINGS.put(h, "type");
		for (String h : new String[] { "office", "location" }) HEADINGS.put(h, "office");
	}

	private final UserRepository users;
	private final RoleRepository roles;
	private final SubtaskRepository subtasks;
	private final AccountEmails accounts;
	private final OfficeAdmins officeAdmins;

	@Value("${wave.default.subtaskNames}")
	private List<String> defaultSubtaskNames;

	public PeopleSheetService(UserRepository users, RoleRepository roles, SubtaskRepository subtasks, AccountEmails accounts,
			OfficeAdmins officeAdmins) {
		this.officeAdmins = officeAdmins;
		this.users = users;
		this.roles = roles;
		this.subtasks = subtasks;
		this.accounts = accounts;
	}

	/** Call inside a transaction. Returns the report to show. */
	String apply(SheetSource source, Workbook wb) {
		List<Map<String, String>> rows = new ArrayList<>();
		List<String> read = new ArrayList<>(), skipped = new ArrayList<>();
		for (Sheet sheet : wb) {
			int before = rows.size();
			if (read(sheet, rows)) read.add(sheet.getSheetName().trim() + " (" + (rows.size() - before) + " rows)");
			else skipped.add(sheet.getSheetName().trim());
		}
		if (rows.isEmpty()) {
			throw new IllegalArgumentException("No people found. A tab needs the headings Staff ID and Full Name, with Email, User Type and Office.");
		}

		Map<String, User> byId = new HashMap<>(), byEmail = new HashMap<>();
		for (User u : users.findAll()) {
			byId.put(low(u.getUsername()), u);
			if (u.getEmail() != null) byEmail.put(low(u.getEmail()), u);
		}
		Set<String> dropped = lines(source.getDroppedKeys()), old = lines(source.getItemKeys()), held = new LinkedHashSet<>();
		Map<String, Role> roleCache = new HashMap<>();
		List<Subtask> downtime = defaultSubtaskNames.isEmpty() ? List.of() : subtasks.findBySubtaskNameIn(defaultSubtaskNames);
		Map<Type, Integer> made = new LinkedHashMap<>();
		Set<String> seen = new HashSet<>();
		List<String> otherType = new ArrayList<>(), bad = new ArrayList<>(), unknownType = new ArrayList<>(),
				officeTaken = new ArrayList<>();
		String password = null; // nobody knows it: "Send Login Email" sets a real one
		int updated = 0, restored = 0, archived = 0, superAdmins = 0, noEmail = 0;

		for (var row : rows) {
			String id = row.getOrDefault("id", ""), name = row.getOrDefault("name", ""), email = row.getOrDefault("email", "");
			if (id.isEmpty() || id.toUpperCase(Locale.ROOT).startsWith("EXAMPLE")) continue;
			if (!seen.add(low(id))) continue;
			held.add("A|" + low(id));
			User u = byId.get(low(id));
			String typed = low(row.getOrDefault("type", "")).replaceAll("[^a-z]+", " ").trim();
			if (typed.startsWith("super admin") || typed.equals("superadmin")) {
				superAdmins++;
				continue;
			}
			Type type = type(typed);
			if (type == null) {
				unknownType.add(id);
				type = Type.ASSOCIATE; // the least access
			}
			Office office = office(row.getOrDefault("office", ""));
			boolean emailOk = email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
			User holder = emailOk ? byEmail.get(low(email)) : null;

			if (u == null) {
				if (name.isEmpty() || holder != null) {
					bad.add(id);
					continue;
				}
				u = type.create();
				u.setUsername(id);
				u.setFullName(name);
				u.setEmail(emailOk ? email : null);
				if (!emailOk) noEmail++;
				if (officeAdmins.refusal(u, office).isPresent()) {
					officeTaken.add(id);
					continue;
				}
				u.setOffice(office);
				if (password == null) password = accounts.unusablePassword();
				u.setPassword(password);
				u.setMustChangePassword(true);
				u.setActive(true);
				Set<Role> mine = new HashSet<>();
				for (String r : type.roles) mine.add(roleCache.computeIfAbsent(r, this::role));
				u.setRoles(mine);
				if (u instanceof Employee e) {
					e.setSubtasks(new ArrayList<>(downtime));
					downtime.forEach(s -> s.getEmployees().add(e));
				}
				users.save(u);
				byId.put(low(id), u);
				if (emailOk) byEmail.put(low(email), u);
				made.merge(type, 1, Integer::sum);
				continue;
			}

			if (is(u, "ROLE_SUPERADMIN") || u.getUsername().startsWith("DddDefault")) {
				superAdmins++;
				continue;
			}
			boolean changed = false;
			if (!name.isEmpty() && !name.equals(u.getFullName())) {
				u.setFullName(name);
				changed = true;
			}
			if (emailOk && !email.equalsIgnoreCase(u.getEmail()) && (holder == null || holder == u)) {
				u.setEmail(email);
				byEmail.put(low(email), u);
				changed = true;
			}
			if (office != null && office != u.getOffice() && u.isActive() && !u.isArchived()
					&& officeAdmins.refusal(u, office).isPresent()) {
				officeTaken.add(id);
			} else if (office != null && office != u.getOffice()) {
				u.setOffice(office);
				changed = true;
			}
			if (changed) updated++;
			// Moving an account to another role can break the records that point at it: that stays a person's decision.
			if (!typed.isEmpty() && !is(u, type.roles.get(0))) otherType.add(u.getUsername());
			boolean back = dropped.contains("A|" + low(id));
			if (back && officeAdmins.refusal(u, u.getOffice()).isPresent()) {
				officeTaken.add(id);
			} else if (dropped.remove("A|" + low(id))) {
				u.setArchived(false);
				u.setActive(true);
				restored++;
			}
		}

		Set<String> gone = new LinkedHashSet<>(old);
		gone.removeAll(held);
		boolean tooMany = gone.size() > 20 && gone.size() * 2 > old.size();
		if (tooMany) {
			held.addAll(old);
		} else {
			for (String key : gone) {
				User u = byId.get(key.substring(2));
				if (u == null || u.isArchived() || is(u, "ROLE_SUPERADMIN") || u.getUsername().startsWith("DddDefault")) continue;
				u.setArchived(true);
				u.setActive(false);
				dropped.add(key);
				archived++;
			}
		}
		source.setItemKeys(String.join("\n", held));
		source.setDroppedKeys(String.join("\n", dropped));

		StringBuilder out = new StringBuilder();
		if (!made.isEmpty()) {
			out.append("New accounts: ").append(String.join(", ", made.entrySet().stream().map(e -> e.getValue() + " " + e.getKey().label).toList()))
					.append(". No emails were sent: use Send Login Email.");
		}
		if (updated > 0) out.append(" Updated: ").append(updated).append('.');
		if (restored > 0) out.append(" Restored: ").append(restored).append('.');
		if (archived > 0) out.append(" Archived because they are no longer listed: ").append(archived).append('.');
		if (tooMany) out.append(" More than half of the people are missing, so nobody was archived. Check the sheet is complete.");
		if (noEmail > 0) out.append(" New without a valid email: ").append(noEmail).append('.');
		say(out, " Type differs from WAVE, change under Users & Roles: ", otherType);
		say(out, " Type not recognised, treated as associate: ", unknownType);
		say(out, " Not added, moved or restored because the office already has an admin: ", officeTaken);
		say(out, " Skipped (no name, or email used by someone else): ", bad);
		if (superAdmins > 0) out.append(" Super admins are never changed from a sheet.");
		if (out.length() == 0) out.append("No new data. Everyone in the source is already in WAVE.");
		out.append(" Tabs read: ").append(String.join(", ", read)).append('.');
		say(out, " Not read (no Staff ID and Full Name headings): ", skipped);
		return out.toString().trim();
	}

	private static void say(StringBuilder out, String what, List<String> who) {
		if (who.isEmpty()) return;
		out.append(what).append(String.join(", ", who.subList(0, Math.min(5, who.size()))));
		if (who.size() > 5) out.append(" and ").append(who.size() - 5).append(" more");
		out.append('.');
	}

	private boolean read(Sheet sheet, List<Map<String, String>> into) {
		DataFormatter fmt = new DataFormatter(Locale.ROOT);
		Map<Integer, String> head = null;
		int looked = 0;
		for (Row row : sheet) {
			Map<Integer, String> cells = new LinkedHashMap<>();
			row.forEach(c -> {
				String v = c.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
						? java.math.BigDecimal.valueOf(c.getNumericCellValue()).stripTrailingZeros().toPlainString()
						: fmt.formatCellValue(c).trim();
				if (!v.isEmpty()) cells.put(c.getColumnIndex(), v.length() > 200 ? v.substring(0, 200) : v);
			});
			if (head == null) {
				Map<Integer, String> found = new LinkedHashMap<>();
				cells.forEach((i, v) -> {
					String field = HEADINGS.get(low(v).replace('_', ' ').replaceAll("\\s+", " "));
					if (field != null && !found.containsValue(field)) found.put(i, field);
				});
				if (found.containsValue("id") && found.containsValue("name")) head = found;
				else if (++looked >= 30) return false;
				continue;
			}
			Map<String, String> record = new HashMap<>();
			for (var h : head.entrySet()) record.put(h.getValue(), cells.getOrDefault(h.getKey(), ""));
			if (record.values().stream().anyMatch(v -> !v.isEmpty())) into.add(record);
		}
		return head != null;
	}

	/** null when the words are not a type WAVE knows. */
	private static Type type(String t) {
		return switch (t.replaceAll("s$", "")) {
			case "", "associate", "employee", "other", "staff", "agent" -> Type.ASSOCIATE;
			case "solution engineer", "solution", "solution manager", "se" -> Type.SOLUTIONS;
			case "manager", "project manager", "pm" -> Type.PM;
			case "project manager with task management", "pmtm" -> Type.PMTM;
			case "supervisor", "team lead", "team leader" -> Type.SUPERVISOR;
			case "admin", "administrator" -> Type.ADMIN;
			case "hr", "hr team" -> Type.HR;
			case "office director", "director" -> Type.DIRECTOR;
			default -> null;
		};
	}

	private Role role(String name) {
		// Some databases hold a role twice: take the oldest rather than failing.
		var held = roles.findAll().stream().filter(x -> name.equals(x.getName()))
				.min(java.util.Comparator.comparing(x -> ((Number) x.getId()).longValue()));
		if (held.isPresent()) return held.get();
		Role r = new Role();
		r.setName(name);
		return roles.save(r);
	}

	private static boolean is(User u, String role) {
		return u.getRoles().stream().anyMatch(r -> r.getName().equals(role));
	}

	private static Office office(String v) {
		for (Office o : Office.values())
			if (o.name().equalsIgnoreCase(v.trim())) return o;
		return null;
	}

	private static Set<String> lines(String text) {
		Set<String> out = new LinkedHashSet<>(text == null ? List.of() : List.of(text.split("\n")));
		out.remove("");
		return out;
	}

	private static String low(String s) {
		return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
	}
}
