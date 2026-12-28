package ddd.wave.controller;

import ddd.wave.config.FormErrors;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import ddd.wave.bind.AdminForm;
import ddd.wave.entity.Admin;
import ddd.wave.entity.Role;
import ddd.wave.repo.AdminRepository;
import ddd.wave.repo.RoleRepository;
import ddd.wave.repo.UserRepository;
import jakarta.validation.Valid;

@Controller
public class SuperAdminController {

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.AccountEmails accounts;


	@Autowired
	private ddd.wave.service.PeopleOffices peopleOffices;

	@Autowired
	UserRepository userRepository;

	@Autowired
	AdminRepository adminRepository;

	@Autowired
	BCryptPasswordEncoder bcryptPassEncoder;

	@Autowired
	RoleRepository roleRepository;

	@Value("${app.users.start.password}")
	private String startPassword;

	@Autowired
	private ddd.wave.controller.service.DashboardStats dashboardStats;

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.TeamDashboard teamDashboard;

	@GetMapping("/superadmin/panel")
	public String superAdminPanel(org.springframework.security.core.Authentication auth,
			@org.springframework.web.bind.annotation.ModelAttribute("dashFilter") ddd.wave.service.TeamDashboard.Filter filter, Model model) {
		dashboardStats.addTo(model);
		model.addAttribute("team", teamDashboard.build(auth, filter));
		model.addAttribute("dashEmbedded", true);
		return "superadmin-panel";
	}

	@GetMapping("/superadmin/edit-admin/{adminId}")
	public String showEditAdminForm(Model model, @PathVariable Long adminId) {

		Optional<Admin> adminOp = adminRepository.findById(adminId);

		if (adminOp.isPresent()) {
			model.addAttribute("edit", true);
			model.addAttribute("adminForm", adminOp.get());
			return "superadmin-edit-admin";
		}

		model.addAttribute("message", "Admin with provided ID is not available");
		return "error";

	}

	@PostMapping("/superadmin/edit-admin")
	public String handleEditAdminForm(@Valid @ModelAttribute("adminForm") AdminForm adminForm, BindingResult result,
			Model model) {

		if (result.hasErrors()) {
			return FormErrors.back(result);
		}

		Admin admin = adminForm.toAdmin();

		if (adminRepository.findByUsername(admin.getUsername()).isEmpty()) {

			return FormErrors.back("User you provided does not exist");
		}

		Optional<Admin> admOp = adminRepository.findByUsername(admin.getUsername());

		if (admOp.isPresent()) {
			Admin adm = admOp.get();
			adm.setFullName(admin.getFullName());
			adm.setEmail(admin.getEmail());
			userRepository.save(adm);
		}
		return "redirect:/superadmin/panel";
	}

	@GetMapping("/superadmin/add-admin")
	public String showAddAdminForm(Model model) {
		model.addAttribute("adminForm", new AdminForm());
		return "superadmin-add-admin";
	}

	@PostMapping("/superadmin/add-admin")
	public String handleAddAdminForm(@Valid @ModelAttribute("adminForm") AdminForm adminForm, BindingResult result,
			Model model) {

		if (result.hasErrors()) {
			return FormErrors.back(result);
		}

		Admin admin = adminForm.toAdmin();

		if (userRepository.findByUsername(admin.getUsername()).isPresent()
				|| (admin.getEmail() != null && userRepository.findByEmail(admin.getEmail()).isPresent())) {
			return FormErrors.back("That username or email is already used by another account. Choose different ones.");
		}
		if (!adminRepository.findByUsername(admin.getUsername()).isEmpty()) {

			return FormErrors.back("User with provided username already exists");
		}

		admin.setPassword(accounts.unusablePassword()); // the welcome email sets theirs
		admin.setMustChangePassword(true);

		Role role = new Role();
		role.setName("ROLE_ADMIN");
		if (roleRepository.findByName("ADMIN") == null) {
			roleRepository.save(role);
		}

		Set<Role> n =new HashSet<>(Arrays.asList(role));
				//Set.of(role);
		admin.setRoles(n);

		userRepository.save(admin);
		((org.springframework.web.context.request.ServletRequestAttributes) org.springframework.web.context.request.RequestContextHolder
					.currentRequestAttributes()).getRequest().getSession().setAttribute("waveNotice", accounts.welcome(java.util.List.of(admin), org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getName()));
		return "redirect:/superadmin/view-admins";
	}

	@GetMapping("/superadmin/view-admins")
	public String viewAdmins(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, Model model) {

		Page<Admin> admins = adminRepository.findAll(PageRequest.of(page, size));
		model.addAttribute("offices", peopleOffices.all());
		model.addAttribute("admins", admins);
		// Super Admins are admins too, but are a separate account type: list them on the first page.
		model.addAttribute("superAdmins", page == 0 ? userRepository.findSuperAdmins() : java.util.List.of());
		return "superadmin-view-admins";
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.OfficeAdmins officeAdmins;

	@GetMapping("/superadmin/toggle-admin/{adminId}")
	public String enableDisableAdmin(Model model, @PathVariable Long adminId) {

		Optional<Admin> adminOp = adminRepository.findById(adminId);
		String message = "Could not complete the operation";

		if (adminOp.isPresent()) {

			Admin admin = adminOp.get();
			if (!admin.isActive()) {
				var taken = officeAdmins.refusal(admin, admin.getOffice());
				if (taken.isPresent()) {
					var session = ((org.springframework.web.context.request.ServletRequestAttributes) org.springframework.web.context.request.RequestContextHolder
							.currentRequestAttributes()).getRequest().getSession();
					session.setAttribute("waveNotice", taken.get());
					session.setAttribute("waveNoticeType", "error");
					return "redirect:/superadmin/view-admins";
				}
			}
			admin.setActive(!admin.isActive());
			userRepository.save(admin);

			message = "Operation completed successfully";
			model.addAttribute("message", message);
			return "success";
		}

		model.addAttribute("message", "Operation completed successfully");
		return "error";

	}

	@GetMapping("/superadmin/reset-admin/{adminId}")
	public String resetAdmin(Model model, @PathVariable Long adminId) {

		// The new password is generated or typed on the reset page and shown there once.
		return "redirect:/manage/reset-password?userId=" + adminId;
	}
}