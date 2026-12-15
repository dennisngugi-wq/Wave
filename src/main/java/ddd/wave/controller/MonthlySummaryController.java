package ddd.wave.controller;

import java.security.Principal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.entity.User;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.UserRepository;
import ddd.wave.service.MailService;
import ddd.wave.service.MonthlySummaryService;

/** Monthly work summaries: each employee's own page, and the admin's preview and sending. */
@Controller
public class MonthlySummaryController {

	private final MonthlySummaryService summaries;
	private final MailService mail;
	private final UserRepository users;
	private final EmployeeRepository employees;

	private final org.springframework.jdbc.core.JdbcTemplate jdbc;

	private final ddd.wave.repo.ProductivityRepository entries;

	public MonthlySummaryController(MonthlySummaryService summaries, MailService mail, UserRepository users,
			EmployeeRepository employees, org.springframework.jdbc.core.JdbcTemplate jdbc,
			ddd.wave.repo.ProductivityRepository entries) {
		this.entries = entries;
		this.jdbc = jdbc;
		this.summaries = summaries;
		this.mail = mail;
		this.users = users;
		this.employees = employees;
	}

	private static YearMonth parse(String month, YearMonth fallback) {
		try {
			return month == null || month.isBlank() ? fallback : YearMonth.parse(month);
		} catch (RuntimeException e) {
			return fallback;
		}
	}

	private static List<YearMonth> lastMonths() {
		List<YearMonth> l = new ArrayList<>();
		for (int i = 0; i < 12; i++) l.add(YearMonth.now().minusMonths(i));
		return l;
	}

	/** One square of the month calendar. */
	public record CalDay(java.time.LocalDate date, boolean inMonth, boolean weekend, boolean future, boolean today,
			boolean selected, long minutes, long units, int entries, boolean late, boolean leave, boolean manual) {
		public String time() { return minutes == 0 ? "" : String.format("%dh %02dm", minutes / 60, minutes % 60); }
		public boolean goal() { return minutes >= 8 * 60; }
	}

	@GetMapping("/employee/my-month")
	public String myMonth(@RequestParam(required = false) String month,
			@RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate day,
			Principal principal, Model model) {
		User me = users.findByUsername(principal.getName()).orElse(null);
		if (me == null) return "redirect:/dashboard";
		java.time.LocalDate today = java.time.LocalDate.now();
		if (day != null && day.isAfter(today)) day = today;
		YearMonth asked = day != null ? YearMonth.from(day) : parse(month, YearMonth.now());
		final YearMonth m = asked.isAfter(YearMonth.now()) ? YearMonth.now() : asked;
		java.time.LocalDate first = m.atDay(1), last = m.atEndOfMonth();
		java.time.LocalDate selected = day != null ? day : (YearMonth.from(today).equals(m) ? today : null);
		// Calendar: whole weeks, Monday first, with the days of the neighbouring months greyed out.
		java.time.LocalDate gridStart = first.minusDays(first.getDayOfWeek().getValue() - 1L);
		java.time.LocalDate gridEnd = last.plusDays(7L - last.getDayOfWeek().getValue());
		java.util.Map<java.time.LocalDate, List<ddd.wave.entity.Productivity>> byDay = new java.util.HashMap<>();
		for (ddd.wave.entity.Productivity p : entries.findByEmployee_IdAndDateBetweenOrderByDateAscStartTimeAsc(me.getId(), gridStart, gridEnd)) {
			byDay.computeIfAbsent(p.getDate(), k -> new ArrayList<>()).add(p);
		}
		List<List<CalDay>> weeks = new ArrayList<>();
		for (java.time.LocalDate d = gridStart; !d.isAfter(gridEnd); d = d.plusDays(1)) {
			if (d.getDayOfWeek() == java.time.DayOfWeek.MONDAY) weeks.add(new ArrayList<>());
			List<ddd.wave.entity.Productivity> list = byDay.getOrDefault(d, List.of());
			long mins = 0, units = 0;
			boolean late = false, leave = false, manual = false;
			for (ddd.wave.entity.Productivity p : list) {
				mins += p.getDuration() == null ? 0 : p.getDuration().toMinutes();
				units += p.getUnitsCompleted();
				late |= p.isLate();
				manual |= "MANUAL".equals(p.getEntryMode());
				leave |= p.getSubtask() != null && ddd.wave.config.CompanyActivity.isLeave(p.getSubtask().getSubtaskName());
			}
			weeks.get(weeks.size() - 1).add(new CalDay(d, YearMonth.from(d).equals(m), d.getDayOfWeek().getValue() > 5,
					d.isAfter(today), d.equals(today), d.equals(selected), mins, units, list.size(), late, leave, manual));
		}
		model.addAttribute("weeks", weeks);
		model.addAttribute("selectedDay", selected);
		model.addAttribute("dayEntries", selected == null ? List.of() : byDay.getOrDefault(selected, List.of()));
		model.addAttribute("lateCount", byDay.entrySet().stream().filter(e -> YearMonth.from(e.getKey()).equals(m))
				.flatMap(e -> e.getValue().stream()).filter(ddd.wave.entity.Productivity::isLate).count());
		model.addAttribute("thisMonth", YearMonth.now());
		model.addAttribute("today", today);
		model.addAttribute("s", summaries.summaries(m, me.getId()).stream().findFirst().orElse(null));
		// A day picked in the calendar narrows the "By subtask" table to that day.
		final java.time.LocalDate pickedDay = day;
		model.addAttribute("dayFilter", pickedDay);
		model.addAttribute("tableSummary", pickedDay == null ? model.getAttribute("s")
				: summaries.summaries(pickedDay, pickedDay, me.getId()).stream().findFirst().orElse(null));
		model.addAttribute("month", m);
		model.addAttribute("months", lastMonths());
		model.addAttribute("prevMonth", m.minusMonths(1));
		model.addAttribute("nextMonth", m.isBefore(YearMonth.now()) ? m.plusMonths(1) : null);
		return "employee-my-month";
	}

	/** One person in the list beside the preview. */
	public record Person(long id, String name, String staffId, String office, String email, long days, String time, boolean worked) {
	}

	@GetMapping("/admin/monthly-summaries")
	public String admin(@RequestParam(required = false) String month, @RequestParam(required = false) Long employeeId,
			Model model) {
		YearMonth m = parse(month, YearMonth.now().minusMonths(1));
		var all = summaries.summaries(m, null);
		model.addAttribute("month", m);
		model.addAttribute("months", lastMonths());
		model.addAttribute("all", all);
		// Everyone who can receive a summary, with their month's figures when they have any.
		java.util.Map<Long, MonthlySummaryService.Summary> worked = new java.util.HashMap<>();
		all.forEach(x -> worked.put(x.employeeId(), x));
		List<Person> people = jdbc.query("""
				select id, coalesce(nullif(trim(full_name), ''), username) name, username, office, email from user
				where user_type = 'Employee' and is_active and not archived order by name""", (rs, i) -> {
			var w = worked.get(rs.getLong("id"));
			String email = rs.getString("email");
			return new Person(rs.getLong("id"), rs.getString("name"), rs.getString("username"), rs.getString("office"),
					email != null && email.contains("@") ? email : null, w == null ? 0 : w.days(), w == null ? "-" : w.time(), w != null && w.entries() > 0);
		});
		Long chosen = employeeId != null ? employeeId
				: people.stream().filter(Person::worked).map(Person::id).findFirst().orElse(people.isEmpty() ? null : people.get(0).id());
		var pick = chosen == null ? null : summaries.summaries(m, chosen).stream().findFirst().orElse(null);
		model.addAttribute("pick", pick);
		model.addAttribute("peopleRows", people);
		model.addAttribute("offices", people.stream().map(Person::office).filter(java.util.Objects::nonNull).distinct().sorted().toList());
		var email = pick == null ? null : summaries.email(pick);
		model.addAttribute("preview", email == null ? null
				: mail.page(email.html(), "/images/logo.png").replace("<head>", "<head><base target=\"_blank\">"));
		model.addAttribute("previewSubject", email == null ? null : email.subject());
		var c = mail.config();
		model.addAttribute("fromName", c.fromName() == null || c.fromName().isBlank() ? "WAVE" : c.fromName());
		model.addAttribute("fromAddress", c.from() == null || c.from().isBlank() ? null : c.from());
		model.addAttribute("sendDate", m.plusMonths(1).atDay(1));
		model.addAttribute("employeesTotal", people.size());
		model.addAttribute("withEntries", people.stream().filter(Person::worked).count());
		model.addAttribute("withEmail", people.stream().filter(x -> x.worked() && x.email() != null).count());
		model.addAttribute("noEmail", people.stream().filter(x -> x.email() == null).count());
		model.addAttribute("monthlyOn", summaries.monthlyOn());
		model.addAttribute("mailOn", mail.isEnabled());
		return "admin-monthly-summaries";
	}

	@PostMapping("/admin/monthly-summaries/test")
	public String sendTest(@RequestParam String month, @RequestParam Long employeeId, Principal principal, RedirectAttributes ra) {
		YearMonth m = parse(month, YearMonth.now().minusMonths(1));
		User me = users.findByUsername(principal.getName()).orElse(null);
		var s = summaries.summaries(m, employeeId).stream().findFirst().orElse(null);
		var e = s == null ? null : summaries.email(s);
		boolean ok = me != null && e != null && mail.sendNow(new MailService.Outgoing(me.getEmail(), me.getFullName(), "[Test] " + e.subject(),
				e.html(), null, "monthly-summary", null, principal.getName()));
		ra.addFlashAttribute("waveNotice", ok ? "A test copy was sent to " + me.getEmail() + "."
				: mail.isEnabled() ? "The test email could not be sent. Settings › Email › Activity shows why." : "Email is switched off, so nothing was sent. Switch it on under Settings › Email.");
		if (!ok) ra.addFlashAttribute("waveNoticeType", "error");
		return "redirect:/admin/monthly-summaries?month=" + m + "&employeeId=" + employeeId;
	}

	@PostMapping("/admin/monthly-summaries/send-all")
	public String sendAll(@RequestParam String month, Principal principal, RedirectAttributes ra) {
		YearMonth m = parse(month, YearMonth.now().minusMonths(1));
		if (!mail.isEnabled()) {
			ra.addFlashAttribute("waveNotice", "Email is switched off, so nothing was sent. Switch it on under Settings › Email.");
			ra.addFlashAttribute("waveNoticeType", "error");
			return "redirect:/admin/monthly-summaries?month=" + m;
		}
		String batch = MailService.newBatch();
		int n = summaries.sendAll(m, batch, principal.getName());
		ra.addFlashAttribute("waveNotice", n + " summaries for " + m + " are on their way. This page shows each one as it is sent.");
		return "redirect:/messages/sent/" + batch;
	}
}
