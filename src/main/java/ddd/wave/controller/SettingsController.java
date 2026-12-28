package ddd.wave.controller;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.service.MailService;
import ddd.wave.service.MonthlySummaryService;
import ddd.wave.service.SettingsService;

/**
 * Settings changed in the app instead of in code: for admins, super admins and solutions managers. Each module gets
 * its own section (/settings/<module>); today that is email. A new module adds a section and keys with its prefix.
 */
@Controller
public class SettingsController {

	private final SettingsService settings;
	private final MailService mail;
	private final MonthlySummaryService monthly;
	private final ddd.wave.service.EmailTemplates templates;
	private final ddd.wave.repo.EmailLogRepository logs;

	private final org.springframework.jdbc.core.JdbcTemplate jdbc;

	private static boolean has(Authentication a, String... roles) {
		return a != null && a.getAuthorities().stream().anyMatch(g -> java.util.Arrays.asList(roles).contains(g.getAuthority().replace("ROLE_", "")));
	}

	/** Which email tabs this person sees: the account (admins), the wording (and managers), sent emails (and supervisors). */
	private static void tabs(Authentication a, Model model) {
		model.addAttribute("canAccount", has(a, "ADMIN", "SUPERADMIN", "SOLUTIONS"));
		model.addAttribute("canTemplates", has(a, "ADMIN", "SUPERADMIN", "SOLUTIONS", "MANAGER"));
	}

	/** The signed-in person's name and address, used as the example recipient in previews. */
	private String[] me(Authentication a) {
		var r = jdbc.queryForList("select full_name, email, username from user where username = ?", a.getName());
		if (r.isEmpty()) return new String[] { "Colleague", "" };
		String email = r.get(0).get("email") == null ? "" : String.valueOf(r.get(0).get("email"));
		if (email.isBlank() && String.valueOf(r.get(0).get("username")).contains("@")) email = String.valueOf(r.get(0).get("username"));
		Object full = r.get(0).get("full_name");
		return new String[] { ddd.wave.service.EmailTemplates.displayName(full == null ? null : String.valueOf(full), email), email };
	}

	public SettingsController(SettingsService settings, MailService mail, MonthlySummaryService monthly,
			ddd.wave.service.EmailTemplates templates, ddd.wave.repo.EmailLogRepository logs, org.springframework.jdbc.core.JdbcTemplate jdbc) {
		this.jdbc = jdbc;
		this.templates = templates;
		this.logs = logs;
		this.settings = settings;
		this.mail = mail;
		this.monthly = monthly;
	}

	/** Ports people pick from, with the security each one normally uses. */
	public record Port(int port, String security, String label) {
	}

	static final List<Port> PORTS = List.of(new Port(587, "STARTTLS", "587 · STARTTLS (recommended, Gmail)"),
			new Port(465, "SSL", "465 · SSL/TLS"), new Port(2525, "STARTTLS", "2525 · STARTTLS (alternative)"),
			new Port(25, "NONE", "25 · plain (internal relay only)"));

	@GetMapping({ "/settings", "/settings/" })
	public String home() {
		return "redirect:/settings/email";
	}

	@GetMapping("/settings/email")
	public String email(Model model) {
		var c = mail.config();
		model.addAttribute("c", model.containsAttribute("draft") ? model.getAttribute("draft") : c);
		model.addAttribute("ports", PORTS);
		model.addAttribute("passwordSaved", c.password() != null && !c.password().isBlank());
		model.addAttribute("ready", c.complete());
		model.addAttribute("mailOn", c.enabled() && c.complete());
		model.addAttribute("monthlyOn", monthly.monthlyOn());
		var info = settings.info("mail.username");
		if (info == null) info = settings.info("mail.enabled");
		model.addAttribute("lastChange", info == null || info.getUpdatedAt() == null ? null
				: info.getUpdatedAt().format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH))
						+ (info.getUpdatedBy() == null ? "" : " by " + info.getUpdatedBy()));
		return "settings-email";
	}

	private MailService.Config fromForm(String host, Integer port, String security, String username, String password,
			String fromAddress, String fromName, String redirectTo, String baseUrl, boolean enabled) {
		var saved = mail.config();
		String pw = password == null || password.isBlank() ? saved.password() : password.replace(" ", "");
		return new MailService.Config(enabled, blank(host) ? "smtp.gmail.com" : host.trim(), port == null ? 587 : port,
				security == null ? "STARTTLS" : security, username == null ? "" : username.trim(), pw == null ? "" : pw,
				fromAddress == null ? "" : fromAddress.trim(), blank(fromName) ? "WAVE" : fromName.trim(),
				redirectTo == null ? "" : redirectTo.trim(), blank(baseUrl) ? saved.baseUrl() : baseUrl.trim().replaceAll("/+$", ""));
	}

	private static boolean blank(String s) {
		return s == null || s.isBlank();
	}

	private static final String EMAIL = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$";

	@PostMapping("/settings/email")
	public String save(@RequestParam(required = false) String host, @RequestParam(required = false) Integer port,
			@RequestParam(required = false) String security, @RequestParam(required = false) String username,
			@RequestParam(required = false) String password, @RequestParam(required = false) String fromAddress,
			@RequestParam(required = false) String fromName, @RequestParam(required = false) String redirectTo,
			@RequestParam(required = false) String baseUrl, @RequestParam(defaultValue = "false") boolean enabled,
			@RequestParam(defaultValue = "false") boolean monthlyOn, @RequestParam(required = false) String testTo,
			@RequestParam(defaultValue = "save") String action, Authentication auth, RedirectAttributes ra) {
		boolean owner = has(auth, "SUPERADMIN");
		if (!owner && !"test".equals(action)) throw new org.springframework.security.access.AccessDeniedException("Only a Super Admin changes the mail account");
		var c = owner ? fromForm(host, port, security, username, password, fromAddress, fromName, redirectTo, baseUrl, enabled) : mail.config();
		String problem = null;
		if (!blank(c.username()) && !c.username().matches(EMAIL)) problem = "The email account must be an email address.";
		else if (!blank(c.fromAddress()) && !c.fromAddress().matches(EMAIL)) problem = "\"Send as\" must be an email address, or left empty.";
		else if (!blank(c.redirectTo()) && !c.redirectTo().matches(EMAIL)) problem = "\"Send everything to\" must be an email address, or left empty.";
		else if (!c.baseUrl().matches("^https?://[^\\s]+$")) problem = "The WAVE address must start with http:// or https://";
		else if (c.port() < 1 || c.port() > 65535) problem = "Choose a port.";
		else if (enabled && !c.complete()) problem = "To switch email on, fill in the email account and the app password.";

		if ("test".equals(action)) {
			if (problem != null && !problem.startsWith("To switch")) {
				ra.addFlashAttribute("waveNotice", problem);
				ra.addFlashAttribute("waveNoticeType", "error");
			} else {
				String err = mail.test(c, testTo, auth.getName());
				ra.addFlashAttribute("waveNotice", err == null ? "Test email sent to " + testTo.trim() + ". Check that inbox (and spam)." : err);
				ra.addFlashAttribute("waveNoticeType", err == null ? "success" : "error");
				ra.addFlashAttribute("testResult", err == null ? "ok" : err);
			}
			ra.addFlashAttribute("testTo", testTo);
			if (owner) ra.addFlashAttribute("draft", c);
			return "redirect:/settings/email";
		}
		if (problem != null) {
			ra.addFlashAttribute("waveNotice", problem);
			ra.addFlashAttribute("waveNoticeType", "error");
			ra.addFlashAttribute("draft", c);
			return "redirect:/settings/email";
		}
		String by = auth.getName();
		settings.set("mail.host", c.host(), by);
		settings.set("mail.port", String.valueOf(c.port()), by);
		settings.set("mail.security", c.security(), by);
		settings.set("mail.username", c.username(), by);
		if (!blank(password)) settings.setSecret("mail.password", password.replace(" ", ""), by);
		settings.set("mail.from-address", c.fromAddress(), by);
		settings.set("mail.from-name", c.fromName(), by);
		settings.set("mail.redirect-to", c.redirectTo(), by);
		settings.set("app.base-url", c.baseUrl(), by);
		settings.set("mail.enabled", String.valueOf(enabled), by);
		settings.set("mail.monthly", String.valueOf(monthlyOn), by);
		ra.addFlashAttribute("waveNotice", enabled ? "Your email settings were saved."
				: "Your email settings were saved. Next, send yourself a test, then use \"Switch email on\" at the top of the page.");
		return "redirect:/settings/email";
	}

	@PostMapping("/settings/email/forget-password")
	public String forget(RedirectAttributes ra) {
		settings.clear("mail.password");
		settings.set("mail.enabled", "false", "system");
		ra.addFlashAttribute("waveNotice", "The saved app password was removed and email was switched off.");
		return "redirect:/settings/email";
	}

	/** The big switch at the top of the page: on (only when the account is filled in) or off. */
	@PostMapping("/settings/email/switch")
	public String switchEmail(@RequestParam boolean on, Authentication auth, RedirectAttributes ra) {
		if (on && !mail.config().complete()) {
			ra.addFlashAttribute("waveNotice", "Fill in the email account and app password and save them before switching email on.");
			ra.addFlashAttribute("waveNoticeType", "error");
			return "redirect:/settings/email";
		}
		settings.set("mail.enabled", String.valueOf(on), auth.getName());
		ra.addFlashAttribute("waveNotice", on ? "Email is on. WAVE will now send emails." : "Email is off. WAVE will not send any emails until you switch it on again.");
		return "redirect:/settings/email";
	}

	// ---- Templates ----

	@GetMapping("/settings/email/templates")
	public String templates(Model model, Authentication auth) {
		tabs(auth, model);
		model.addAttribute("templates", templates.all());
		model.addAttribute("changed", templates.all().stream().filter(t -> templates.isChanged(t.key())).map(t -> t.key()).toList());
		model.addAttribute("greeting", templates.greeting());
		model.addAttribute("signoff", templates.signoff());
		model.addAttribute("footer", templates.footer());
		model.addAttribute("mailOn", mail.isEnabled());
		return "settings-email-templates";
	}

	@PostMapping("/settings/email/templates/common")
	public String saveCommon(@RequestParam String greeting, @RequestParam String signoff, @RequestParam String footer,
			Authentication auth, RedirectAttributes ra) {
		if (greeting.isBlank() || signoff.isBlank()) {
			ra.addFlashAttribute("waveNotice", "The greeting and the sign-off cannot be empty.");
			ra.addFlashAttribute("waveNoticeType", "error");
			return "redirect:/settings/email/templates";
		}
		settings.set("mail.tpl.greeting", greeting.strip(), auth.getName());
		settings.set("mail.tpl.signoff", signoff.strip(), auth.getName());
		settings.set("mail.tpl.footer", footer.strip(), auth.getName());
		ra.addFlashAttribute("waveNotice", "The greeting, sign-off and footer were saved. Every email uses them from now on.");
		return "redirect:/settings/email/templates";
	}

	@GetMapping("/settings/email/templates/{key}")
	public String editTemplate(@org.springframework.web.bind.annotation.PathVariable String key, Model model, Authentication auth) {
		var t = templates.get(key);
		if (t == null) return "redirect:/settings/email/templates";
		tabs(auth, model);
		String[] me = me(auth);
		model.addAttribute("meName", me[0]);
		model.addAttribute("meEmail", me[1]);
		model.addAttribute("t", t);
		model.addAttribute("subject", templates.part(key, "subject"));
		model.addAttribute("title", templates.part(key, "title"));
		model.addAttribute("body", templates.part(key, "body"));
		model.addAttribute("button", templates.part(key, "button"));
		model.addAttribute("changed", templates.isChanged(key));
		var info = settings.info("mail.tpl." + key + ".body");
		model.addAttribute("lastChange", info == null || info.getUpdatedAt() == null ? null
				: info.getUpdatedAt().format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH)) + " by " + info.getUpdatedBy());
		return "settings-email-template";
	}

	/** The email as it will look, with example values, for the preview frame. */
	@PostMapping(value = "/settings/email/templates/{key}/preview", produces = "text/html")
	@org.springframework.web.bind.annotation.ResponseBody
	public String preview(@org.springframework.web.bind.annotation.PathVariable String key, @RequestParam(required = false) String subject,
			@RequestParam(required = false) String title, @RequestParam(required = false) String body,
			@RequestParam(required = false) String button, Authentication auth) {
		var t = templates.get(key);
		if (t == null) return "";
		var r = renderDraft(key, subject, title, body, button, me(auth));
		// Links in the preview open WAVE in a new tab instead of inside the preview frame.
		return "<!--subject:" + MailService.esc(r.subject()) + "-->" + mail.page(r.html(), "/images/logo.png").replace("<head>", "<head><base target=\"_blank\">");
	}

	/** Example figures for previews, laid out exactly as the real email shows them. */
	private static MonthlySummaryService.Summary sampleMonth(String[] me) {
		return new MonthlySummaryService.Summary(0, me[0], "2725", me[1], java.time.YearMonth.now().minusMonths(1), 19, 8670, 1240, 38, 2,
				List.of(new MonthlySummaryService.Line("103784 Applied Intuition - L4 Annotation", "Labelling", "UNITS", 4, 14, 3240, 486, "9.0", "225%"),
						new MonthlySummaryService.Line("103784 Applied Intuition - L4 Annotation", "QA", "UNITS", 8, 10, 2430, 304, "7.5", "94%"),
						new MonthlySummaryService.Line("102710 Citadel - London", "Review & Editing of OCR", "UNITS", 60, 9, 2100, 450, "12.9", "21%"),
						new MonthlySummaryService.Line("103784 Applied Intuition - L4 Annotation", "Company Training", "HOURS", 60, 5, 900, 0, "-", "-", true),
						new MonthlySummaryService.Line("103784 Applied Intuition - L4 Annotation", "Leave Days", "HOURS", 60, 2, 1080, 0, "-", "-", true)));
	}

	private static String sampleQa() {
		String[][] rows = { { "Brian Otieno", "3.1", "5.4", "6" }, { "Faith Wanjiru", "3.6", "5.4", "6" }, { "Kevin Maina", "4.2", "5.4", "6" } };
		return "<h2 style=\"font-size:16px;margin:18px 0 8px;color:#1f2a44\">Labelling · 103784 Applied Intuition</h2>"
				+ MailService.grid(new String[] { "Name", "Units/hr", "Team average", "Target" }, 1, java.util.Arrays.asList(rows),
						new String[] { "font-weight:600;", "color:#c0392b;font-weight:700;", null, null });
	}

	private ddd.wave.service.EmailTemplates.Rendered renderDraft(String key, String subject, String title, String body, String button, String[] me) {
		var t = templates.get(key);
		var ex = templates.examples(key);
		ex.put("name", me[0]);
		String data = switch (t.group()) {
		case "Leave" -> MailService.facts(new String[][] { { "Type of leave", ex.getOrDefault("leaveType", "") },
				{ "Away", ex.getOrDefault("firstDay", "") + " to " + ex.getOrDefault("lastDay", "") }, { "Back at work", ex.getOrDefault("backOn", ex.getOrDefault("from", "")) } });
		case "Approvals" -> MailService.facts(new String[][] { { "Type", "Subtask" }, { "Name", ex.getOrDefault("itemName", "") }, { "Office", "NBO" } });
		default -> key.equals("monthly-summary") ? monthly.table(sampleMonth(me))
				: key.startsWith("message-") ? "<h2 style=\"font-size:16px;margin:22px 0 8px;color:#1f2a44\">Your work, this month</h2>" + monthly.table(sampleMonth(me))
				: key.equals("qa-report") ? sampleQa() : null;
		};
		// Draft parts are shown without saving them.
		String[] parts = { subject, title, body, button };
		String[] names = { "subject", "title", "body", "button" };
		java.util.Map<String, String> saved = new java.util.HashMap<>();
		for (int i = 0; i < 4; i++) saved.put(names[i], parts[i] == null ? templates.part(key, names[i]) : parts[i]);
		return templates.renderWith(key, saved, me[0], me[1], ex, data,
				t.hasButton() || key.equals("approval-request") ? mail.link("/") : null,
				key.equals("approval-request") ? MailService.outlineButton(mail.link("/"), "Decline", "#b91c1c") : null,
				key.startsWith("message-") || key.equals("qa-followup") ? "Kind regards,\n" + ex.getOrDefault("supervisor", "Mary Wanjiku") : null);
	}

	@PostMapping("/settings/email/templates/{key}")
	public String saveTemplate(@org.springframework.web.bind.annotation.PathVariable String key, @RequestParam String subject,
			@RequestParam(required = false) String title, @RequestParam String body, @RequestParam(required = false) String button,
			@RequestParam(defaultValue = "save") String action, @RequestParam(required = false) String testTo, Authentication auth,
			RedirectAttributes ra) {
		var t = templates.get(key);
		if (t == null) return "redirect:/settings/email/templates";
		if ("reset".equals(action)) {
			for (String part : List.of("subject", "title", "body", "button")) settings.clear("mail.tpl." + key + "." + part);
			ra.addFlashAttribute("waveNotice", "\"" + t.label() + "\" is back to the original wording.");
			return "redirect:/settings/email/templates/" + key;
		}
		if (subject.isBlank() || body.isBlank() || (t.hasTitle() && (title == null || title.isBlank()))
				|| (t.hasButton() && (button == null || button.isBlank()))) {
			ra.addFlashAttribute("waveNotice", "Subject, title, message and button text cannot be empty.");
			ra.addFlashAttribute("waveNoticeType", "error");
			return "redirect:/settings/email/templates/" + key;
		}
		java.util.Set<String> known = new java.util.HashSet<>();
		t.placeholders().forEach(p -> known.add(p.name()));
		var m = java.util.regex.Pattern.compile("\\{([a-zA-Z]+)}").matcher(subject + " " + title + " " + body + " " + button);
		while (m.find()) {
			if (!known.contains(m.group(1))) {
				ra.addFlashAttribute("waveNotice", "{" + m.group(1) + "} is not a placeholder this email knows. Use one of the placeholders listed beside the editor.");
				ra.addFlashAttribute("waveNoticeType", "error");
				return "redirect:/settings/email/templates/" + key;
			}
		}
		if ("test".equals(action)) {
			if (testTo == null || !testTo.trim().matches(EMAIL)) {
				ra.addFlashAttribute("waveNotice", "Enter the address to send the test to.");
				ra.addFlashAttribute("waveNoticeType", "error");
				return "redirect:/settings/email/templates/" + key;
			}
			var r = renderDraft(key, subject, title, body, button, me(auth));
			boolean ok = mail.sendNow(new MailService.Outgoing(testTo.trim(), null, "[Test] " + r.subject(), r.html(), null, "test", null, auth.getName()));
			ra.addFlashAttribute("waveNotice", ok ? "A test of this email (with example values, not saved yet) was sent to " + testTo.trim() + "."
					: mail.isEnabled() ? "The test could not be sent. See Settings › Email › Activity for the reason." : "Email is switched off, so the test was not sent. Switch it on under Settings › Email.");
			if (!ok) ra.addFlashAttribute("waveNoticeType", "error");
			return "redirect:/settings/email/templates/" + key;
		}
		String by = auth.getName();
		settings.set("mail.tpl." + key + ".subject", subject.strip(), by);
		if (t.hasTitle()) settings.set("mail.tpl." + key + ".title", title.strip(), by);
		settings.set("mail.tpl." + key + ".body", body.strip().replace("\r", ""), by);
		if (t.hasButton()) settings.set("mail.tpl." + key + ".button", button.strip(), by);
		ra.addFlashAttribute("waveNotice", "\"" + t.label() + "\" was saved. Emails of this kind use the new wording from now on.");
		return "redirect:/settings/email/templates/" + key;
	}

	// ---- Activity ----

	public record Row(Long id, String when, String to, String email, String subject, String kind, String status, String error,
			String by) {
	}

	@GetMapping("/settings/email/activity")
	public String activity(@RequestParam(defaultValue = "30") int days, @RequestParam(required = false) String status, Model model,
			Authentication auth) {
		int d = Math.max(1, Math.min(days, 365));
		tabs(auth, model);
		// Supervisors see the emails they sent; managers, admins and solutions managers see every email.
		boolean mineOnly = !has(auth, "ADMIN", "SUPERADMIN", "SOLUTIONS", "MANAGER");
		model.addAttribute("mineOnly", mineOnly);
		var all = logs.findTop1000ByCreatedAtAfterOrderByIdDesc(java.time.LocalDateTime.now().minusDays(d)).stream()
				.filter(e -> !mineOnly || auth.getName().equals(e.getSentBy())).toList();
		java.util.Map<String, String> names = new java.util.HashMap<>();
		all.stream().map(e -> e.getSentBy()).filter(java.util.Objects::nonNull).distinct().forEach(u -> {
			var r = jdbc.queryForList("select full_name from user where username = ?", u);
			names.put(u, r.isEmpty() || r.get(0).get("full_name") == null ? u : String.valueOf(r.get(0).get("full_name")));
		});
		var fmt = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);
		java.util.Map<String, String> labels = new java.util.HashMap<>();
		templates.all().forEach(t -> labels.put(t.key(), t.label()));
		labels.put("message", "Message from a person");
		labels.put("message-copy", "Copy to the sender");
		labels.put("test", "Test email");
		labels.put("other", "Other");
		String only = status == null ? "" : status.toUpperCase(Locale.ROOT);
		model.addAttribute("status", only);
		model.addAttribute("rows", all.stream().filter(e -> only.isEmpty() || only.equals(e.getStatus())).map(e -> new Row(e.getId(), (e.getDoneAt() == null ? e.getCreatedAt() : e.getDoneAt()).format(fmt),
				e.getToName() == null || e.getToName().isBlank() ? e.getToAddress() : e.getToName(), e.getToAddress(), e.getSubject(),
				labels.getOrDefault(e.getKind(), e.getKind()), e.getStatus(), e.getError(), e.getSentBy() == null ? "WAVE (automatic)" : names.getOrDefault(e.getSentBy(), e.getSentBy()))).toList());
		model.addAttribute("total", all.size());
		model.addAttribute("sent", all.stream().filter(e -> "SENT".equals(e.getStatus())).count());
		model.addAttribute("failed", all.stream().filter(e -> "FAILED".equals(e.getStatus())).count());
		model.addAttribute("off", all.stream().filter(e -> "OFF".equals(e.getStatus())).count());
		model.addAttribute("queued", all.stream().filter(e -> "QUEUED".equals(e.getStatus())).count());
		model.addAttribute("days", d);
		model.addAttribute("mailOn", mail.isEnabled());
		return "settings-email-activity";
	}
}
