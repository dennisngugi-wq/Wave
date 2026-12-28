package ddd.wave.controller;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import ddd.wave.config.FormErrors;
import ddd.wave.entity.ClientUser;
import ddd.wave.entity.HrTeam;
import ddd.wave.entity.OfficeDirector;
import ddd.wave.entity.ProjectManager;
import ddd.wave.entity.Role;
import ddd.wave.entity.User;
import ddd.wave.repo.ClientRepository;
import ddd.wave.repo.RoleRepository;
import ddd.wave.repo.UserRepository;
import ddd.wave.util.Office;

/** Adds people of the newer groups: Office Director, HR Team, Client, and Project Manager with Task Management. */
@Controller
public class StaffUserController {

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.AccountEmails accounts;


	private static final Map<String, String> LABELS = Map.of("DIRECTOR", "Office Director", "HR", "HR Team",
			"CLIENT", "Client", "PMTM", "Project Manager with Task Management");

	private final UserRepository users;
	private final RoleRepository roles;
	private final ClientRepository clients;
	private final PasswordEncoder encoder;

	public StaffUserController(UserRepository users, RoleRepository roles, ClientRepository clients, PasswordEncoder encoder) {
		this.users = users;
		this.roles = roles;
		this.clients = clients;
		this.encoder = encoder;
	}

	@GetMapping("/admin/add-staff-user")
	public String form(@RequestParam(defaultValue = "HR") String group, Model model) {
		if (!LABELS.containsKey(group)) group = "HR";
		model.addAttribute("group", group);
		model.addAttribute("groupLabel", LABELS.get(group));
		model.addAttribute("clientOptions", clients.findAll());
		return "admin-add-staff-user";
	}

	private Role role(String name) {
		Role r = roles.findByName(name);
		if (r == null) {
			r = new Role();
			r.setName(name);
			r = roles.save(r);
		}
		return r;
	}

	@PostMapping("/admin/add-staff-user")
	@Transactional
	public String create(@RequestParam String group, @RequestParam String username, @RequestParam String fullName,
			@RequestParam String email, @RequestParam(required = false) String office,
			@RequestParam(required = false) Long clientId, org.springframework.web.servlet.mvc.support.RedirectAttributes ra) {
		String u = username == null ? "" : username.trim(), n = fullName == null ? "" : fullName.trim(),
				e = email == null ? "" : email.trim();
		if (!LABELS.containsKey(group)) return FormErrors.back("Pick a valid group.");
		if (u.isEmpty() || n.isEmpty() || !e.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
			return FormErrors.back("Enter a staff ID, a full name and a valid email.");
		}
		if (u.length() > 100 || n.length() > 150 || e.length() > 150) return FormErrors.back("One of the entries is too long.");
		if (users.findByUsername(u).isPresent()) return FormErrors.back("Staff ID '" + u + "' is already used.");
		if (users.findByEmail(e).isPresent()) return FormErrors.back("The email " + e + " is already used.");
		if ("CLIENT".equals(group) && (clientId == null || !clients.existsById(clientId))) {
			return FormErrors.back("Pick the client company this person belongs to.");
		}

		User user;
		switch (group) {
		case "DIRECTOR" -> {
			OfficeDirector d = new OfficeDirector();
			d.setOffice(office != null && office.matches("NBO|PNH|VTE") ? Office.valueOf(office) : null);
			user = d;
		}
		case "CLIENT" -> {
			ClientUser c = new ClientUser();
			c.setClient(clients.findById(clientId).orElseThrow());
			user = c;
		}
		case "PMTM" -> user = new ProjectManager();
		default -> user = new HrTeam();
		}
		user.setUsername(u);
		user.setFullName(n);
		user.setEmail(e);
		user.setPassword(accounts.unusablePassword()); // the welcome email sets theirs
		user.setMustChangePassword(true);
		user.setRoles(new HashSet<>("PMTM".equals(group)
				? List.of(role("ROLE_MANAGER"), role("ROLE_PMTM"))
				: List.of(role(switch (group) {
				case "DIRECTOR" -> "ROLE_DIRECTOR";
				case "CLIENT" -> "ROLE_CLIENT";
				default -> "ROLE_HR";
				}))));
		users.save(user);
		ra.addFlashAttribute("waveNotice", n + " added as " + LABELS.get(group) + ". " + accounts.welcome(List.of(user), org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getName()));
		ra.addFlashAttribute("waveNoticeType", "success");
		return "redirect:/admin/users";
	}
}
