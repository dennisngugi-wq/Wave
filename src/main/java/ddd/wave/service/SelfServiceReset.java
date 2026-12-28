package ddd.wave.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.entity.PasswordResetToken;
import ddd.wave.entity.User;
import ddd.wave.repo.PasswordResetTokenRepository;
import ddd.wave.repo.UserRepository;

/**
 * Forgot password, end to end: the person gives their work email (or staff ID), WAVE emails a one-time link that works
 * for {@link #VALID_MINUTES} minutes, they choose a new password, and WAVE emails them that it was changed.
 * The page never says whether an account exists, requests are limited, and only a hash of the link is stored.
 */
@Service
public class SelfServiceReset {

	private static final Logger log = LoggerFactory.getLogger(SelfServiceReset.class);
	public static final int VALID_MINUTES = 30;
	private static final int PER_PERSON_PER_HOUR = 5;
	private static final int PER_ADDRESS_PER_HOUR = 15;
	private static final SecureRandom RANDOM = new SecureRandom();

	private final UserRepository users;
	private final PasswordResetTokenRepository tokens;
	private final BCryptPasswordEncoder encoder;
	private final MailService mail;
	private final EmailTemplates templates;
	/** Requests per network address in the last hour (kept in memory: it only has to slow down guessing). */
	private final Map<String, List<Long>> byAddress = new ConcurrentHashMap<>();

	public SelfServiceReset(UserRepository users, PasswordResetTokenRepository tokens, BCryptPasswordEncoder encoder,
			MailService mail, EmailTemplates templates) {
		this.users = users;
		this.tokens = tokens;
		this.encoder = encoder;
		this.mail = mail;
		this.templates = templates;
	}

	static String hash(String token) {
		try {
			byte[] d = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
			StringBuilder sb = new StringBuilder();
			for (byte b : d) sb.append(String.format("%02x", b));
			return sb.toString();
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private boolean tooManyFrom(String address) {
		long now = System.currentTimeMillis();
		List<Long> times = byAddress.computeIfAbsent(address, k -> new java.util.concurrent.CopyOnWriteArrayList<>());
		times.removeIf(t -> now - t > 3_600_000L);
		if (times.size() >= PER_ADDRESS_PER_HOUR) return true;
		times.add(now);
		return false;
	}

	/** Account that a typed email or staff ID points to, when exactly one active account does. */
	private User find(String typed) {
		String id = typed == null ? "" : typed.trim();
		if (id.isEmpty() || id.length() > 120) return null;
		List<User> found;
		if (id.contains("@")) {
			found = users.findAllByEmailIgnoreCase(id);
		} else {
			found = users.findByUsername(id).map(List::of).orElse(List.of());
			if (found.isEmpty()) found = users.findAllByUsernameIgnoreCase(id);
			if (found.isEmpty()) found = users.findAllByEmailIgnoreCase(id);
		}
		List<User> usable = found.stream().filter(u -> u.isActive() && !u.isArchived()).toList();
		if (usable.size() != 1) {
			if (usable.size() > 1) log.warn("password reset not sent: {} accounts share the identifier/email", usable.size());
			return null;
		}
		return usable.get(0);
	}

	/**
	 * Sends the link when the account exists. Returns null on success, or a message explaining why no link was sent.
	 */
	@Transactional
	public String request(String typed, String fromAddress) {
		return request(typed, fromAddress, null);
	}

	@Transactional
	public String request(String typed, String fromAddress, String baseUrl) {
		String id = typed == null ? "" : typed.trim();
		if (id.isEmpty()) return "Enter your email address or staff ID.";
		if (tooManyFrom(fromAddress == null ? "?" : fromAddress)) {
			log.warn("password reset requests limited for {}", fromAddress);
			return "Too many attempts. Please try again later.";
		}
		User u = find(id);
		if (u == null) return "No account found with that email address or staff ID.";
		if (u.getEmail() == null || !u.getEmail().contains("@")) {
			log.info("password reset not sent: account {} has no email address", u.getUsername());
			return "No email address is set for this account. Contact your supervisor or an admin.";
		}
		if (!mail.isEnabled()) {
			log.info("password reset not sent: mail is not enabled");
			return "Email is not set up on this system yet. Contact your supervisor or an admin.";
		}
		if (tokens.countByUserIdAndRequestedAtAfter(u.getId(), LocalDateTime.now().minusMinutes(15)) >= PER_PERSON_PER_HOUR) {
			log.warn("password reset limited for {}", u.getUsername());
			return "A reset link was already requested recently. Please check your inbox/spam folder, or try again in a few minutes.";
		}
		// Only the newest link works.
		for (PasswordResetToken old : tokens.findByUserIdAndUsedAtIsNull(u.getId())) {
			old.setUsedAt(LocalDateTime.now());
			tokens.save(old);
		}
		byte[] raw = new byte[32];
		RANDOM.nextBytes(raw);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
		PasswordResetToken t = new PasswordResetToken();
		t.setUserId(u.getId());
		t.setTokenHash(hash(token));
		t.setRequestedAt(LocalDateTime.now());
		t.setExpiresAt(LocalDateTime.now().plusMinutes(VALID_MINUTES));
		t.setRequestedFrom(fromAddress);
		tokens.save(t);
		String linkBase = (baseUrl != null && !baseUrl.isBlank()) ? baseUrl.replaceAll("/+$", "") : null;
		String actionUrl = (linkBase != null) ? (linkBase + "/reset-password?token=" + token)
				: mail.link("/reset-password?token=" + token);
		var r = templates.render("password-reset", u.getFullName(), u.getEmail(),
				Map.of("minutes", String.valueOf(VALID_MINUTES), "username", u.getUsername()), null,
				actionUrl, null, null);
		mail.send(MailService.Outgoing.of(u.getEmail(), u.getFullName(), r, "password-reset"));
		return null;
	}

	/** The person a valid, unused, unexpired link belongs to, or null. */
	@Transactional(readOnly = true)
	public User whoseLink(String token) {
		if (token == null || token.isBlank() || token.length() > 100) return null;
		PasswordResetToken t = tokens.findByTokenHash(hash(token)).orElse(null);
		if (t == null || t.getUsedAt() != null || t.getExpiresAt().isBefore(LocalDateTime.now())) return null;
		return users.findById(t.getUserId()).filter(u -> u.isActive() && !u.isArchived()).orElse(null);
	}

	/** Why a new password is not acceptable, or null. */
	public static String weakness(String password, String username) {
		if (password == null || password.length() < 4) return "Use at least 4 characters.";
		if (password.length() > 100) return "Use 100 characters or fewer.";
		if (username != null && password.equalsIgnoreCase(username)) return "The password cannot be your staff ID.";
		return null;
	}

	/** Sets the new password and closes the link. Returns null on success, or what to tell the person. */
	@Transactional
	public String complete(String token, String password, String confirm) {
		User u = whoseLink(token);
		if (u == null) return "This link has expired or was already used. Ask for a new one.";
		if (!password.equals(confirm)) return "The two passwords do not match.";
		String weak = weakness(password, u.getUsername());
		if (weak != null) return weak;
		u.setPassword(encoder.encode(password));
		u.setMustChangePassword(false);
		users.save(u);
		for (PasswordResetToken t : tokens.findByUserIdAndUsedAtIsNull(u.getId())) {
			t.setUsedAt(LocalDateTime.now());
			tokens.save(t);
		}
		log.warn("AUDIT: password for user '{}' was reset by email link", u.getUsername());
		if (u.getEmail() != null && u.getEmail().contains("@")) {
			var r = templates.render("password-changed", u.getFullName(), u.getEmail(), Map.of("username", u.getUsername()), null,
					mail.link("/"), null, null);
			mail.send(MailService.Outgoing.of(u.getEmail(), u.getFullName(), r, "password-changed"));
		}
		return null;
	}

	@Scheduled(cron = "0 15 3 * * *")
	@Transactional
	public void tidy() {
		tokens.deleteByExpiresAtBefore(LocalDateTime.now().minusDays(7));
	}
}
