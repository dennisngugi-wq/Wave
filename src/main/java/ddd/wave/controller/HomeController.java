package ddd.wave.controller;

import ddd.wave.config.FormErrors;
import java.security.Principal;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.entity.User;
import ddd.wave.repo.UserRepository;

@Controller
public class HomeController {

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.security.GoogleSignIn google;

	@Autowired
	BCryptPasswordEncoder bcryptPassEncoder;

	@Autowired
	UserRepository userRepository;

	@Autowired
	private ddd.wave.security.SamlSignIn saml;

	@GetMapping("/")
	public String home(Authentication authentication, Model model) {

		// Already signed in (this browser session or "remember me"): skip the login page.
		if (authentication != null && authentication.isAuthenticated()
				&& !(authentication instanceof org.springframework.security.authentication.AnonymousAuthenticationToken)) {
			return "redirect:/dashboard";
		}
		// SAML is what the company's Google is set up for, so it takes the button when both are on.
		model.addAttribute("googleSignIn", saml.enabled() || google.enabled());
		model.addAttribute("googleHref", saml.enabled() ? "/saml2/authenticate/google" : "/oauth2/authorization/google");
		return "index";
	}

	private static boolean has(Authentication a, String role) {
		return a.getAuthorities().stream().anyMatch(x -> x.getAuthority().equals(role));
	}

	@GetMapping("/dashboard")
	public String dashboard(Authentication authentication, Model model, jakarta.servlet.http.HttpSession session) {

		if (authentication == null)
			return "redirect:/";

		boolean isSuperAdmin = authentication.getAuthorities().stream()
				.anyMatch(auth -> auth.getAuthority().equals("ROLE_SUPERADMIN"));

		boolean isAdmin = authentication.getAuthorities().stream()
				.anyMatch(auth -> auth.getAuthority().equals("ROLE_ADMIN"));

		boolean isManager = authentication.getAuthorities().stream()
				.anyMatch(auth -> auth.getAuthority().equals("ROLE_MANAGER"));

		boolean isSupervisor = authentication.getAuthorities().stream()
				.anyMatch(auth -> auth.getAuthority().equals("ROLE_SUPERVISOR"));

		boolean isEmployee = authentication.getAuthorities().stream()
				.anyMatch(auth -> auth.getAuthority().equals("ROLE_EMPLOYEE"));

		boolean isSolutions = authentication.getAuthorities().stream()
				.anyMatch(auth -> auth.getAuthority().equals("ROLE_SOLUTIONS"));

		// Same order as the menu (GlobalModelAttributes.currentRoleKey): someone with several roles lands on the
		// home page of the highest one, so the page and the menu always agree.
		if (isSuperAdmin)
			return "redirect:/superadmin/panel";
		else if (isAdmin)
			return "redirect:/admin/panel";
		else if (isSupervisor)
			// The supervisor's home: their team's figures (who is working today, output against target, trends).
			return "redirect:/supervisor/panel";
		else if (isManager)
			return "redirect:/project-manager/panel";
		else if (isSolutions)
			return "redirect:/solutions-manager/panel";
		else if (isEmployee)
			return "redirect:/employee/panel";
		else if (has(authentication, "ROLE_DIRECTOR") || has(authentication, "ROLE_CLIENT"))
			return "redirect:/my-projects";
		else if (has(authentication, "ROLE_HR"))
			return "redirect:/staff";
		else
			return "/";

	}

	@GetMapping("/changePassword")
	public String changePassword() {

		return "change-password";
	}

	/** Shown after the first sign-in (or a reset): choose a new password, or keep this one. */
	@GetMapping("/first-login")
	public String firstLogin(Principal principal) {
		boolean ask = userRepository.findByUsername(principal.getName()).map(User::isMustChangePassword).orElse(false);
		return ask ? "first-login" : "redirect:/dashboard";
	}

	@PostMapping("/changePassword")
	public String changePassword(@RequestParam String currentPassword, @RequestParam String newPassword,
			@RequestParam String confirmPassword, Principal principal, RedirectAttributes redirectAttributes,
			Model model) {

		Optional<User> userOp = userRepository.findByUsername(principal.getName());

		if (userOp.isEmpty()) {
			return FormErrors.back("An error occured the request cannot be completed.");
		}

		User user = userOp.get();

		if (!bcryptPassEncoder.matches(currentPassword, user.getPassword())) {

			return FormErrors.back("Current password you entered is incorrect,try again.");
		}

		if (newPassword.length() < 4) {
			return FormErrors.back("newPassword", "The new password must be at least 4 characters.");
		}

		if (newPassword.equals(currentPassword)) {
			return FormErrors.back("newPassword", "Choose a password different from the current one.");
		}

		if (!newPassword.equals(confirmPassword)) {
			return FormErrors.back("New password and confirmation do not match.");
		}

		user.setPassword(bcryptPassEncoder.encode(newPassword));
		user.setMustChangePassword(false);
		userRepository.save(user); // persist changes

		model.addAttribute("message", "Password changed successfully.");
		return "success";
	}
}
