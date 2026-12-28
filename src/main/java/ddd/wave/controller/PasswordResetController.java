package ddd.wave.controller;

import java.security.Principal;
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
 * Admins, supervisors and project managers email a person fresh sign-in details; they never see or choose the password.
 * A Super Admin can also set one by hand, for when email is not working.
 */
@Controller
public class PasswordResetController {

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.AccountEmails accounts;


	private static final Logger log = LoggerFactory.getLogger(PasswordResetController.class);
	@Autowired
	private UserRepository userRepository;

	@Autowired
	private BCryptPasswordEncoder encoder;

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
			@RequestParam(defaultValue = "email") String mode,
			@RequestParam(required = false) String newPassword,
			Principal principal, Authentication auth, Model model, HttpServletResponse response,
			jakarta.servlet.http.HttpSession session) {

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

		boolean superAdmin = auth.getAuthorities().stream().anyMatch(g -> g.getAuthority().equals("ROLE_SUPERADMIN"));
		if ("email".equals(mode)) {
			String problem = accounts.send(user, false, principal.getName());
			if (problem != null) {
				return FormErrors.back("identifier", "Not sent, and their password is unchanged: " + problem + ".");
			}
			log.warn("AUDIT: login email for user '{}' was sent by '{}'", user.getUsername(), principal.getName());
			session.setAttribute("waveNotice", "Sign-in details were emailed to " + user.getEmail() + ".");
			session.setAttribute("waveNoticeType", "success");
			return "redirect:/manage/reset-password";
		}
		// Setting a password by hand is the fallback for when email is down, and only a Super Admin may.
		if (!superAdmin) {
			return FormErrors.back("identifier", "You cannot set someone else's password. Use Send login email.");
		}
		String password;
		if ("custom".equals(mode)) {
			if (newPassword == null || newPassword.length() < 4) {
				return FormErrors.back("newPassword", "The new password must be at least 4 characters.");
			}
			password = newPassword;
		} else {
			password = ddd.wave.service.AccountEmails.generate();
		}

		user.setPassword(encoder.encode(password));
		user.setMustChangePassword(true);
		userRepository.save(user);
		log.warn("AUDIT: password for user '{}' was set by super admin '{}'", user.getUsername(), principal.getName());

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
		if (theirs.contains("SUPERADMIN")) {
			return "Only a Super Admin can send login details to a Super Admin.";
		}
		if (mine.contains("ADMIN") || mine.contains("SUPERVISOR") || mine.contains("MANAGER")) {
			return null;
		}
		return "You are not allowed to send login details.";
	}
}
