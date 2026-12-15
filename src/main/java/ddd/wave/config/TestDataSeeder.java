package ddd.wave.config;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.entity.Client;
import ddd.wave.entity.Employee;
import ddd.wave.entity.Project;
import ddd.wave.entity.ProjectManager;
import ddd.wave.entity.Role;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Supervisor;
import ddd.wave.entity.Task;
import ddd.wave.repo.ClientRepository;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.ProjectManagerRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.RoleRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.SupervisorRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.util.Office;
import ddd.wave.util.ServiceLine;
import ddd.wave.util.SubTaskStatus;
import ddd.wave.util.UnitType;

// Made-up data for testing: runs only when wave.seed.test-data=true.
@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "wave.seed.test-data", havingValue = "true")
public class TestDataSeeder implements CommandLineRunner {

	private final ClientRepository clientRepository;
	private final ProjectRepository projectRepository;
	private final TaskRepository taskRepository;
	private final SubtaskRepository subtaskRepository;
	private final SupervisorRepository supervisorRepository;
	private final EmployeeRepository employeeRepository;
	private final ProjectManagerRepository projectManagerRepository;
	private final RoleRepository roleRepository;
	private final ddd.wave.repo.UserRepository userRepository;
	private final BCryptPasswordEncoder bCryptPasswordEncoder;

	private final Random random = new Random();

	public TestDataSeeder(ClientRepository clientRepository, ProjectRepository projectRepository,
			TaskRepository taskRepository, SubtaskRepository subtaskRepository,
			SupervisorRepository supervisorRepository, EmployeeRepository employeeRepository,
			ProjectManagerRepository projectManagerRepository, RoleRepository roleRepository,
			ddd.wave.repo.UserRepository userRepository,
			BCryptPasswordEncoder bCryptPasswordEncoder) {
		this.clientRepository = clientRepository;
		this.projectRepository = projectRepository;
		this.taskRepository = taskRepository;
		this.subtaskRepository = subtaskRepository;
		this.supervisorRepository = supervisorRepository;
		this.employeeRepository = employeeRepository;
		this.projectManagerRepository = projectManagerRepository;
		this.roleRepository = roleRepository;
		this.userRepository = userRepository;
		this.bCryptPasswordEncoder = bCryptPasswordEncoder;
	}

	private record ProjectSpec(String clientName, Office office, String explicitCode, String taskName,
			String subtaskName) {
	}

	@Override
	@Transactional
	public void run(String... args) throws Exception {

		// Guard: skip if this has already been run once
		if (clientRepository.findByClientName("We Localize").isPresent()) {
			System.out.println("[TestDataSeeder] Test data already seeded — skipping.");
			return;
		}

		System.out.println("[TestDataSeeder] Seeding test clients/projects/employees...");

		List<ProjectSpec> specs = List.of(
				new ProjectSpec("We Localize", Office.NBO, null, "Localization", "Translation"),
				new ProjectSpec("Scandit", Office.NBO, null, "Data Collection", "Annotation"),
				new ProjectSpec("Street View", Office.VTE, null, "Image Processing", "Annotation"),
				new ProjectSpec("Motional", Office.PNH, "103053 Triage - SOW 1",
						"Sensor Data Processing", "Labeling"),
				new ProjectSpec("Cruise", Office.PNH,
						"102528 Cruise - Data Labeling and Mapping Workflows RFI", "Mapping", "Data Labeling"),
				new ProjectSpec("NewsCorp", Office.VTE, "10345P Project Gateway - Post-Processing",
						"Content Processing", "Post-Processing"));

		Map<String, Subtask> subtaskByAccount = new HashMap<>();
		int pmCounter = 1;

		for (ProjectSpec spec : specs) {

			// Client
			Client client = new Client();
			client.setClientName(spec.clientName());
			client.setClientCode(generateUniqueClientCode());
			client = clientRepository.save(client);

			// Project
			Project project = new Project();
			project.setProjectName(spec.clientName());
			project.setProjectCode(spec.explicitCode() != null ? spec.explicitCode() : generateUniqueProjectCode());
			project.setOffice(spec.office());
			project.setServiceLine(ServiceLine.DATA_SERVICES);
			project.setSubTaskStatus(SubTaskStatus.OPEN);
			project.setClient(client);
			project = projectRepository.save(project);

			// Task
			Task task = new Task();
			task.setTaskName(spec.taskName());
			task = taskRepository.save(task);
			task.addProject(project);

			// Subtask
			Subtask subtask = new Subtask();
			subtask.setSubtaskName(spec.subtaskName());
			subtask.setUnitType(UnitType.HOURS);
			subtask.setSubTaskStatus(SubTaskStatus.OPEN);
			subtask.setTargetProductivity(60);
			subtask.setUpperBoundProductivity(61);
			subtask.setTargetLevel("Not Managed");
			subtask.setIsTargetsManaged(false);
			subtask = subtaskRepository.save(subtask);
			task.addSubtask(subtask);

			taskRepository.save(task);
			projectRepository.save(project);

			subtaskByAccount.put(spec.clientName(), subtask);

			// One dedicated project manager per project: pm1, pm2, ...
			String pmUsername = "pm" + pmCounter++;
			ProjectManager pm = new ProjectManager();
			pm.setFullName("Project Manager " + pmUsername);
			pm.setUsername(pmUsername);
			pm.setEmail(pmUsername + "@digitaldividedata.com");
			pm.setPassword(bCryptPasswordEncoder.encode("12345"));
			pm.setRoles(new HashSet<>(List.of(getOrCreateRole("ROLE_MANAGER"))));
			pm = projectManagerRepository.save(pm);

			pm.getTasks().add(task);
			task.getManagers().add(pm);
			projectManagerRepository.save(pm);
			taskRepository.save(task);
		}

		// Read CSV and create/link employees + supervisors
		Map<String, Supervisor> supervisorByFullName = new HashMap<>();

		try (InputStream is = new ClassPathResource("data/employees.csv").getInputStream();
				BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {

			String line;
			boolean firstLine = true;

			while ((line = reader.readLine()) != null) {

				if (firstLine) {
					firstLine = false; // skip header
					continue;
				}
				if (line.isBlank()) {
					continue;
				}

				String[] cols = line.split(",", -1);
				if (cols.length < 6) {
					System.out.println("[TestDataSeeder] Skipping malformed row: " + line);
					continue;
				}

				String col0 = cols[0].trim();
				String col1 = cols[1].trim();
				String employeeName;
				String employeeEmail;

				// Some rows have Name/Email swapped — detect via "@"
				if (col0.contains("@") && !col1.contains("@")) {
					employeeEmail = col0;
					employeeName = col1;
				} else {
					employeeName = col0;
					employeeEmail = col1;
				}

				String staffId = cols[2].trim();
				String managerName = cols[4].trim();
				String account = cols[5].trim();

				if (staffId.isBlank() || account.isBlank()) {
					System.out.println("[TestDataSeeder] Skipping row missing staffId/account: " + line);
					continue;
				}

				Subtask subtask = subtaskByAccount.get(account);
				if (subtask == null) {
					System.out.println("[TestDataSeeder] No project found for account '" + account
							+ "' — skipping row: " + line);
					continue;
				}

				// Find or create the supervisor
				Supervisor supervisor = supervisorByFullName.get(managerName);
				if (supervisor == null) {
					supervisor = findExistingSupervisorByFullName(managerName);
				}
				if (supervisor == null) {
					supervisor = createSupervisor(managerName);
				}
				supervisorByFullName.put(managerName, supervisor);

				if (!supervisor.getSubtasks().contains(subtask)) {
					supervisor.getSubtasks().add(subtask);
					subtask.getSupervisors().add(supervisor);
					supervisorRepository.save(supervisor);
					subtaskRepository.save(subtask);
				}

				// Find or create the employee
				// Find or create the employee
				Employee employee = employeeRepository.findByUsername(staffId);
				if (employee == null) {
				    String finalEmail = employeeEmail.isBlank() ? staffId + "@digitaldividedata.com" : employeeEmail;
				    finalEmail = ensureUniqueEmail(finalEmail, staffId);

				    employee = new Employee();
				    employee.setUsername(staffId);
				    employee.setFullName(employeeName);
				    employee.setEmail(finalEmail);
				    employee.setPassword(bCryptPasswordEncoder.encode("12345"));
				    employee.setRoles(new HashSet<>(List.of(getOrCreateRole("ROLE_EMPLOYEE"))));
				    employee = employeeRepository.save(employee);
				}

				// Link employee to their one subtask
				if (!subtask.getEmployees().contains(employee)) {
					subtask.getEmployees().add(employee);
					employee.getSubtasks().add(subtask);
					subtaskRepository.save(subtask);
					employeeRepository.save(employee);
				}
			}
		} catch (IOException e) {
			System.out.println("[TestDataSeeder] Could not read data/employees.csv: " + e.getMessage());
		}

		System.out.println("[TestDataSeeder] Done seeding test data.");
	}

	private Supervisor findExistingSupervisorByFullName(String fullName) {
		return supervisorRepository.findAll().stream()
				.filter(s -> s.getFullName() != null && s.getFullName().equalsIgnoreCase(fullName))
				.findFirst()
				.orElse(null);
	}

	private Supervisor createSupervisor(String fullName) {
		Supervisor supervisor = new Supervisor();
		supervisor.setFullName(fullName);
		String username = generateUsernameFromName(fullName);
		supervisor.setUsername(username);
		String proposedEmail = username + "@digitaldividedata.com";
		supervisor.setEmail(ensureUniqueEmail(proposedEmail, username));
		supervisor.setPassword(bCryptPasswordEncoder.encode("12345"));
		supervisor.setRoles(new HashSet<>(List.of(getOrCreateRole("ROLE_SUPERVISOR"))));
		return supervisorRepository.save(supervisor);
	}

	private Role getOrCreateRole(String roleName) {
		Role role = roleRepository.findByName(roleName);
		if (role == null) {
			role = new Role();
			role.setName(roleName);
			role = roleRepository.save(role);
		}
		return role;
	}
	
	private String ensureUniqueEmail(String proposedEmail, String staffId) {
	    if (!userRepository.existsByEmail(proposedEmail)) {
	        return proposedEmail;
	    }
	    System.out.println("[TestDataSeeder] Duplicate email '" + proposedEmail
	            + "' — appending staffId to make it unique for staffId " + staffId);
	    int atIndex = proposedEmail.indexOf('@');
	    if (atIndex == -1) {
	        return proposedEmail + "." + staffId;
	    }
	    return proposedEmail.substring(0, atIndex) + "+" + staffId + proposedEmail.substring(atIndex);
	}

	private String generateUsernameFromName(String fullName) {
		String base = fullName.toLowerCase().replaceAll("[^a-z\\s]", "").trim().replaceAll("\\s+", ".");
		if (base.isBlank()) {
			base = "supervisor" + random.nextInt(10000);
		}
		String candidate = base;
		int suffix = 1;
		while (supervisorRepository.findByUsername(candidate) != null
				|| employeeRepository.findByUsername(candidate) != null) {
			candidate = base + suffix++;
		}
		return candidate;
	}

	private String generateUniqueClientCode() {
		String code;
		do {
			code = randomAlphaNumeric(8);
		} while (clientRepository.findByClientCode(code).isPresent());
		return code;
	}

	private String generateUniqueProjectCode() {
		String code;
		do {
			code = randomAlphaNumeric(8);
		} while (projectRepository.findByProjectCode(code).isPresent());
		return code;
	}

	private String randomAlphaNumeric(int length) {
		String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < length; i++) {
			sb.append(chars.charAt(random.nextInt(chars.length())));
		}
		return sb.toString();
	}
}
