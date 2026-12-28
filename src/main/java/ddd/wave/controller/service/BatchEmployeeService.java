package ddd.wave.controller.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.entity.Employee;
import ddd.wave.entity.Role;
import ddd.wave.entity.Subtask;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.RoleRepository;
import ddd.wave.repo.SubtaskRepository;

@Service
public class BatchEmployeeService {

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.AccountEmails accounts;


	private final EmployeeRepository employeeRepository;
	private final RoleRepository roleRepository;
	private final SubtaskRepository subtaskRepository;
	private final BCryptPasswordEncoder bCryptPasswordEncoder;
	@Value("${app.users.start.password}")
	private String startPassword;

	// e.g. ["Default A", "Default B"] injected same as your controller
	private final List<String> defaultSubtaskNames;

	public BatchEmployeeService(EmployeeRepository employeeRepository, RoleRepository roleRepository,
			SubtaskRepository subtaskRepository, BCryptPasswordEncoder bCryptPasswordEncoder,
			@Value("${wave.default.subtaskNames}") List<String> defaultSubtaskNames) {
		this.employeeRepository = employeeRepository;
		this.roleRepository = roleRepository;
		this.subtaskRepository = subtaskRepository;
		this.bCryptPasswordEncoder = bCryptPasswordEncoder;
		this.defaultSubtaskNames = defaultSubtaskNames;
	}

	@Transactional
	public List<Employee> saveBatch(List<TempEmployeeRow> rows, ddd.wave.util.Office office) {
		// ---- 0) Load/Create ROLE_EMPLOYEE once ----
		Role employeeRole = roleRepository.findByName("ROLE_EMPLOYEE");
		if (employeeRole == null) {
			employeeRole = new Role();
			employeeRole.setName("ROLE_EMPLOYEE");
			employeeRole = roleRepository.save(employeeRole);
		}

		// ---- 2) Prefetch default subtasks once ----
		List<Subtask> defaultSubtasks = defaultSubtaskNames.isEmpty() ? Collections.emptyList()
				: subtaskRepository.findBySubtaskNameIn(defaultSubtaskNames);

		// ---- 3) Build all Employees in memory ----
		List<Employee> toSave = new ArrayList<>(rows.size());
		java.util.Map<String, List<TempEmployeeRow>> byPerson = rows.stream().collect(Collectors
				.groupingBy(TempEmployeeRow::getEmployeeId, java.util.LinkedHashMap::new, Collectors.toList()));
		for (List<TempEmployeeRow> own : byPerson.values()) {
			TempEmployeeRow r = own.get(0);
			ddd.wave.config.UploadProgress.set(15 + toSave.size() * 80 / rows.size());
			Employee e = new Employee();
			e.setFullName(r.getFullName());
			e.setUsername(r.getEmployeeId());
			e.setEmail(r.getEmail());
			e.setPassword(accounts.unusablePassword()); // the welcome email sets theirs
			e.setMustChangePassword(true); // they choose their own at first sign-in
			e.setActive(true);
			e.setOffice(office);
			e.setRoles(Set.of(employeeRole));

			// downtime only: what they work on comes from their projects
			List<Subtask> assigned = new ArrayList<>(defaultSubtasks);
			e.setSubtasks(assigned);

			// if you maintain the bidirectional side, do it once here without saving
			// Subtask:
			for (Subtask s : assigned) {
				if (!s.getEmployees().contains(e)) {
					s.getEmployees().add(e);
				}
			}
			toSave.add(e);
		}

		// ---- 4) Batch save (JPA + Hibernate batching) ----
		// If you want to keep memory low for very large files, flush in chunks:
		final int batch = 50;
		for (int i = 0; i < toSave.size(); i += batch) {
			int end = Math.min(i + batch, toSave.size());
			employeeRepository.saveAll(toSave.subList(i, end));
			// If you have EntityManager injected, you can flush/clear here:
			// entityManager.flush();
			// entityManager.clear();
		}

		accounts.welcome(toSave, org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getName());
		return toSave;
	}
}
