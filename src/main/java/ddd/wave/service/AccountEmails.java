package ddd.wave.service;

import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ddd.wave.entity.User;
import ddd.wave.repo.UserRepository;

/**
 * Emails a person their sign-in details: a welcome when the account is made, or a new temporary password when someone
 * asks for it to be sent. The password is made here, goes only to that person's address, and must be changed at the
 * next sign-in. The wording is fixed in code so that nobody can edit it to send the password anywhere else.
 */
@Service
public class AccountEmails {

	private static final Logger log = LoggerFactory.getLogger(AccountEmails.class);
	private static final String[] SETS = { "ABCDEFGHJKLMNPQRSTUVWXYZ", "abcdefghijkmnopqrstuvwxyz", "23456789" };
	private static final SecureRandom RANDOM = new SecureRandom();

	private final MailService mail;
	private final UserRepository users;
	private final BCryptPasswordEncoder encoder;
	private final Executor executor;

	public AccountEmails(MailService mail, UserRepository users, BCryptPasswordEncoder encoder,
			@Qualifier("applicationTaskExecutor") Executor executor) {
		this.mail = mail;
		this.users = users;
		this.encoder = encoder;
		this.executor = executor;
	}

	/** Why sign-in details cannot be emailed to this person now, or null when they can. */
	public String blocker(User user) {
		if (user.getEmail() == null || !user.getEmail().trim().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))
			return "this account has no valid email address";
		if (!mail.isEnabled()) return "email is switched off or not set up (Settings › Email)";
		if (!mail.config().redirectTo().isEmpty())
			return "email is in trial mode, which would send the password to " + mail.config().redirectTo();
		return null;
	}

	/** A hash nobody knows the password for: what a new account holds until its welcome email is sent. */
	public String unusablePassword() {
		return encoder.encode(generate());
	}

	/**
	 * Sends now. The person's password changes only if the mail server accepts the message, so a failed send never
	 * locks them out. Returns null when sent, otherwise why not.
	 */
	public String send(User user, boolean welcome, String sentBy) {
		String blocked = blocker(user);
		if (blocked != null) return blocked;
		String password = generate();
		var message = new MailService.Outgoing(user.getEmail().trim(), user.getFullName(),
				welcome ? "Welcome to WAVE: your sign-in details" : "Your WAVE sign-in details", body(user, password, welcome),
				null, welcome ? "welcome" : "login-details", null, sentBy);
		if (!mail.sendNow(message)) return "the mail server did not accept the email (see Settings › Email › Sent emails)";
		user.setPassword(encoder.encode(password));
		user.setMustChangePassword(true);
		users.save(user);
		return null;
	}

	/**
	 * Welcomes new accounts in the background, one after another, once they are saved. Returns the sentence to show the
	 * person who created them.
	 */
	public String welcome(List<? extends User> created, String sentBy) {
		List<Long> ids = created.stream().filter(u -> blocker(u) == null).map(u -> (long) u.getId()).toList();
		Runnable work = () -> executor.execute(() -> ids.forEach(id -> {
			try {
				users.findById(id).ifPresent(u -> {
					String problem = send(u, true, sentBy);
					if (problem != null) log.warn("Welcome email not sent to user {}: {}", id, problem);
				});
			} catch (RuntimeException e) {
				log.warn("Welcome email not sent to user {}: {}", id, e.getMessage());
			}
		}));
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					work.run();
				}
			});
		} else work.run();

		if (created.size() == 1) {
			User one = created.get(0);
			String blocked = blocker(one);
			return blocked == null ? "A welcome email with the sign-in details is being sent to " + one.getEmail() + "."
					: "No welcome email was sent because " + blocked + ". They cannot sign in until you use \"Send login email\".";
		}
		int missed = created.size() - ids.size();
		return "Welcome emails are being sent to " + ids.size() + " of " + created.size() + " new accounts."
				+ (missed == 0 ? "" : " " + missed + " cannot sign in until you use \"Send login email\" (no valid address, or email is off).");
	}

	private String body(User user, String password, boolean welcome) {
		String title = welcome ? "Welcome to WAVE" : "Your sign-in details";
		String intro = welcome ? "An account has been created for you." : "A new temporary password has been made for your account.";
		return "<h1 style=\"margin:0 0 14px;font-size:20px;color:#111827\">" + title + "</h1>"
				+ "<p>Hello " + MailService.esc(EmailTemplates.displayName(user.getFullName(), user.getEmail())) + ",</p>"
				+ "<p>" + intro + "</p>"
				+ "<p>Username: <b>" + MailService.esc(user.getUsername()) + "</b><br>Email: <b>" + MailService.esc(user.getEmail())
				+ "</b><br>Temporary password: <b style=\"font-family:Consolas,monospace\">" + password + "</b></p>"
				+ "<p>Sign in with your username or email. You will be asked to choose your own password straight away.</p>"
				+ "<p>" + MailService.button(mail.link("/"), "Sign in to WAVE", "#304675") + "</p>"
				+ "<p style=\"color:#6b7280;font-size:13px\">Do not share this email. If you were not expecting it, tell your supervisor or an admin.</p>";
	}

	/** 12 characters with upper, lower and digit; no look-alikes (0/O, 1/l/I). */
	public static String generate() {
		String all = String.join("", SETS);
		var c = new java.util.ArrayList<Character>();
		for (String set : SETS) c.add(set.charAt(RANDOM.nextInt(set.length())));
		while (c.size() < 12) c.add(all.charAt(RANDOM.nextInt(all.length())));
		java.util.Collections.shuffle(c, RANDOM);
		return c.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining());
	}
}
