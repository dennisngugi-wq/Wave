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

	@GetMapping("/profile")
	public String profile(Principal principal, Authentication auth, Model model) {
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
		model.addAttribute("access", access);
		model.addAttribute("superAdmin", superAdmin);
		return "profile";
	}
}
