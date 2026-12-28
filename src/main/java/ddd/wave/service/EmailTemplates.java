package ddd.wave.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

/**
 * The wording of every email WAVE sends. Each email has a subject, a title, a body and (if it has one) a button label.
 * The defaults are written here; admins and solutions managers change them on Settings › Email › Templates, and the
 * changes are kept in app_setting ("mail.tpl.<key>.<part>"). Text is plain: a blank line starts a new paragraph, a line
 * starting with "- " is a bullet, **text** is bold, and {name}-style placeholders are filled in when the email is sent.
 * Figures, tables and links are added by WAVE around the text and cannot be broken by an edit.
 */
@Service
public class EmailTemplates {

	public record Placeholder(String name, String meaning, String example) {
	}

	public record Template(String key, String group, String label, String recipient, String when, String subject, String title,
			String body, String button, List<Placeholder> placeholders) {
		public boolean hasTitle() {
			return title != null;
		}

		public boolean hasButton() {
			return button != null;
		}
	}

	/** One email ready to send: subject and the HTML that goes inside the WAVE card. */
	public record Rendered(String subject, String html) {
	}

	private static Placeholder p(String n, String m, String e) {
		return new Placeholder(n, m, e);
	}

	private static final Placeholder NAME = p("name", "Name of the person receiving the email", "Dennis Ngugi");

	private static final Map<String, Template> ALL = new LinkedHashMap<>();

	private static void add(Template t) {
		ALL.put(t.key(), t);
	}

	static {
		// ---- Leave ----
		add(new Template("leave-started", "Leave", "Leave recorded", "The employee", "When leave is entered for them or by them",
				"Your {leaveType} has been recorded",
				"Your leave has been recorded",
				"""
				This email confirms that your {leaveType} has been recorded in WAVE by {recordedBy}. The details are shown below.

				While you are away, WAVE will not accept work entries from you. Weekends are not counted as leave days.

				You can start entering your work again on **{backOn}**. If you return earlier than planned, please ask your supervisor to resume you in WAVE so that your work is counted.""",
				"Open WAVE",
				List.of(NAME, p("leaveType", "Type of leave", "Annual Leave"), p("firstDay", "First day away", "Mon 15 Dec 2026"),
						p("lastDay", "Last day away", "Fri 19 Dec 2026"), p("days", "Working days away", "5"),
						p("backOn", "First day back at work", "Mon 22 Dec 2026"), p("recordedBy", "Who recorded the leave", "Mary Wanjiku"))));
		add(new Template("leave-started-supervisor", "Leave", "Team member on leave", "The person's supervisors",
				"When someone in their team goes on leave",
				"{person} is on {leaveType} until {lastDay}",
				"A member of your team is on leave",
				"""
				{person} will be away on {leaveType} from {firstDay} to {lastDay} and is expected back at work on **{backOn}**. The leave was recorded by {recordedBy}.

				WAVE will not accept work entries from {person} during this period, so please plan the team's work accordingly. If {person} returns early, you can resume them from the On Leave page.""",
				"See who is on leave",
				List.of(NAME, p("person", "The person on leave", "Beniter Muthoka"), p("leaveType", "Type of leave", "Annual Leave"),
						p("firstDay", "First day away", "Mon 15 Dec 2026"), p("lastDay", "Last day away", "Fri 19 Dec 2026"),
						p("backOn", "First day back", "Mon 22 Dec 2026"), p("recordedBy", "Who recorded it", "Mary Wanjiku"))));
		add(new Template("leave-resumed", "Leave", "Back from leave", "The employee", "When their leave is ended early or cancelled",
				"Welcome back: you can enter your work again",
				"Welcome back",
				"""
				{resumedBy} has ended your {leaveType}, and you can enter your work in WAVE again from **{from}**.

				Any leave days that you did not take have been removed from your record. If anything about your leave looks wrong, please speak to your supervisor.""",
				"Enter my work",
				List.of(NAME, p("leaveType", "Type of leave", "Annual Leave"), p("from", "Date they can enter work again", "Wed 17 Dec 2026"),
						p("resumedBy", "Who ended the leave", "Mary Wanjiku"))));
		add(new Template("leave-resumed-supervisor", "Leave", "Team member back from leave", "The person's supervisors",
				"When someone in their team is back early",
				"{person} is back at work",
				"A member of your team is back at work",
				"""
				{resumedBy} has ended {person}'s {leaveType}. {person} can enter work in WAVE again from **{from}**, and the leave days that were not taken have been removed.""",
				"Open the On Leave page",
				List.of(NAME, p("person", "The person who is back", "Beniter Muthoka"), p("leaveType", "Type of leave", "Annual Leave"),
						p("from", "Date they can enter work again", "Wed 17 Dec 2026"), p("resumedBy", "Who ended the leave", "Mary Wanjiku"))));

		// ---- Approvals ----
		add(new Template("approval-request", "Approvals", "Approval needed", "The location admins of the office",
				"When someone creates a project, task or subtask that needs approval",
				"Approval needed: new {itemType} \"{itemName}\"",
				"A new {itemType} is waiting for your approval",
				"""
				{requestedBy} has created a new {itemType} in WAVE, and it needs your approval before employees can use it.

				Please review the details below and approve or decline it. If you decline it, you can give a reason, and {requestedBy} will be told.""",
				"Approve",
				List.of(NAME, p("itemType", "project, task or subtask", "subtask"), p("itemName", "Its name", "Review & Editing of OCR"),
						p("requestedBy", "Who created it", "Ann Wangari"), p("where", "Where it belongs", "Project 102954 › OCR"),
						p("office", "Office", "NBO"))));
		add(new Template("approval-decided", "Approvals", "Approval decision", "The person who created the item",
				"When their item is approved or declined",
				"Your {itemType} \"{itemName}\" was {decision}",
				"Your {itemType} was {decision}",
				"""
				{decidedBy} has {decision} the {itemType} **{itemName}** that you created in WAVE.

				{nextStep}""",
				"Open Approvals",
				List.of(NAME, p("itemType", "project, task or subtask", "subtask"), p("itemName", "Its name", "Review & Editing of OCR"),
						p("decision", "approved or declined", "approved"), p("decidedBy", "Who decided", "Mary Wanjiku"),
						p("nextStep", "What happens now (filled in by WAVE)", "Employees can now see it and start using it."))));

		// ---- Account ----
		add(new Template("password-reset", "Account", "Reset your password", "Anyone who asks to reset their password",
				"When someone enters their email or staff ID on \"Forgot password?\"",
				"Reset your WAVE password",
				"Reset your password",
				"""
				We received a request to reset the password for your WAVE account (staff ID **{username}**).

				Use the button below to set a new password. This link expires in **30 minutes** and can only be used once.

				If you did not request a password reset, please ignore this email. Your password will remain unchanged.""",
				"Reset password",
				List.of(NAME, p("username", "Their staff ID", "10431"), p("minutes", "How long the link works", "30"))));
		add(new Template("password-changed", "Account", "Your password was changed", "The person whose password changed",
				"After a password is reset with the emailed link",
				"Your WAVE password was changed",
				"Your password was changed",
				"""
				The password for your WAVE account (staff ID **{username}**) was just changed.

				If this was you, there is nothing more to do. If it was not, contact your supervisor or an admin straight away so they can secure your account.""",
				"Open WAVE",
				List.of(NAME, p("username", "Their staff ID", "10431"))));

		// ---- Performance ----
		add(new Template("qa-followup", "Performance", "Productivity target follow-up", "The employee",
				"When a supervisor records a follow-up and ticks \"tell them by email\"",
				"Follow-up on your work on {subtask}",
				"A follow-up on your recent work",
				"""
				We have reviewed your work on **{subtask}** for the period {from} to {to}. Your output was {perHour} units per hour, compared with a team average of {average} and a target of {target}.

				The agreed next step is: **{action}**.

				{comment}

				{supervisor} will be in touch with you shortly. In the meantime, if you have any questions or need support, please do not hesitate to reach out.""",
				null,
				List.of(NAME, p("subtask", "Subtask", "Labelling"), p("from", "Period start", "1 Dec 2026"), p("to", "Period end", "10 Dec 2026"),
						p("perHour", "Their units per hour", "6.2"), p("average", "Team average", "8.4"), p("target", "Target per hour", "10"),
						p("action", "Next step chosen", "Coaching session"), p("comment", "The supervisor's note (may be empty)", ""),
						p("supervisor", "Supervisor's name", "Mary Wanjiku"))));
		add(new Template("qa-report", "Performance", "Productivity target list to supervisors", "The supervisors of a subtask",
				"When someone presses \"Email supervisors\" on Productivity Target",
				"Productivity target: {count} not met on {subtask}",
				"People who may need support",
				"""
				The people listed below were below the team average on **{subtask}** between {from} and {to}.

				Please review their work and record a follow-up for each person in WAVE, so that the support they receive can be tracked.""",
				"Follow up in WAVE",
				List.of(NAME, p("count", "How many people", "3"), p("subtask", "Subtask", "Labelling"), p("from", "Period start", "1 Dec 2026"),
						p("to", "Period end", "10 Dec 2026"))));
		add(new Template("monthly-summary", "Performance", "Monthly summary", "Every active employee",
				"On the 1st of the month (when switched on), or when sent from Monthly Summaries",
				"Your WAVE summary for {month}",
				"Your work summary for {month}",
				"""
				Here is a summary of the work you recorded in WAVE during {month}. It shows the days you worked, the time you logged and your output on each subtask compared with its target.

				Please take a moment to check that it is correct. If anything looks wrong or is missing, speak to your supervisor so that it can be corrected.""",
				"Open my month",
				List.of(NAME, p("month", "The month", "November 2026"))));

		add(new Template("monthly-none", "Performance", "Monthly summary: no work recorded", "An employee with no work in the month",
				"Shown instead of the summary when a person has no work recorded in WAVE for the month. It is not sent to everyone automatically",
				"Your WAVE summary for {month}",
				"No work recorded for {month}",
				"""
				We could not find any work recorded in WAVE for you during {month}.

				If you worked during this month, please speak to your supervisor so that your entries can be added. If you were away for the whole month, you do not need to do anything.""",
				"Open my month",
				List.of(NAME, p("month", "The month", "November 2026"))));

		// ---- Messages (starting points on Send Email; the sender can change the text before sending) ----
		add(new Template("message-praise", "Messages", "Starter: great work", "People chosen on Send Email",
				"Offered as a starting point on Send Email",
				"Thank you for your excellent work", null,
				"""
				I would like to thank you for your excellent work this month. Your output has been above target, and the quality and consistency of your work make a real difference to the team and to our clients.

				Your figures for the period are included below. Please keep up the good work, and let me know if there is anything that would help you do even better.

				Thank you once again for your commitment.""",
				null, List.of(NAME)));
		add(new Template("message-below", "Messages", "Starter: below target", "People chosen on Send Email",
				"Offered as a starting point on Send Email",
				"Your performance this month", null,
				"""
				I am writing to share your figures for this month. Your output on some of your subtasks is currently below the target, and I would like to help you get back on track.

				Your figures are included below. Please review them and think about anything that may be slowing you down, such as unclear instructions, tool problems or difficult files.

				I would like to meet with you this week to discuss how I can support you. Please reply to this email or speak to me to arrange a convenient time.""",
				null, List.of(NAME)));
		add(new Template("message-entries", "Messages", "Starter: missing entries", "People chosen on Send Email",
				"Offered as a starting point on Send Email",
				"Please complete your WAVE entries", null,
				"""
				Our records show that some of your working days do not yet have entries in WAVE. Complete entries make sure that your work is counted correctly and that your figures are accurate.

				Please add the missing entries by the end of this week. You can do this from the Create Productivity Entry page in WAVE.

				If you were on leave or unable to work on any of these days, please let me know so that I can update your record. Thank you for your help.""",
				null, List.of(NAME)));

		// ---- System ----
		add(new Template("test", "System", "Test email", "The address typed on Settings", "When someone presses \"Send test email\"",
				"WAVE test email",
				"Your email settings are working",
				"""
				This is a test message from WAVE. If you are reading it, WAVE can send emails with the settings shown below.

				WAVE uses these settings for leave notices, approvals, QA follow-ups, monthly summaries and messages from supervisors and administrators.""",
				null, List.of(NAME)));
	}

	/** Parts shared by every email. */
	public static final String GREETING_DEFAULT = "Dear {name},";
	public static final String SIGNOFF_DEFAULT = "Kind regards,\nDigital Divide Data";
	public static final String FOOTER_DEFAULT = "You are receiving this email because you have an account on WAVE, the Work Analytics Value Evaluation tool of Digital Divide Data.";

	private final SettingsService settings;

	public EmailTemplates(SettingsService settings) {
		this.settings = settings;
	}

	public List<Template> all() {
		return new ArrayList<>(ALL.values());
	}

	public Template get(String key) {
		return ALL.get(key);
	}

	/** The text in force for one part (subject, title, body, button): the saved one, or the default. */
	public String part(String key, String part) {
		Template t = ALL.get(key);
		String def = t == null ? "" : switch (part) {
		case "subject" -> t.subject();
		case "title" -> t.title();
		case "body" -> t.body();
		case "button" -> t.button();
		default -> "";
		};
		return settings.get("mail.tpl." + key + "." + part, def == null ? "" : def);
	}

	public boolean isChanged(String key) {
		return List.of("subject", "title", "body", "button").stream().anyMatch(p -> settings.isSet("mail.tpl." + key + "." + p));
	}

	public String greeting() {
		return settings.get("mail.tpl.greeting", GREETING_DEFAULT);
	}

	public String signoff() {
		return settings.get("mail.tpl.signoff", SIGNOFF_DEFAULT);
	}

	public String footer() {
		return settings.get("mail.tpl.footer", FOOTER_DEFAULT);
	}

	/** Example values for the preview. */
	public Map<String, String> examples(String key) {
		Map<String, String> m = new LinkedHashMap<>();
		Template t = ALL.get(key);
		if (t != null) t.placeholders().forEach(p -> m.put(p.name(), p.example()));
		return m;
	}

	/**
	 * Builds an email from a template. {@code data} is extra HTML WAVE adds under the text (facts, tables);
	 * {@code buttonUrl} is where the button goes (no button when null); {@code signoff} replaces the usual sign-off
	 * (e.g. the sender's own name), null for the usual one.
	 */
	public Rendered render(String key, String toName, String toEmail, Map<String, String> vars, String data, String buttonUrl,
			String extraButtons, String signoff) {
		Map<String, String> parts = new LinkedHashMap<>();
		for (String p : List.of("subject", "title", "body", "button")) parts.put(p, part(key, p));
		return renderWith(key, parts, toName, toEmail, vars, data, buttonUrl, extraButtons, signoff);
	}

	/** Same as render, with the wording given (e.g. an unsaved draft in the editor). */
	public Rendered renderWith(String key, Map<String, String> parts, String toName, String toEmail, Map<String, String> vars,
			String data, String buttonUrl, String extraButtons, String signoff) {
		Map<String, String> v = new LinkedHashMap<>(vars == null ? Map.of() : vars);
		v.put("name", displayName(toName, toEmail));
		String subject = fill(parts.get("subject"), v, false).replaceAll("\\s+", " ").trim();
		String title = parts.get("title");
		StringBuilder b = new StringBuilder();
		if (title != null && !title.isBlank())
			b.append("<h1 style=\"margin:0 0 20px;font-size:22px;line-height:1.3;font-weight:700;color:#1f2a44\">")
					.append(fill(title, v, false)).append("</h1>");
		b.append(text(greeting(), v));
		b.append(text(parts.get("body"), v));
		if (data != null) b.append(data);
		String label = parts.get("button");
		if (buttonUrl != null && label != null && !label.isBlank() || extraButtons != null) {
			b.append("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:22px 0 6px\"><tr>");
			if (buttonUrl != null && label != null && !label.isBlank())
				b.append("<td style=\"padding-right:10px\">").append(MailService.button(buttonUrl, fill(label, v, false), "#304675")).append("</td>");
			if (extraButtons != null) b.append("<td>").append(extraButtons).append("</td>");
			b.append("</tr></table>");
		}
		b.append("<div style=\"margin-top:26px\">").append(text(signoff == null ? signoff() : signoff, v)).append("</div>");
		return new Rendered(subject, b.toString());
	}

	/** Plain text from a template (or a person) turned into safe email HTML. */
	public static String text(String raw, Map<String, String> vars) {
		if (raw == null || raw.isBlank()) return "";
		StringBuilder out = new StringBuilder();
		for (String para : raw.replace("\r", "").trim().split("\n\\s*\n")) {
			String filled = fill(para.strip(), vars, true);
			if (filled.replaceAll("<[^>]+>", "").isBlank()) continue; // an empty placeholder leaves no empty paragraph
			String[] lines = filled.split("\n");
			boolean list = java.util.Arrays.stream(lines).allMatch(l -> l.strip().startsWith("- "));
			if (list) {
				out.append("<ul style=\"margin:0 0 16px;padding-left:20px;color:#374151\">");
				for (String l : lines) out.append("<li style=\"margin:0 0 6px\">").append(l.strip().substring(2)).append("</li>");
				out.append("</ul>");
			} else {
				out.append("<p style=\"margin:0 0 16px;color:#374151\">").append(String.join("<br>", lines)).append("</p>");
			}
		}
		return out.toString();
	}

	private static final Pattern VAR = Pattern.compile("\\{([a-zA-Z]+)}");

	/** Escapes the text, then fills placeholders (values escaped too) and **bold**. */
	static String fill(String raw, Map<String, String> vars, boolean html) {
		if (raw == null) return "";
		String s = MailService.esc(raw);
		Matcher m = VAR.matcher(s);
		StringBuilder b = new StringBuilder();
		while (m.find()) {
			String val = vars == null ? null : vars.get(m.group(1));
			m.appendReplacement(b, Matcher.quoteReplacement(val == null ? m.group(0) : MailService.esc(val)));
		}
		m.appendTail(b);
		String out = b.toString();
		if (html) out = out.replaceAll("\\*\\*(.+?)\\*\\*", "<b style=\"color:#111827\">$1</b>");
		else out = out.replace("**", "");
		if (!html) out = org.springframework.web.util.HtmlUtils.htmlUnescape(out); // subjects are plain text
		return out;
	}

	/**
	 * How to address someone: their full name, tidied up; when there is none (or it is only a staff number), the
	 * name in their email address, so dennis.ngugi@example.com becomes "Dennis Ngugi".
	 */
	public static String displayName(String fullName, String email) {
		String n = fullName == null ? "" : fullName.trim().replaceAll("\\s+", " ");
		if (!n.isEmpty() && n.matches(".*[A-Za-z].*") && !n.contains("@")) {
			return n.equals(n.toUpperCase(Locale.ROOT)) || n.equals(n.toLowerCase(Locale.ROOT)) ? capitalise(n) : n;
		}
		if (email != null && email.contains("@")) {
			String local = email.substring(0, email.indexOf('@')).replaceAll("[0-9]+", " ").replaceAll("[._+-]+", " ").trim();
			if (local.matches(".*[A-Za-z].*")) return capitalise(local);
		}
		return "colleague";
	}

	private static String capitalise(String s) {
		StringBuilder b = new StringBuilder();
		for (String w : s.toLowerCase(Locale.ROOT).split(" ")) {
			if (w.isEmpty()) continue;
			if (b.length() > 0) b.append(' ');
			b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
		}
		return b.toString();
	}
}
