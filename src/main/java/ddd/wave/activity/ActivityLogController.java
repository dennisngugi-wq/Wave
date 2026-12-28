package ddd.wave.activity;

import java.time.LocalDateTime;
import java.util.Locale;

import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.service.SettingsService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/** Admins and super admins read the log; only a super admin changes how long it is kept or deletes from it. */
@Controller
public class ActivityLogController {

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.repo.UserRepository users;

	private final ActivityLogRepository repo;
	private final ActivityLogService activity;
	private final SettingsService settings;

	public ActivityLogController(ActivityLogRepository repo, ActivityLogService activity, SettingsService settings) {
		this.repo = repo;
		this.activity = activity;
		this.settings = settings;
	}

	/** The user types, most access first: the order decides which one a person with two is called. */
	private static final java.util.Map<String, String> TYPES = new java.util.LinkedHashMap<>();
	static {
		for (String[] t : new String[][] { { "ROLE_SUPERADMIN", "Super admin" }, { "ROLE_ADMIN", "Admin" }, { "ROLE_DIRECTOR", "Office director" },
				{ "ROLE_SUPERVISOR", "Supervisor" }, { "ROLE_PMTM", "Project manager with task management" }, { "ROLE_MANAGER", "Project manager" },
				{ "ROLE_SOLUTIONS", "Solutions manager" }, { "ROLE_HR", "HR team" }, { "ROLE_EMPLOYEE", "Associate" }, { "ROLE_CLIENT", "Client" } }) {
			TYPES.put(t[0], t[1]);
		}
	}

	/** Username to user type, for the rows being shown. */
	private java.util.Map<String, String> typesOf(java.util.List<ActivityLog> rows) {
		var names = rows.stream().map(ActivityLog::getUsername).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
		java.util.Map<String, java.util.Set<String>> held = new java.util.HashMap<>();
		if (!names.isEmpty()) repo.rolesOf(names).forEach(r -> held.computeIfAbsent(String.valueOf(r[0]).toLowerCase(Locale.ROOT), k -> new java.util.HashSet<>()).add((String) r[1]));
		java.util.Map<String, String> out = new java.util.HashMap<>();
		names.forEach(n -> TYPES.entrySet().stream().filter(t -> held.getOrDefault(n.toLowerCase(Locale.ROOT), java.util.Set.of()).contains(t.getKey()))
				.findFirst().ifPresent(t -> out.put(n, t.getValue())));
		return out;
	}

	/** What the page is showing, so the downloads hold exactly the same records. */
	public record Filter(int days, String q, String user, String action, String result, java.time.LocalDate from, java.time.LocalDate to,
			String ip, String role, String office) {
		static Filter of(int days, String q, String user, String action, String result, String from, String to, String ip, String role, String office) {
			return new Filter(Math.max(1, Math.min(ActivityLogService.MAX_DAYS, days)), q.trim(), user.trim(), action.trim(),
					result.equals("ok") || result.equals("failed") ? result : "", date(from), date(to), ip.trim(), TYPES.containsKey(role) ? role : "",
					office.equals("NONE") || java.util.Arrays.stream(ddd.wave.util.Office.values()).anyMatch(o -> o.name().equals(office)) ? office : "");
		}

		private static java.time.LocalDate date(String v) {
			try {
				return v.isBlank() ? null : java.time.LocalDate.parse(v);
			} catch (java.time.format.DateTimeParseException e) {
				return null;
			}
		}

		/** Chosen dates replace the period. */
		LocalDateTime start() {
			return from != null ? from.atStartOfDay() : to != null ? LocalDateTime.of(2000, 1, 1, 0, 0) : LocalDateTime.now().minusDays(days);
		}

		LocalDateTime end() {
			return to != null ? to.plusDays(1).atStartOfDay() : LocalDateTime.now().plusDays(1);
		}
	}

	/**
	 * Whose records a person may see: super admins and admins without an office, everyone's; an admin or office director
	 * of an office, that office's; a director with no office, nothing.
	 */
	private record Viewer(boolean all, ddd.wave.util.Office office) {
	}

	private Viewer viewer(Authentication auth) {
		if (isSuper(auth)) return new Viewer(true, null);
		var office = users.findByUsername(auth.getName()).map(ddd.wave.entity.User::getOffice).orElse(null);
		boolean admin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
		return new Viewer(admin && office == null, office);
	}

	/** The usernames to show, or null for everyone. */
	private java.util.List<String> namesFor(Viewer who, String office) {
		java.util.List<String> names;
		if (!who.all()) names = who.office() == null ? java.util.List.of() : repo.usersOf(who.office());
		else if (office.equals("NONE")) names = repo.usersWithoutOffice();
		else if (!office.isEmpty()) names = repo.usersOf(ddd.wave.util.Office.valueOf(office));
		else return null;
		return names.isEmpty() ? java.util.List.of("") : names;
	}

	private java.util.Map<String, String> officesOf(java.util.List<ActivityLog> rows) {
		var names = rows.stream().map(ActivityLog::getUsername).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
		java.util.Map<String, String> out = new java.util.HashMap<>();
		if (!names.isEmpty()) repo.officesOf(names).forEach(r -> { if (r[1] != null) out.put(String.valueOf(r[0]), String.valueOf(r[1])); });
		return out;
	}

	private org.springframework.data.domain.Page<ActivityLog> find(Viewer who, Filter f, int page, int size) {
		var names = namesFor(who, f.office());
		return repo.search(f.start(), f.end(), f.q().toLowerCase(Locale.ROOT), f.user(), f.action(), f.result(), f.ip(), f.role(), names == null, names == null ? java.util.List.of("") : names, PageRequest.of(page, size));
	}

	@GetMapping("/admin/logs")
	public String logs(@RequestParam(defaultValue = "7") int days, @RequestParam(defaultValue = "") String q,
			@RequestParam(defaultValue = "") String user, @RequestParam(defaultValue = "") String action,
			@RequestParam(defaultValue = "") String result, @RequestParam(defaultValue = "") String from,
			@RequestParam(defaultValue = "") String to, @RequestParam(defaultValue = "") String ip,
			@RequestParam(defaultValue = "") String role, @RequestParam(defaultValue = "") String office, @RequestParam(defaultValue = "0") int page, Authentication auth, Model model) {
		Filter f = Filter.of(days, q, user, action, result, from, to, ip, role, office);
		Viewer who = viewer(auth);
		var found = find(who, f, Math.max(0, page), 100);
		model.addAttribute("officeOf", officesOf(found.getContent()));
		model.addAttribute("offices", ddd.wave.util.Office.values());
		model.addAttribute("allOffices", who.all());
		model.addAttribute("ownOffice", who.office());
		var mine = namesFor(who, "");
		boolean everyone = mine == null;
		var scope = everyone ? java.util.List.of("") : mine;
		model.addAttribute("rows", found);
		model.addAttribute("typeOf", typesOf(found.getContent()));
		model.addAttribute("types", TYPES);
		model.addAttribute("addresses", repo.addresses(everyone, scope));
		model.addAttribute("f", f);
		model.addAttribute("active", java.util.stream.Stream.of(f.user(), f.action(), f.result(), f.ip(), f.role(), f.office()).filter(v -> !v.isEmpty()).count()
				+ (f.from() == null ? 0 : 1) + (f.to() == null ? 0 : 1));
		model.addAttribute("users", repo.usernames(everyone, scope));
		model.addAttribute("actions", repo.actions(everyone, scope));
		model.addAttribute("retention", activity.retentionDays());
		model.addAttribute("canDelete", isSuper(auth));
		return "admin-logs";
	}

	@GetMapping("/admin/logs/export")
	public void export(@RequestParam(defaultValue = "7") int days, @RequestParam(defaultValue = "") String q,
			@RequestParam(defaultValue = "") String user, @RequestParam(defaultValue = "") String action,
			@RequestParam(defaultValue = "") String result, @RequestParam(defaultValue = "") String from,
			@RequestParam(defaultValue = "") String to, @RequestParam(defaultValue = "") String ip,
			@RequestParam(defaultValue = "") String role, @RequestParam(defaultValue = "") String office, @RequestParam(defaultValue = "xlsx") String format, Authentication auth,
			jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
		var rows = find(viewer(auth), Filter.of(days, q, user, action, result, from, to, ip, role, office), 0, 20000).getContent();
		java.io.File file = java.io.File.createTempFile("activity", ".xlsx");
		try (var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook(); var out = new java.io.FileOutputStream(file)) {
			var sheet = wb.createSheet("Activity log");
			String[] head = { "When", "User", "User type", "Office", "Action", "Detail", "Result", "IP address", "Computer" };
			var top = sheet.createRow(0);
			for (int i = 0; i < head.length; i++) top.createCell(i).setCellValue(head[i]);
			var when = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm:ss", Locale.ENGLISH);
			int n = 1;
			var kinds = typesOf(rows);
			var places = officesOf(rows);
			for (ActivityLog a : rows) {
				var row = sheet.createRow(n++);
				String[] v = { a.getAt().format(when), a.getUsername(), a.getUsername() == null ? null : kinds.get(a.getUsername()), a.getUsername() == null ? null : places.get(a.getUsername()), a.getAction(), a.getDetail(), a.isOk() ? "OK" : "Failed", a.getIp(), a.getComputer() };
				for (int i = 0; i < v.length; i++) row.createCell(i).setCellValue(v[i] == null ? "-" : v[i]);
			}
			wb.write(out);
		}
		try {
			ddd.wave.util.ReportDownloads.stream(file, "wave-activity-log", "Activity log", format, response);
		} finally {
			file.delete();
		}
	}

	@PostMapping("/superadmin/logs/retention")
	public String retention(@RequestParam int days, Authentication auth, HttpSession session) {
		int kept = ActivityLogService.clamp(days);
		settings.set(ActivityLogService.RETENTION, String.valueOf(kept), auth.getName());
		notice(session, "Logs are now kept for " + kept + " days.");
		return "redirect:/admin/logs";
	}

	@PostMapping("/superadmin/logs/purge")
	public String purge(@RequestParam int olderThan, Authentication auth, HttpServletRequest request, HttpSession session) {
		int age = ActivityLogService.clamp(olderThan), gone = activity.purge(age);
		// Recorded after the delete, so the fact that logs were removed always stays.
		activity.record(auth.getName(), "Logs deleted", gone + " records older than " + age + " days", true, request.getRemoteAddr(), null);
		notice(session, gone + (gone == 1 ? " record" : " records") + " older than " + age + " days deleted.");
		return "redirect:/admin/logs";
	}

	private static boolean isSuper(Authentication a) {
		return a.getAuthorities().stream().anyMatch(g -> g.getAuthority().equals("ROLE_SUPERADMIN"));
	}

	private static void notice(HttpSession session, String text) {
		session.setAttribute("waveNotice", text);
		session.setAttribute("waveNoticeType", "success");
	}
}
