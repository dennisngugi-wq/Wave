package ddd.wave.controller;

import java.security.Principal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import ddd.wave.config.Permission;
import ddd.wave.entity.User;
import ddd.wave.repo.UserRepository;
import ddd.wave.repo.UserRestrictionRepository;

/** The signed-in person's own account details and what they are allowed to do. */
@Controller
public class ProfileController {

	@Autowired
	private UserRepository users;

	@Autowired
	private UserRestrictionRepository restrictions;

	@Autowired
	private BCryptPasswordEncoder encoder;

	/**
	 * A person corrects their own name and email. The staff ID is what links them to their work, so it is not a field
	 * here and nothing in this method touches it. Changing the email needs the password, because the email decides where
	 * sign-in details go and which Google account gets in; someone who came in through Google has already proved it.
	 */
	@PostMapping("/profile")
	public String update(@RequestParam String fullName, @RequestParam String email,
			@RequestParam(required = false) String currentPassword, Principal principal,
			jakarta.servlet.http.HttpSession session, RedirectAttributes ra) {
		User user = users.findByUsername(principal.getName()).orElseThrow();
		String name = fullName.trim().replaceAll("\\s+", " ");
		String mail = email.trim();
		boolean newMail = !mail.equalsIgnoreCase(user.getEmail() == null ? "" : user.getEmail());
		String problem = null;
		if (name.length() < 2 || name.length() > 100) problem = "Enter your full name (2 to 100 characters).";
		else if (mail.length() > 254 || !mail.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) problem = "Enter a valid email address.";
		else if (newMail && session.getAttribute(ddd.wave.security.GoogleSignIn.SESSION) == null
				&& (currentPassword == null || !encoder.matches(currentPassword, user.getPassword())))
			problem = "Enter your current password to change your email address.";
		else if (newMail && (users.findAllByEmailIgnoreCase(mail).stream().anyMatch(o -> o.getId() != user.getId())
				|| users.findAllByUsernameIgnoreCase(mail).stream().anyMatch(o -> o.getId() != user.getId())))
			problem = "That email address belongs to another account.";
		if (problem == null) {
			user.setFullName(name);
			user.setEmail(mail);
			users.save(user);
		}
		ra.addFlashAttribute("waveNotice", problem == null ? "Your profile was saved." : problem);
		ra.addFlashAttribute("waveNoticeType", problem == null ? "success" : "error");
		return "redirect:/profile";
	}

	@GetMapping("/profile")
	public String profile(Principal principal, Authentication auth, Model model, jakarta.servlet.http.HttpSession session) {
		User user = users.findByUsername(principal.getName()).orElseThrow();
		boolean superAdmin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_SUPERADMIN"));
		String type = auth.getAuthorities().stream().map(a -> switch (a.getAuthority()) {
		case "ROLE_ADMIN" -> "ADMIN";
		case "ROLE_SUPERVISOR" -> "SUPERVISOR";
		case "ROLE_MANAGER" -> "PM";
		case "ROLE_SOLUTIONS" -> "SOLUTIONS";
		case "ROLE_EMPLOYEE" -> "EMPLOYEE";
		default -> "";
		}).filter(t -> !t.isEmpty()).findFirst().orElse("");
		Set<String> off = restrictions.findByUserId(user.getId()).stream().map(r -> r.getCode()).collect(Collectors.toSet());

		Map<String, List<String>> access = new LinkedHashMap<>();
		for (Permission p : Permission.values()) {
			if (superAdmin ? p.appliesTo("ADMIN") : p.appliesTo(type) && !off.contains(p.name()))
				access.computeIfAbsent(p.getArea(), k -> new ArrayList<>()).add(p.getLabel());
		}
		model.addAttribute("account", user);
		model.addAttribute("needsPassword", session.getAttribute(ddd.wave.security.GoogleSignIn.SESSION) == null);
		model.addAttribute("access", access);
		model.addAttribute("superAdmin", superAdmin);
		return "profile";
	}
}
