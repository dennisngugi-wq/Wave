package ddd.wave.controller;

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

	@Autowired
	BCryptPasswordEncoder bcryptPassEncoder;

	@Autowired
	UserRepository userRepository;

	@GetMapping("/")
	public String home() {

		return "index";
	}

	@GetMapping("/dashboard")
	public String dashboard(Authentication authentication, Model model) {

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

		if (isEmployee)
			return "redirect:/employee/fill-productivity";

		else if (isSupervisor)

			return "redirect:/supervisor/panel";

		else if (isAdmin)
			return "redirect:/admin/panel";

		else if (isManager)
			return "redirect:/project-manager/panel";

		else if (isSuperAdmin)
			return "redirect:/superadmin/panel";

		else if (isSolutions)
			return "redirect:/solutions-manager/panel";

		else
			return "/";

	}

	@GetMapping("/changePassword")
	public String changePassword() {

		return "change-password";
	}

	@PostMapping("/changePassword")
	public String changePassword(@RequestParam String currentPassword, @RequestParam String newPassword,
			@RequestParam String confirmPassword, Principal principal, RedirectAttributes redirectAttributes,
			Model model) {

		Optional<User> userOp = userRepository.findByUsername(principal.getName());

		if (userOp.isEmpty()) {
			model.addAttribute("message", "An error occured the request cannot be completed.");
			return "error";
		}

		User user = userOp.get();

		if (!bcryptPassEncoder.matches(currentPassword, user.getPassword())) {

			model.addAttribute("message", "Current password you entered is incorrect,try again.");
			return "error";
		}

		if (!newPassword.equals(confirmPassword)) {
			model.addAttribute("message", "New password and confirmation do not match.");
			return "error";
		}

		user.setPassword(bcryptPassEncoder.encode(newPassword));
		userRepository.save(user); // persist changes

		model.addAttribute("message", "Password changed successfully.");
		return "success";
	}
}
