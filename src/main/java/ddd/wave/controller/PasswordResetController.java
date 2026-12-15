package ddd.wave.controller;

import java.security.Principal;
import java.security.SecureRandom;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import ddd.wave.config.FormErrors;
import ddd.wave.entity.User;
import ddd.wave.repo.UserRepository;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Lets an Admin, Super Admin or Supervisor issue a new password to someone they look after.
 * The new password is either generated here or typed in, and is shown once so it can be handed over.
 */
@Controller
public class PasswordResetController {

	private static final Logger log = LoggerFactory.getLogger(PasswordResetController.class);
	private static final String ALPHABET_UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
	private static final String ALPHABET_LOWER = "abcdefghijkmnopqrstuvwxyz";
	private static final String ALPHABET_DIGIT = "23456789";
	private static final SecureRandom RANDOM = new SecureRandom();

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private BCryptPasswordEncoder encoder;

	@GetMapping("/forgot-password")
	public String forgotPassword() {
		return "forgot-password";
	}

	@GetMapping("/manage/reset-password")
	public String form(@RequestParam(required = false) Long userId, Model model) {
		if (userId != null) {
			userRepository.findById(userId).ifPresent(u -> {
				model.addAttribute("targetName", u.getUsername());
				model.addAttribute("targetUserId", u.getId());
			});
		}
		return "admin-reset-password";
	}

	@PostMapping("/manage/reset-password")
	public String reset(@RequestParam(required = false) String identifier,
			@RequestParam(required = false) Long userId,
			@RequestParam(defaultValue = "generate") String mode,
			@RequestParam(required = false) String newPassword,
			Principal principal, Authentication auth, Model model, HttpServletResponse response) {

		Optional<User> userOp = Optional.empty();
		if (userId != null) {
			userOp = userRepository.findById(userId);
		}
		if (userOp.isEmpty() && identifier != null && !identifier.isBlank()) {
			String id = identifier.trim();
			userOp = userRepository.findByUsername(id);
			if (userOp.isEmpty()) {
				userOp = userRepository.findByEmail(id);
			}
		}
		if (userOp.isEmpty()) {
			return FormErrors.back("identifier", "No user found with that username or email.");
		}
		User user = userOp.get();

		String denied = notAllowed(auth, user);
		if (denied != null) {
			return FormErrors.back("identifier", denied);
		}

		String password;
		if ("staffid".equals(mode)) {
			password = user.getUsername();
		} else if ("custom".equals(mode)) {
			if (newPassword == null || newPassword.length() < 4) {
				return FormErrors.back("newPassword", "The new password must be at least 4 characters.");
			}
			password = newPassword;
		} else {
			password = generate();
		}

		user.setPassword(encoder.encode(password));
		user.setMustChangePassword(true);
		userRepository.save(user);
		log.warn("AUDIT: password for user '{}' was reset by '{}' ({})", user.getUsername(), principal.getName(),
				"staffid".equals(mode) ? "staff id" : "custom".equals(mode) ? "typed" : "generated");

		// Shown once; never cache this page.
		response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
		response.setHeader("Pragma", "no-cache");
		model.addAttribute("targetName", user.getUsername());
		model.addAttribute("issuedPassword", password);
		return "admin-password-issued";
	}

	/** Returns a reason when the signed-in person may not reset this user, otherwise null. */
	private String notAllowed(Authentication auth, User target) {
		Set<String> mine = auth.getAuthorities().stream().map(a -> a.getAuthority().replace("ROLE_", ""))
				.collect(Collectors.toSet());
		Set<String> theirs = target.getRoles().stream().map(r -> r.getName().replace("ROLE_", ""))
				.collect(Collectors.toSet());
		if (target.getUsername().equals(auth.getName())) {
			return "Use Change Password to change your own password.";
		}
		if (mine.contains("SUPERADMIN")) {
			return null;
		}
		if (theirs.contains("SUPERADMIN") || theirs.contains("ADMIN")) {
			return "Only a Super Admin can reset an Admin's password.";
		}
		if (mine.contains("ADMIN")) {
			return null;
		}
		if (mine.contains("SUPERVISOR") && theirs.contains("EMPLOYEE")) {
			return null;
		}
		return "You are not allowed to reset this user's password.";
	}

	/** 12 characters with upper, lower and digit; no look-alike characters (0/O, 1/l/I). */
	static String generate() {
		String all = ALPHABET_UPPER + ALPHABET_LOWER + ALPHABET_DIGIT;
		StringBuilder sb = new StringBuilder();
		sb.append(ALPHABET_UPPER.charAt(RANDOM.nextInt(ALPHABET_UPPER.length())));
		sb.append(ALPHABET_LOWER.charAt(RANDOM.nextInt(ALPHABET_LOWER.length())));
		sb.append(ALPHABET_DIGIT.charAt(RANDOM.nextInt(ALPHABET_DIGIT.length())));
		while (sb.length() < 12) {
			sb.append(all.charAt(RANDOM.nextInt(all.length())));
		}
		char[] c = sb.toString().toCharArray();
		for (int i = c.length - 1; i > 0; i--) {
			int j = RANDOM.nextInt(i + 1);
			char t = c[i]; c[i] = c[j]; c[j] = t;
		}
		return new String(c);
	}
}
