package ddd.wave.service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Each person's month in WAVE: days worked, time, units and how each subtask compares with its target. Shown in WAVE
 * ("My month"), and emailed on the 1st when monthly emails are switched on.
 */
@Service
public class MonthlySummaryService {

	private static final Logger log = LoggerFactory.getLogger(MonthlySummaryService.class);
	private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy");

	private final JdbcTemplate jdbc;
	private final MailService mail;
	private final boolean monthlyDefault;
	private final SettingsService settings;

	private final EmailTemplates templates;

	public MonthlySummaryService(JdbcTemplate jdbc, MailService mail, SettingsService settings, EmailTemplates templates,
			@Value("${wave.mail.monthly.enabled:false}") boolean monthlyDefault) {
		this.templates = templates;
		this.jdbc = jdbc;
		this.mail = mail;
		this.settings = settings;
		this.monthlyDefault = monthlyDefault;
	}

	/** Whether the summaries go out by themselves on the 1st (Settings > Email). */
	public boolean monthlyOn() {
		return settings.flag("mail.monthly", monthlyDefault);
	}

	public record Line(String project, String subtask, String unit, int target, long entries, long minutes, long units,
			String perHour, String ofTarget, boolean downtime) {
		public Line(String project, String subtask, String unit, int target, long entries, long minutes, long units, String perHour, String ofTarget) {
			this(project, subtask, unit, target, entries, minutes, units, perHour, ofTarget, false);
		}

		public String time() {
			return minutes / 60 + "h " + String.format("%02d", minutes % 60) + "m";
		}

		/** Same results as My Logs: {label, tone, hint}. Leave, downtime and hours-only time are recorded, not judged. */
		public String[] result() {
			if (ddd.wave.config.CompanyActivity.isLeave(subtask)) return new String[] { "Leave", "info", "Time away from work: recorded, not measured against a target" };
			if (downtime) return new String[] { "Downtime", "", "Meetings, training, breaks or tool issues: recorded time, no output expected" };
			if ("HOURS".equals(unit) && units <= 0) return new String[] { "Time recorded", "", "Counted in hours only, so there is no units target" };
			if (target <= 0) return new String[] { "No target set", "", "Units were recorded but this subtask has no target yet" };
			if ("-".equals(ofTarget)) return new String[] { "-", "", "" };
			int pct = Integer.parseInt(ofTarget.replace("%", ""));
			String hint = ofTarget + " of the target of " + target + " an hour";
			if (pct >= 120) return new String[] { "Exceeded target", "good", hint };
			if (pct >= 100) return new String[] { "Met target", "good", hint };
			if (pct >= 80) return new String[] { "Close to target", "warn", hint };
			return new String[] { "Below target", "bad", hint };
		}

		public boolean measured() {
			return !"-".equals(ofTarget);
		}
	}

	public record Summary(long employeeId, String name, String staffId, String email, YearMonth month, long days,
			long minutes, long units, long entries, long leaveDays, List<Line> lines) {
		public String monthLabel() {
			return month.format(MONTH);
		}

		public String time() {
			return minutes / 60 + "h " + String.format("%02d", minutes % 60) + "m";
		}
	}

	private static final String SQL = "select x.employee_id, coalesce(concat(p.project_code, ' ', p.project_name), '-') proj, "
			+ "trim(s.subtask_name) sub, s.unit_type, s.target_productivity, count(*) n, coalesce(sum(x.duration), 0) dur, "
			+ "coalesce(sum(x.units_completed), 0) units, count(distinct x.date) days, "
			+ "max(case when s.id in (select ts_d.subtask_id from task_subtask ts_d join task t_d on t_d.id = ts_d.task_id "
			+ "where lower(trim(t_d.task_name)) in ('company downtime', 'project downtime', 'project down time')) then 1 else 0 end) dt "
			+ "from productivity x join subtask s on s.id = x.subtask_id left join project p on p.id = x.project_id "
			+ "where x.date between ? and ? %s group by x.employee_id, proj, sub, s.unit_type, s.target_productivity "
			+ "order by x.employee_id, proj, sub";

	/** Everyone with entries in the month, or one person (employeeId). */
	public List<Summary> summaries(YearMonth month, Long employeeId) {
		return summaries(month.atDay(1), month.atEndOfMonth(), employeeId);
	}

	/** The same summary for any period (for one person when employeeId is given). */
	public List<Summary> summaries(LocalDate from, LocalDate to, Long employeeId) {
		YearMonth month = YearMonth.from(from);
		List<Map<String, Object>> rows = employeeId == null ? jdbc.queryForList(String.format(SQL, ""), from, to)
				: jdbc.queryForList(String.format(SQL, "and x.employee_id = ?"), from, to, employeeId);
		Map<Long, List<Map<String, Object>>> byPerson = new LinkedHashMap<>();
		rows.forEach(r -> byPerson.computeIfAbsent(((Number) r.get("employee_id")).longValue(), k -> new ArrayList<>()).add(r));
		if (employeeId != null) byPerson.putIfAbsent(employeeId, new ArrayList<>());
		List<Summary> out = new ArrayList<>();
		for (var e : byPerson.entrySet()) {
			var who = jdbc.queryForList("select full_name, username, email from user where id = ?", e.getKey());
			if (who.isEmpty()) continue;
			long minutes = 0, units = 0, entries = 0;
			long days = e.getValue().isEmpty() ? 0 : jdbc.queryForObject(
					"select count(distinct date) from productivity where employee_id = ? and date between ? and ?", Long.class,
					e.getKey(), from, to);
			long leave = 0;
			List<Line> lines = new ArrayList<>();
			for (var r : e.getValue()) {
				long m = ((Number) r.get("dur")).longValue() / 60_000_000_000L, u = ((Number) r.get("units")).longValue(),
						n = ((Number) r.get("n")).longValue();
				int target = ((Number) r.get("target_productivity")).intValue();
				String unit = String.valueOf(r.get("unit_type"));
				String sub = String.valueOf(r.get("sub"));
				if (ddd.wave.config.CompanyActivity.isLeave(sub)) leave += ((Number) r.get("days")).longValue();
				boolean downtime = ((Number) r.get("dt")).intValue() == 1;
				boolean measured = (!"HOURS".equals(unit) || (u > 0 && target > 0)) && !downtime && !ddd.wave.config.CompanyActivity.isLeave(sub) && m > 0;
				double ph = measured ? u * 60.0 / m : 0;
				lines.add(new Line(String.valueOf(r.get("proj")), sub, unit, target, n, m, u, measured ? String.format("%.1f", ph) : "-",
						measured && target > 0 ? Math.round(ph * 100 / target) + "%" : "-", downtime));
				minutes += m;
				units += u;
				entries += n;
			}
			var w = who.get(0);
			out.add(new Summary(e.getKey(), String.valueOf(w.get("full_name")), String.valueOf(w.get("username")),
					w.get("email") == null ? null : String.valueOf(w.get("email")), month, days, minutes, units, entries, leave, lines));
		}
		return out;
	}

	public EmailTemplates.Rendered email(Summary s) {
		// A month without any work gets a short, plain message: no empty figures or table.
		if (s.entries() == 0)
			return templates.render("monthly-none", s.name(), s.email(), java.util.Map.of("month", s.monthLabel()), null,
					mail.link("/employee/my-month?month=" + s.month()), null, null);
		return templates.render("monthly-summary", s.name(), s.email(), java.util.Map.of("month", s.monthLabel()), table(s),
				mail.link("/employee/my-month?month=" + s.month()), null, null);
	}

	public String emailBody(Summary s) {
		return email(s).html();
	}

	/** Figures and per-subtask lines for one person, as email HTML. Nothing when no work was recorded. */
	public String table(Summary s) {
		if (s.entries() == 0) return "";
		StringBuilder b = new StringBuilder();
		long subtasks = s.lines().stream().filter(l -> !ddd.wave.config.CompanyActivity.isLeave(l.subtask())).count();
		b.append(MailService.statCards(new String[][] {
				{ "Days worked", String.valueOf(s.days()), s.entries() + (s.entries() == 1 ? " entry" : " entries") },
				{ "Time logged", s.time(), "in " + s.monthLabel() },
				{ "Units", String.valueOf(s.units()), "on " + subtasks + (subtasks == 1 ? " subtask" : " subtasks") },
				{ "Leave days", String.valueOf(s.leaveDays()), "working days" } }));
		String[] heads = { "Project", "Subtask", "Time", "Units", "Units/hr", "Target/hr", "Result" };
		b.append("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"").append(MailService.TABLE).append("\"><tr>");
		for (int i = 0; i < heads.length; i++) b.append("<th style=\"").append(MailService.th(i, i >= 2)).append("\">").append(heads[i]).append("</th>");
		b.append("</tr>");
		int row = 0;
		for (Line l : s.lines()) {
			String[] res = l.result();
			String colour = switch (res[1]) { case "good" -> "#12804a"; case "warn" -> "#b26b00"; case "bad" -> "#c0392b"; case "info" -> "#304675"; default -> "#667085"; };
			List<Object> vals = List.of(l.project(), l.subtask(), l.time(), l.measured() || l.units() > 0 ? l.units() : "-", l.perHour(), l.measured() ? l.target() : "-",
					l.measured() ? l.ofTarget() + " · " + res[0] : res[0]);
			b.append("<tr>");
			for (int i = 0; i < vals.size(); i++)
				b.append("<td style=\"").append(MailService.td(row, i, (i >= 2 ? "text-align:right;white-space:nowrap;" : "") + (i == 1 ? "font-weight:600;" : "")
						+ (i == 6 ? "font-weight:700;color:" + colour + ";" : ""))).append("\">").append(MailService.esc(vals.get(i))).append("</td>");
			b.append("</tr>");
			row++;
		}
		return b.append("</table>").toString();
	}

	public String subject(Summary s) {
		return email(s).subject();
	}

	/** Queues the month's summary for every active employee who worked; returns how many were queued. */
	public int sendAll(YearMonth month, String batch, String by) {
		int queued = 0;
		for (Summary s : summaries(month, null)) {
			Boolean ok = jdbc.queryForObject("select user_type = 'Employee' and is_active and not archived from user where id = ?",
					Boolean.class, s.employeeId());
			if (!Boolean.TRUE.equals(ok) || s.email() == null || s.entries() == 0) continue; // nothing to report: no email
			var e = email(s);
			if (mail.send(new MailService.Outgoing(s.email(), s.name(), e.subject(), e.html(), null, "monthly-summary", batch, by)) != null) queued++;
		}
		log.info("monthly summaries for {}: {} queued", month, queued);
		return queued;
	}

	public int sendAll(YearMonth month) {
		return sendAll(month, MailService.newBatch(), null);
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.cluster.SharedCounters counts;

	@Scheduled(cron = "${wave.mail.monthly.cron:0 0 7 1 * *}")
	public void monthly() {
		if (!monthlyOn() || !mail.isEnabled()) return;
		if (!counts.claim("monthly-summaries", java.time.Duration.ofHours(12))) return; // one server sends them
		sendAll(YearMonth.now().minusMonths(1));
	}
}
