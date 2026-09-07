package ddd.wave.controller;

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

	@GetMapping("/superadmin/panel")
	public String superAdminPanel() {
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
			model.addAttribute("message", "Your form has errors");
			return "error";
		}

		Admin admin = adminForm.toAdmin();

		if (adminRepository.findByUsername(admin.getUsername()).isEmpty()) {

			model.addAttribute("message", "User you provided does not exist");
			return "error";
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
			return "superadmin-add-admin";
		}

		Admin admin = adminForm.toAdmin();

		if (!adminRepository.findByUsername(admin.getUsername()).isEmpty()) {

			model.addAttribute("message", "User with provided username already exists");
			return "error";
		}

		admin.setPassword(bcryptPassEncoder.encode(startPassword));

		Role role = new Role();
		role.setName("ROLE_ADMIN");
		if (roleRepository.findByName("ADMIN") == null) {
			roleRepository.save(role);
		}

		Set<Role> n =new HashSet<>(Arrays.asList(role));
				//Set.of(role);
		admin.setRoles(n);

		userRepository.save(admin);
		return "redirect:/superadmin/view-admins";
	}

	@GetMapping("/superadmin/view-admins")
	public String viewAdmins(@RequestParam(defaultValue = "0") int page, Model model) {

		Page<Admin> admins = adminRepository.findAll(PageRequest.of(page, 10)); // 10 admins per page
		model.addAttribute("admins", admins);
		return "superadmin-view-admins";
	}

	@GetMapping("/superadmin/toggle-admin/{adminId}")
	public String enableDisableAdmin(Model model, @PathVariable Long adminId) {

		Optional<Admin> adminOp = adminRepository.findById(adminId);
		String message = "Could not complete the operation";

		if (adminOp.isPresent()) {

			Admin admin = adminOp.get();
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

		Optional<Admin> adminOp = adminRepository.findById(adminId);
		String message = "Could not complete the operation";

		if (adminOp.isPresent()) {

			Admin admin = adminOp.get();
			admin.setPassword(bcryptPassEncoder.encode(startPassword));
			userRepository.save(admin);

			message = "Operation completed successfully";
			model.addAttribute("message", message);
			return "success";
		}

		model.addAttribute("message", message);
		return "error";

	}
}