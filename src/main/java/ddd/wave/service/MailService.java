package ddd.wave.service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import ddd.wave.entity.EmailLog;
import ddd.wave.repo.EmailLogRepository;

/**
 * Sends email. The account and server are set on Settings › Email and stored in the database; values in
 * application.properties / environment variables are only the starting defaults. Every email is written to the email
 * log (Settings › Email › Activity) with what happened to it: sent (the mail server accepted it), failed (and why), or
 * not sent because email is switched off. With "send everything to" set, every message goes to that one address.
 */
@Service
public class MailService {

	private static final Logger log = LoggerFactory.getLogger(MailService.class);

	/** Everything needed to send, as saved on the Settings page (or the defaults). */
	public record Config(boolean enabled, String host, int port, String security, String username, String password,
			String fromAddress, String fromName, String redirectTo, String baseUrl) {
		public boolean complete() {
			return host != null && !host.isBlank() && username != null && !username.isBlank() && password != null
					&& !password.isBlank();
		}

		public String from() {
			return fromAddress == null || fromAddress.isBlank() ? username : fromAddress;
		}
	}

	/** One email to send. {@code html} is what goes inside the WAVE card; kind/batch/sentBy are for the log. */
	public record Outgoing(String to, String toName, String subject, String html, String replyTo, String kind, String batch,
			String sentBy) {
		public static Outgoing of(String to, String toName, EmailTemplates.Rendered r, String kind) {
			return new Outgoing(to, toName, r.subject(), r.html(), null, kind, null, null);
		}

		public Outgoing replyTo(String v) {
			return new Outgoing(to, toName, subject, html, v, kind, batch, sentBy);
		}

		public Outgoing batch(String b, String by) {
			return new Outgoing(to, toName, subject, html, replyTo, kind, b, by);
		}
	}

	private final SettingsService settings;
	private final Environment env;
	private final EmailLogRepository logs;
	private final EmailTemplates templates;
	private final Executor executor;
	private volatile JavaMailSenderImpl cached;
	private volatile String cachedFor = "";

	/** Log writes get their own transaction, so they also work from read-only pages and background threads. */
	private final org.springframework.transaction.support.TransactionTemplate tx;

	private EmailLog save(EmailLog e) {
		return tx.execute(st -> logs.save(e));
	}

	public MailService(SettingsService settings, Environment env, EmailLogRepository logs, EmailTemplates templates,
			@Qualifier("applicationTaskExecutor") Executor executor, org.springframework.transaction.PlatformTransactionManager txm) {
		this.tx = new org.springframework.transaction.support.TransactionTemplate(txm);
		this.tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.settings = settings;
		this.env = env;
		this.logs = logs;
		this.templates = templates;
		this.executor = executor;
	}

	private String def(String property, String fallback) {
		String v = env.getProperty(property);
		return v == null || v.isBlank() ? fallback : v;
	}

	/** The settings in force now. */
	public Config config() {
		String password = settings.secret("mail.password");
		if (password == null) password = def("spring.mail.password", "");
		return new Config(settings.flag("mail.enabled", "true".equalsIgnoreCase(def("wave.mail.enabled", "false"))),
				settings.get("mail.host", def("spring.mail.host", "smtp.gmail.com")),
				settings.number("mail.port", Integer.parseInt(def("spring.mail.port", "587"))),
				settings.get("mail.security", "STARTTLS"),
				settings.get("mail.username", def("spring.mail.username", "")), password,
				settings.get("mail.from-address", def("wave.mail.from", "")),
				settings.get("mail.from-name", "WAVE"),
				settings.get("mail.redirect-to", def("wave.mail.redirect-to", "")).trim(),
				settings.get("app.base-url", def("wave.base-url", "http://localhost:8081")).replaceAll("/+$", ""));
	}

	public boolean isEnabled() {
		Config c = config();
		return c.enabled() && c.complete();
	}

	public String link(String path) {
		return config().baseUrl() + path;
	}

	/** A mail sender for these settings. */
	public static JavaMailSenderImpl senderFor(Config c) {
		JavaMailSenderImpl m = new JavaMailSenderImpl();
		m.setHost(c.host().trim());
		m.setPort(c.port());
		m.setUsername(c.username().trim());
		m.setPassword(c.password());
		m.setDefaultEncoding("UTF-8");
		Properties p = m.getJavaMailProperties();
		p.put("mail.transport.protocol", "smtp");
		p.put("mail.smtp.auth", "true");
		p.put("mail.smtp.connectiontimeout", "10000");
		p.put("mail.smtp.timeout", "10000");
		p.put("mail.smtp.writetimeout", "10000");
		switch (c.security() == null ? "STARTTLS" : c.security()) {
		case "SSL" -> { p.put("mail.smtp.ssl.enable", "true"); p.put("mail.smtp.ssl.checkserveridentity", "true"); }
		case "NONE" -> { }
		default -> { p.put("mail.smtp.starttls.enable", "true"); p.put("mail.smtp.starttls.required", "true"); }
		}
		return m;
	}

	private JavaMailSenderImpl sender(Config c) {
		String sig = c.host() + "|" + c.port() + "|" + c.security() + "|" + c.username() + "|" + c.password().hashCode();
		if (cached == null || !sig.equals(cachedFor)) {
			cached = senderFor(c);
			cachedFor = sig;
		}
		return cached;
	}


	public static String newBatch() {
		return UUID.randomUUID().toString().substring(0, 13);
	}

	/**
	 * Queues an email: it is logged straight away and sent in the background, so the page does not wait.
	 * Returns the log entry, or null when there is no valid address.
	 */
	public EmailLog send(Outgoing o) {
		EmailLog entry = record(o);
		if (entry == null) return null;
		executor.execute(() -> deliver(o, entry));
		return entry;
	}

	/** Sends now and says whether the mail server accepted it. */
	public boolean sendNow(Outgoing o) {
		EmailLog entry = record(o);
		return entry != null && deliver(o, entry);
	}

	private EmailLog record(Outgoing o) {
		if (o.to() == null || !o.to().trim().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
			log.info("email not sent, no valid address: {} ({})", o.to(), o.subject());
			return null;
		}
		EmailLog e = new EmailLog();
		e.setToAddress(o.to().trim());
		e.setToName(o.toName());
		e.setSubject(o.subject());
		e.setKind(o.kind() == null ? "other" : o.kind());
		e.setBatch(o.batch());
		e.setSentBy(o.sentBy());
		return save(e);
	}

	private boolean deliver(Outgoing o, EmailLog entry) {
		Config c = config();
		String target = c.redirectTo().isEmpty() ? o.to().trim() : c.redirectTo();
		try {
			if (!c.enabled() || !c.complete()) {
				entry.setStatus(EmailLog.OFF);
				entry.setError("Email is switched off (Settings › Email).");
				log.info("[email off] to={} subject={}", o.to(), o.subject());
				return false;
			}
			send(sender(c), c, target, c.redirectTo().isEmpty() ? o.subject() : o.subject() + " [for " + o.to() + "]", o.html(), o.replyTo());
			entry.setStatus(EmailLog.SENT);
			if (!c.redirectTo().isEmpty()) entry.setError("Trial mode: delivered to " + c.redirectTo() + " instead.");
			log.info("email sent to={} subject={}", target, o.subject());
			return true;
		} catch (Exception ex) {
			entry.setStatus(EmailLog.FAILED);
			entry.setError(explain(ex));
			log.warn("email to {} failed: {}", target, ex.getMessage());
			return false;
		} finally {
			entry.setDoneAt(LocalDateTime.now());
			try {
				save(entry);
			} catch (Exception ex) {
				log.warn("could not update the email log: {}", ex.getMessage());
			}
		}
	}

	// ---- older call style, kept for callers that build their own HTML ----

	public void send(String to, String subject, String bodyHtml) {
		send(new Outgoing(to, null, subject, bodyHtml, null, "other", null, null));
	}

	public boolean sendNow(String to, String subject, String bodyHtml) {
		return sendNow(new Outgoing(to, null, subject, bodyHtml, null, "other", null, null));
	}

	public void send(String to, String subject, String bodyHtml, String replyTo) {
		send(new Outgoing(to, null, subject, bodyHtml, replyTo, "other", null, null));
	}

	/**
	 * Sends a test message with the given settings (saved or not, on or off) and returns null when it went, or what
	 * went wrong in words an admin can act on.
	 */
	public String test(Config c, String to, String by) {
		if (to == null || !to.trim().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) return "Enter a valid email address to send the test to.";
		if (!c.complete()) return "Fill in the email account and app password first.";
		var r = templates.render("test", null, to.trim(), Map.of(),
				facts(new String[][] { { "Mail server", c.host() + ":" + c.port() + " (" + c.security() + ")" }, { "Account", c.username() },
						{ "Sent as", c.fromName() + " <" + c.from() + ">" }, { "Email switched on", c.enabled() ? "Yes" : "Not yet" } }),
				null, null, null);
		EmailLog entry = record(new Outgoing(to, null, r.subject(), r.html(), null, "test", null, by));
		try {
			JavaMailSenderImpl m = senderFor(c);
			m.testConnection();
			send(m, c, to.trim(), r.subject(), r.html(), null);
			entry.setStatus(EmailLog.SENT);
			log.info("test email sent to={} via {}:{}", to, c.host(), c.port());
			return null;
		} catch (Exception e) {
			log.warn("test email to {} failed: {}", to, e.toString());
			entry.setStatus(EmailLog.FAILED);
			entry.setError(explain(e));
			return explain(e);
		} finally {
			entry.setDoneAt(LocalDateTime.now());
			save(entry);
		}
	}

	private static String explain(Throwable e) {
		String all = "";
		for (Throwable t = e; t != null; t = t.getCause()) all += " " + t.getClass().getSimpleName() + ": " + t.getMessage();
		String a = all.toLowerCase();
		if (a.contains("authentication") || a.contains("535") || a.contains("username and password not accepted"))
			return "The server refused the account or app password. For Gmail, use a 16-letter App Password (Google Account > Security > App passwords), not the normal password.";
		if (a.contains("unknownhost")) return "The server name could not be found. Check the SMTP server.";
		if (a.contains("invalid address") || a.contains("550") || a.contains("553") || a.contains("recipient"))
			return "The mail server refused this address. Check that it is spelled correctly.";
		if (a.contains("timed out") || a.contains("timeout") || a.contains("connectexception") || a.contains("connection refused"))
			return "Could not reach the server on that port. Check the server and port, and that this machine may connect out on it.";
		if (a.contains("ssl") || a.contains("starttls") || a.contains("handshake"))
			return "The secure connection failed. Use port 587 with STARTTLS, or 465 with SSL.";
		return "Sending failed:" + all.trim();
	}

	private void send(JavaMailSenderImpl m, Config c, String to, String subject, String bodyHtml, String replyTo) throws Exception {
		var msg = m.createMimeMessage();
		var h = new MimeMessageHelper(msg, true, "UTF-8");
		h.setFrom(c.from().trim(), c.fromName() == null || c.fromName().isBlank() ? "WAVE" : c.fromName());
		h.setTo(to);
		if (replyTo != null && replyTo.contains("@")) h.setReplyTo(replyTo.trim());
		h.setSubject(subject);
		h.setText(page(bodyHtml, "cid:waveLogo"), true);
		h.addInline("waveLogo", new ClassPathResource("static/images/logo.png"), "image/png");
		msg.setHeader("X-Mailer", "WAVE");
		m.send(msg);
	}

	public static String esc(Object s) {
		return s == null ? "" : HtmlUtils.htmlEscape(String.valueOf(s));
	}

	public static String button(String href, String label, String color) {
		return "<a href=\"" + esc(href) + "\" style=\"display:inline-block;padding:12px 22px;border-radius:8px;background:" + color
				+ ";color:#ffffff;text-decoration:none;font-weight:600;font-size:14px;font-family:'Segoe UI',Arial,sans-serif\">"
				+ esc(label) + "</a>";
	}

	public static String outlineButton(String href, String label, String color) {
		return "<a href=\"" + esc(href) + "\" style=\"display:inline-block;padding:10px 20px;border-radius:8px;border:2px solid " + color
				+ ";color:" + color + ";text-decoration:none;font-weight:600;font-size:14px;font-family:'Segoe UI',Arial,sans-serif\">"
				+ esc(label) + "</a>";
	}

	/**
	 * The whole email: the DDD logo above a white card on a light grey page, the content in the card, and a quiet
	 * footer. Built with tables and inline styles, which is what email programs (Outlook, Gmail) understand.
	 */
	public String page(String body, String logoSrc) {
		Config c = config();
		return "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><meta name=\"viewport\" content=\"width=device-width\"></head>"
				+ "<body style=\"margin:0;padding:0;background:#f3f4f8\">"
				+ "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#f3f4f8\"><tr><td align=\"center\" style=\"padding:32px 12px\">"
				+ "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:600px;font-family:'Segoe UI',Helvetica,Arial,sans-serif;color:#374151\">"
				+ "<tr><td align=\"center\" style=\"padding:0 0 22px\"><img src=\"" + esc(logoSrc) + "\" width=\"150\" alt=\"Digital Divide Data\" style=\"display:block;width:150px;height:auto;border:0\"></td></tr>"
				+ "<tr><td style=\"background:#ffffff;border:1px solid #e5e7eb;border-radius:16px;padding:36px 36px 32px;font-size:15px;line-height:1.65\">"
				+ "<div style=\"height:4px;width:56px;background:#304675;border-radius:4px;margin:0 0 22px\"></div>"
				+ body + "</td></tr>"
				+ "<tr><td align=\"center\" style=\"padding:22px 24px 0;color:#8a93a6;font-size:12px;line-height:1.6\">"
				+ "<b style=\"color:#5b6478\">WAVE</b> &middot; Work Analytics Value Evaluation &middot; Digital Divide Data<br>"
				+ esc(templates.footer()) + "<br>"
				+ "<a href=\"" + esc(c.baseUrl()) + "\" style=\"color:#304675;text-decoration:underline\">Open WAVE</a>"
				+ "</td></tr></table></td></tr></table></body></html>";
	}

	/** A heading with a coloured badge (older callers). */
	public static String heading(String title, String badge, String color) {
		return "<div style=\"margin:0 0 14px\">" + (badge == null ? "" : "<span style=\"display:inline-block;background:" + color
				+ ";color:#fff;font-size:11px;font-weight:700;text-transform:uppercase;letter-spacing:.6px;padding:3px 9px;border-radius:999px\">"
				+ esc(badge) + "</span>") + "<h1 style=\"margin:8px 0 0;font-size:20px;color:#111827\">" + esc(title) + "</h1></div>";
	}

	/** A small table of label / value pairs. */
	/**
	 * The WAVE table, as in the app (wave-theme.css): navy header with white capitals, grey cell lines, every second row
	 * shaded, inside a rounded white card.
	 */
	public static final String TABLE = "width:100%;border-collapse:separate;border-spacing:0;border:1px solid #e6eaf0;border-radius:12px;overflow:hidden;margin:4px 0 20px;background:#ffffff";

	public static String th(int col, boolean right) {
		return "background:#304675;color:#ffffff;font-size:11px;font-weight:700;letter-spacing:.03em;text-transform:uppercase;padding:11px 12px;"
				+ "white-space:nowrap;text-align:" + (right ? "right" : "left") + ";" + (col > 0 ? "border-left:1px solid #465a86;" : "");
	}

	public static String td(int row, int col, String extra) {
		return "padding:9px 12px;font-size:13px;color:#27324a;border-top:1px solid #d3dae4;" + (col > 0 ? "border-left:1px solid #d3dae4;" : "")
				+ (row % 2 == 1 ? "background:#f8f9fb;" : "background:#ffffff;") + (extra == null ? "" : extra);
	}

	/** A WAVE table from plain values; columns from {@code rightFrom} on are numbers (right-aligned); {@code extra[i]} styles column i. */
	public static String grid(String[] heads, int rightFrom, java.util.List<String[]> rows, String[] extra) {
		StringBuilder b = new StringBuilder("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"" + TABLE + "\"><tr>");
		for (int i = 0; i < heads.length; i++) b.append("<th style=\"").append(th(i, i >= rightFrom)).append("\">").append(esc(heads[i])).append("</th>");
		b.append("</tr>");
		for (int r = 0; r < rows.size(); r++) {
			b.append("<tr>");
			for (int i = 0; i < heads.length; i++)
				b.append("<td style=\"").append(td(r, i, (i >= rightFrom ? "text-align:right;" : "") + (extra != null && i < extra.length && extra[i] != null ? extra[i] : "")))
						.append("\">").append(esc(rows.get(r)[i])).append("</td>");
			b.append("</tr>");
		}
		return b.append("</table>").toString();
	}

	/** Figures as the app's stat cards: label, big number, a short note. */
	public static String statCards(String[][] cards) {
		StringBuilder b = new StringBuilder("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"width:100%;border-collapse:separate;border-spacing:8px 0;margin:6px -8px 20px;width:calc(100% + 16px)\"><tr>");
		for (String[] c : cards)
			b.append("<td valign=\"top\" style=\"background:#ffffff;border:1px solid #e6eaf0;border-radius:14px;padding:14px 14px 12px;text-align:left\">")
					.append("<div style=\"font-size:12px;color:#667085\">").append(esc(c[0])).append("</div>")
					.append("<div style=\"font-size:22px;line-height:1.25;font-weight:700;color:#101828;white-space:nowrap\">").append(esc(c[1])).append("</div>")
					.append("<div style=\"font-size:11px;color:#98a2b3\">").append(esc(c[2])).append("</div></td>");
		return b.append("</tr></table>").toString();
	}

	public static String facts(String[][] rows) {
		StringBuilder b = new StringBuilder("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"" + TABLE + "\">");
		for (int i = 0; i < rows.length; i++) {
			String line = i == 0 ? "" : "border-top:1px solid #d3dae4;";
			b.append("<tr><td style=\"padding:10px 14px;background:#f8f9fb;color:#304675;font-weight:700;font-size:11px;letter-spacing:.03em;text-transform:uppercase;width:36%;border-right:1px solid #d3dae4;")
					.append(line).append("\">").append(esc(rows[i][0]))
					.append("</td><td style=\"padding:10px 14px;background:#ffffff;font-weight:600;color:#27324a;font-size:14px;").append(line).append("\">").append(esc(rows[i][1])).append("</td></tr>");
		}
		return b.append("</table>").toString();
	}
}
