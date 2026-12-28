package ddd.wave.controller;

import ddd.wave.config.FormErrors;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.bind.ClientForm;
import ddd.wave.bind.ProjectCloneForm;
import ddd.wave.bind.ProjectForm;
import ddd.wave.bind.ProjectManagerForm;
import ddd.wave.bind.SolutionsManagerForm;
import ddd.wave.bind.SubtaskForm;
import ddd.wave.bind.SupervisorForm;
import ddd.wave.bind.TaskForm;
import ddd.wave.bind.SubtaskRow;
import ddd.wave.entity.Client;
import ddd.wave.entity.Employee;
import ddd.wave.entity.Productivity;
import ddd.wave.entity.Project;
import ddd.wave.entity.ProjectManager;
import ddd.wave.entity.Role;
import ddd.wave.entity.SolutionsManager;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.SubtaskNameOption;
import ddd.wave.entity.Supervisor;
import ddd.wave.entity.TargetLevel;
import ddd.wave.entity.Task;
import ddd.wave.entity.TaskNameOption;
import ddd.wave.repo.ClientRepository;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.ProductivityRepository;
import ddd.wave.repo.ProjectManagerRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.RoleRepository;
import ddd.wave.repo.SolutionsManagerRepository;
import ddd.wave.repo.SubtaskNameOptionRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.SupervisorRepository;
import ddd.wave.repo.TargetLevelRepository;
import ddd.wave.repo.TaskNameOptionRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.repo.UserRepository;
import ddd.wave.service.ProjectBatchUploadService;
import ddd.wave.service.ProjectCloneService;
import ddd.wave.util.BatchUploadResult;
import ddd.wave.util.Office;
import ddd.wave.util.ServiceLine;
import ddd.wave.util.SubTaskStatus;
import ddd.wave.util.UnitType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;

@Controller
public class AdminController {

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.AccountEmails accounts;


	@Autowired
	private ddd.wave.service.PeopleOffices peopleOffices;

	@Autowired
	private ddd.wave.service.ApprovalService approvalService;

	@Autowired
	private ddd.wave.service.WorkRights rights;

	@Autowired
	private ddd.wave.service.Inbox inbox;


	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.SubtaskTeam subtaskTeam;

	@Autowired
	UserRepository userRepository;

	@Autowired
	RoleRepository roleRepository;

	@Autowired
	ClientRepository clientRepository;

	@Autowired
	ProjectRepository projectRepository;

	@Autowired
	ddd.wave.repo.ProjectAssignmentRepository projectAssignmentRepository;

	@Autowired
	TaskRepository taskRepository;

	@Autowired
	SubtaskRepository subtaskRepository;

	@Autowired
	SupervisorRepository supervisorRepository;

	@Autowired
	EmployeeRepository employeeRepository;

	@Autowired
	BCryptPasswordEncoder bCryptPasswordEncoder;

	@Autowired
	ProjectManagerRepository projectManagerRepository;

	@Value("${app.users.start.password}")
	private String startPassword;

	@Value("${default.project.manager.fullname}")
	private String defaultPmFullname;

	@Value("${default.project.manager.username}")
	private String defaultPmUsername;

	@Value("${default.project.manager.email}")
	private String defaultPmEmail;

	@Value("${default.project.manager.startpassword}")
	private String defaultPmStartPassword;

	@Value("${default.supervisor.fullname}")
	private String defaultSupervisorFullname;

	@Value("${default.supervisor.username}")
	private String defaultSupervisorUsername;

	@Value("${default.supervisor.email}")
	private String defaultSupervisorEmail;

	@Value("${default.supervisor.startpassword}")
	private String defaultSupervisorStartPassword;

	@Value("${default.task.name}")
	private String defaultTaskName;

	@Value("#{'${wave.default.subtaskNames}'.split(',')}")
	private List<String> defaultSubtaskNames;

	@Autowired
	ProductivityRepository productivityRepository;

	@PersistenceContext
	private EntityManager entityManager;

	@Autowired
	private SolutionsManagerRepository solutionsManagerRepository;

	@Autowired
	private ProjectBatchUploadService batchService;


	@Autowired
	private ProjectCloneService projectCloneService;

	@Autowired
	private TargetLevelRepository targetLevelRepository;
	
	@Autowired
	private TaskNameOptionRepository taskNameOptionRepository;

	@Autowired
	private SubtaskNameOptionRepository subtaskNameOptionRepository;

	@Autowired
	private ddd.wave.controller.service.DashboardStats dashboardStats;

	@Autowired
	private ddd.wave.service.TeamDashboard teamDashboard;

	@GetMapping("/admin/panel")
	public String adminPanel(org.springframework.security.core.Authentication auth,
			@org.springframework.web.bind.annotation.ModelAttribute("dashFilter") ddd.wave.service.TeamDashboard.Filter filter, Model model) {
		dashboardStats.addTo(model);
		model.addAttribute("team", teamDashboard.build(auth, filter));
		model.addAttribute("dashEmbedded", true);

		return "admin-panel";
	}

	@Autowired
	private ddd.wave.service.DataSourceService dataSources;

	@GetMapping("/admin/view-clients")
	public String viewClients(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, Model model) {
		dataSources.refreshSoon();

		Page<Client> clients = clientRepository.findByArchivedFalse(PageRequest.of(page, Math.min(size, 5000), org.springframework.data.domain.Sort.by("id")));
		model.addAttribute("clients", clients);
		model.addAttribute("archivedView", false);
		addClientCounts(model);
		return "admin-view-clients";
	}

	/** Clients are no longer typed in: they come from the client list. */
	@GetMapping("/admin/add-client")
	public String adminAddClient() {
		if (!rights.mayOrganise()) return refuse(NOT_ORGANISER);
		return isAdminUser() ? "redirect:/admin/data-sources"
				: FormErrors.to("/admin/add-task", "Clients come from the client list. Ask an admin to update the list if one is missing.");
	}

	/** Changes an existing client only. */
	@PostMapping("/admin/add-client")
	public String addClient(@ModelAttribute ClientForm clientForm) {
		if (!isAdminUser()) return FormErrors.back("Only admins can change existing clients.");
		Client client = clientForm.toClient();
		if (client.getId() == null) {
			return FormErrors.back("New clients come from the client list. Add it to the sheet, then update the list in WAVE.");
		}
		Client existing = clientRepository.findById(client.getId()).orElseThrow();
		// An unchanged box changes nothing; otherwise a number typed in front becomes the client's number.
		String typed = clientForm.getClientName() == null ? "" : clientForm.getClientName().trim();
		if (typed.isEmpty()) return FormErrors.back("clientName", "Enter the client name.");
		if (!typed.equals(existing.getClientName())) {
			String[] parts = ddd.wave.util.Numbered.split(typed);
			if (!parts[0].isEmpty() && clientRepository.findAll().stream()
					.anyMatch(c -> !c.getId().equals(existing.getId()) && parts[0].equalsIgnoreCase(c.getClientCode()))) {
				return FormErrors.back("clientName", "Client number " + parts[0] + " already exists.");
			}
			if (!parts[0].isEmpty()) existing.setClientCode(parts[0]);
			existing.setClientName(parts[1]);
		}
		clientRepository.save(existing);
		return "redirect:/admin/view-clients";
	}

	/** Listed clients for the project form; everything not archived until a list has been loaded once. */
	private List<Client> selectableClients(Long keepId) {
		boolean strict = clientRepository.existsByListedTrue();
		return clientRepository.findAll().stream()
				.filter(c -> (!c.isArchived() && (!strict || c.isListed())) || c.getId().equals(keepId))
				.sorted(java.util.Comparator.comparing(Client::getClientName, String.CASE_INSENSITIVE_ORDER))
				.toList();
	}

	@GetMapping("/admin/edit-client/{clientId}")
	public String editClient(@PathVariable Long clientId, Model model) {

		Optional<Client> clientOp = clientRepository.findById(clientId);

		if (clientOp.isEmpty()) {

			model.addAttribute("message", "Could not find that client");
			return "error";
		}

		Client client = clientOp.get();
		ClientForm clientForm = client.toClientForm();

		model.addAttribute("clientForm", clientForm);
		model.addAttribute("edit", true);
		return "admin-add-client";
	}

	@GetMapping("/admin/search-clients")
	public String searchClients(@RequestParam(required = false) String name) {
		return backToList("/admin/view-clients", name);
	}

	@Transactional
	@GetMapping("/admin/delete-client/{clientId}")
	public String deleteClient(@PathVariable Long clientId, Model model) {
		Client client = clientRepository.findById(clientId)
				.orElseThrow(() -> new IllegalArgumentException("Client not found"));

		if (client.getProjects().stream().anyMatch(this::sharesWork)) {
			return FormErrors.back(client.getClientName() + " was not deleted: some of its projects share tasks, so "
					+ "deleting would remove subtasks and time logs used elsewhere. Archive the client instead.");
		}

		// 1) For each project under this client, cascade‐delete exactly as you do in
		// deleteProject(...)
		for (Project project : new HashSet<>(client.getProjects())) {
			cascadeDeleteProject(project);
		}

		// 2) Now that nothing points to them, delete the client itself
		client.getProjects().clear();
		clientRepository.delete(client);

		// model.addAttribute("message", "Client and all its projects, tasks, subtasks
		// (and logs) have been removed");
		model.addAttribute("message", "Client and all its projects, tasks and subtasks have been removed");
		return "success";
	}

	// Move your delete‐project logic into a reusable helper:
	/** True when a task of this project (other than the common down-time task) also belongs to another project. */
	private boolean sharesWork(Project project) {
		return project.getTasks().stream().anyMatch(t -> !isCommonName(t) && t.getProjects().size() > 1);
	}

	/** The downtime tasks every project carries: the configured default, and live's "Company/Project Downtime". */
	private boolean isCommonName(Task t) {
		return t.getTaskName() != null && (t.getTaskName().equals(defaultTaskName)
				|| ddd.wave.config.CompanyActivity.isSharedDowntimeTask(t.getTaskName()));
	}

	/** A downtime task shared with other projects: deleting a project must never delete it (or its logs). */
	private boolean isCommonTask(Task t) {
		return isCommonName(t) && t.getProjects().size() > 1;
	}

	private void cascadeDeleteProject(Project project) {
		// Eager‐load everything so Hibernate doesn’t re‐attach on flush
		project.getTasks().forEach(t -> {
			t.getManagers().size();
			t.getProjects().size();
			t.getSubtasks().forEach(s -> {
				s.getSupervisors().size();
				s.getEmployees().size();
				s.getTasks().size();
			});
		});

		// 1) Delete all subtasks → employees/supervisors/productivities
		for (Task task : new HashSet<>(project.getTasks())) {
			if (isCommonTask(task)) { // company-wide downtime belongs to every project: only unlink this one
				task.getProjects().remove(project);
				project.getTasks().remove(task);
				entityManager.merge(task);
				continue;
			}
			for (Subtask sub : new HashSet<>(task.getSubtasks())) {
				// unlink employees
				for (Employee e : new HashSet<>(sub.getEmployees())) {
					e.getSubtasks().remove(sub);
					entityManager.merge(e);
				}
				sub.getEmployees().clear();

				// unlink supervisors
				for (Supervisor s : new HashSet<>(sub.getSupervisors())) {
					s.getSubtasks().remove(sub);
					entityManager.merge(s);
				}
				sub.getSupervisors().clear();

				// unlink from THIS task
				sub.getTasks().remove(task);
				entityManager.merge(sub);

				task.getSubtasks().remove(sub);
				entityManager.merge(task);

				// delete productivity logs
				productivityRepository.deleteBySubtaskId(sub.getId());

				// if it has no other tasks, delete it
				if (sub.getTasks().isEmpty()) {
					entityManager.remove(entityManager.contains(sub) ? sub : entityManager.merge(sub));
				}
			}

			// 2) unlink task ←→ managers
			for (ProjectManager pm : new HashSet<>(task.getManagers())) {
				pm.getTasks().remove(task);
				entityManager.merge(pm);
			}
			task.getManagers().clear();

			// 3) unlink task ←→ projects
			for (Project p2 : new HashSet<>(task.getProjects())) {
				p2.getTasks().remove(task);
				entityManager.merge(p2);
			}
			task.getProjects().clear();

			entityManager.merge(task);
			// finally delete the task
			entityManager.remove(entityManager.contains(task) ? task : entityManager.merge(task));
		}

		// 4) delete the project itself
		project.getTasks().clear();
		entityManager.merge(project);
		entityManager.remove(entityManager.contains(project) ? project : entityManager.merge(project));
	}
	@GetMapping("/admin/archive-client/{clientId}")
	public String archiveClient(@PathVariable Long clientId, Model model) {

		Optional<Client> clientOp = clientRepository.findById(clientId);

		if (clientOp.isEmpty()) {
			model.addAttribute("message", "Could not find that client");
			return "error";
		}

		Client client = clientOp.get();
		client.setArchived(true);
		clientRepository.save(client);

		model.addAttribute("message", "Client archived successfully");
		return "success";
	}

	@GetMapping("/admin/unarchive-client/{clientId}")
	public String unarchiveClient(@PathVariable Long clientId, Model model) {

		Optional<Client> clientOp = clientRepository.findById(clientId);

		if (clientOp.isEmpty()) {
			model.addAttribute("message", "Could not find that client");
			return "error";
		}

		Client client = clientOp.get();
		client.setArchived(false);
		clientRepository.save(client);

		model.addAttribute("message", "Client restored successfully");
		return "success";
	}

	@GetMapping("/admin/view-archived-clients")
	public String viewArchivedClients(@RequestParam(defaultValue = "0") int page, Model model) {

		Page<Client> clients = clientRepository.findByArchivedTrue(PageRequest.of(page, 10));
		model.addAttribute("clients", clients);
		model.addAttribute("archivedView", true);
		addClientCounts(model);
		return "admin-view-clients";
	}

	private void addClientCounts(Model model) {
		model.addAttribute("activeCount", clientRepository.findByArchivedFalse(PageRequest.of(0, 1)).getTotalElements());
		model.addAttribute("archivedCount", clientRepository.findByArchivedTrue(PageRequest.of(0, 1)).getTotalElements());
	}

	/** "active" (approved or older work), "pending", "declined" or "withdrawn". */
	private static String approvalGroup(String approval) {
		if (approval == null || "APPROVED".equals(approval)) return "active";
		return approval.toLowerCase(java.util.Locale.ROOT);
	}

	/** Keeps the rows of the chosen approval group (active by default) and gives the slicer its counts. */
	private <T> Page<T> sliced(List<T> all, java.util.function.Function<T, String> approval, String show, int page, int size,
			String base, Model model) {
		String pick = show == null || !List.of("active", "pending", "declined", "withdrawn").contains(show) ? "active" : show;
		java.util.Map<String, Long> counts = new java.util.LinkedHashMap<>();
		for (String g : List.of("active", "pending", "declined", "withdrawn")) counts.put(g, 0L);
		List<T> keep = new ArrayList<>();
		for (T t : all) {
			String g = approvalGroup(approval.apply(t));
			counts.merge(g, 1L, Long::sum);
			if (g.equals(pick)) keep.add(t);
		}
		model.addAttribute("slicer", counts);
		model.addAttribute("slicerShow", pick);
		model.addAttribute("slicerBase", base);
		int sz = Math.max(1, Math.min(size, 5000));
		int from = Math.min(page * sz, keep.size());
		return new org.springframework.data.domain.PageImpl<>(keep.subList(from, Math.min(from + sz, keep.size())),
				PageRequest.of(page, sz), keep.size());
	}

	@GetMapping("/admin/view-all-projects")
	public String viewAllProjects(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, @RequestParam(required = false) String show,
			Model model) {
		dataSources.refreshSoon();

		// Declined and withdrawn projects are archived, so they are looked up among all projects.
		List<Project> pool = projectRepository.findAll(org.springframework.data.domain.Sort.by("id")).stream()
				.filter(p -> !p.isArchived() || (p.getApproval() != null && !"APPROVED".equals(p.getApproval()) && !"PENDING".equals(p.getApproval())))
				.toList();
		Page<Project> projects = sliced(pool, Project::getApproval, show, page, size, "/admin/view-all-projects", model);

		model.addAttribute("projects", projects);
		model.addAttribute("offices", Office.values());
		model.addAttribute("archivedView", false);
		addProjectCounts(model);
		return "admin-view-all-projects";
	}

	@GetMapping("/admin/view-projects/{clientId}")
	public String viewProjects(@PathVariable Long clientId, @RequestParam(defaultValue = "0") int page, Model model) {

		Optional<Client> clientOp = clientRepository.findById(clientId);
		Client client = null;

		if (clientOp.isEmpty()) {
			model.addAttribute("message", "client with the provided search id not found");
			return "error";
		}

		client = clientOp.get();

		Pageable pageable = PageRequest.of(page, 10);
		Page<Project> projects = projectRepository.findByClientIdAndArchivedFalse(clientId, pageable);

		model.addAttribute("client", client);
		model.addAttribute("offices", Office.values());
		model.addAttribute("projects", projects);
		model.addAttribute("archivedView", false);

		return "admin-view-projects";
	}

	@GetMapping("/admin/search-projects/{clientId}")
	public String searchProjects(@PathVariable Long clientId, @RequestParam(required = false) String term) {
		return backToList("/admin/view-projects/" + clientId, term);
	}

	@GetMapping("/admin/search-all-projects")
	public String searchAllProjects(@RequestParam(required = false) String term) {
		return backToList("/admin/view-all-projects", term);
	}

	/** Managers and supervisors may create new work (it waits for approval), but not change existing work. */
	private boolean isAdminUser() {
		return rights.isAdmin();
	}

	private static final String ONLY_ADMINS_EDIT = "Only admins can change approved projects, tasks and subtasks. You can change your own while they wait for approval.";
	private static final String NOT_ORGANISER = "Only admins, project managers and office supervisors can create clients, projects, tasks and subtasks.";

	/** Admins always; managers and office supervisors only while the item still waits for approval. */
	private boolean mayEdit(String kind, Long id) {
		if (isAdminUser()) return true;
		if (!rights.mayOrganise() || id == null) return false;
		String state = switch (kind) {
		case "PROJECT" -> projectRepository.findById(id).map(Project::getApproval).orElse(null);
		case "TASK" -> taskRepository.findById(id).map(Task::getApproval).orElse(null);
		case "SUBTASK" -> subtaskRepository.findById(id).map(Subtask::getApproval).orElse(null);
		default -> null;
		};
		return "PENDING".equals(state);
	}

	private String refuse(String message) {
		return FormErrors.to(isAdminUser() || rights.mayOrganise() ? "/approvals?show=all" : "/dashboard", message);
	}

	@GetMapping("/admin/add-project")
	public String showAddProjectForm(Model model, java.security.Principal principal) {
		if (!rights.mayOrganise()) return refuse(NOT_ORGANISER);
		List<Client> clients = selectableClients(null);

		if (clients.isEmpty()) {

			return FormErrors.to("/admin/data-sources", "Load the client list first, because every project belongs to a client");
		}
		model.addAttribute("clients", clients);
		model.addAttribute("offices", Office.values());
		model.addAttribute("serviceLines", ServiceLine.values());
		model.addAttribute("projectForm", new ProjectForm());
		model.addAttribute("subTaskStatuses", SubTaskStatus.values());
		model.addAttribute("approverOptions", approvalService.eligibleApprovers().stream().filter(u -> principal == null || !u.getUsername().equals(principal.getName())).map(u -> java.util.Map.of("id", u.getId(),
				"label", u.getFullName() + " (" + (u instanceof ddd.wave.entity.SuperAdmin ? "Super admin" : u instanceof ddd.wave.entity.ProjectManager ? "Project manager"
						: u instanceof ddd.wave.entity.SolutionsManager ? "Solutions manager" : "Admin")
						+ (u.getOffice() == null ? "" : ", " + u.getOffice().name()) + ")")).toList());
		return "admin-add-project";
	}

	@PostMapping("/admin/add-project")
	@Transactional
	public String addProject(@ModelAttribute ProjectForm projectForm, Model model, java.security.Principal principal,
			org.springframework.web.servlet.mvc.support.RedirectAttributes ra) {
		boolean creating = projectForm.getId() == null;
		if (!rights.mayOrganise()) return refuse(NOT_ORGANISER);
		if (!creating && !mayEdit("PROJECT", projectForm.getId())) return FormErrors.back(ONLY_ADMINS_EDIT);

		if (projectForm.getClientId() == null) {
			return FormErrors.back("Select the client this project belongs to");
		}
		String description = projectForm.getDescription() == null ? "" : projectForm.getDescription().trim();
		if (description.length() > 1000) {
			return FormErrors.back("Keep the description under 1000 characters");
		}

		Optional<Client> clientOp = clientRepository.findById(projectForm.getClientId());
		if (clientOp.isEmpty()) {
			return FormErrors.back("Client not found");
		}

		Client client = clientOp.get();
		Long currentClientId = creating ? null
				: projectRepository.findById(projectForm.getId()).map(p -> p.getClient().getId()).orElse(null);
		if (selectableClients(currentClientId).stream().noneMatch(c -> c.getId().equals(client.getId()))) {
			return FormErrors.back("clientId", "Choose a client from the client list");
		}

		String typed = projectForm.getProjectName() == null ? "" : projectForm.getProjectName().trim();
		if (typed.isEmpty()) return FormErrors.back("projectName", "Enter the project name.");
		Project project = creating ? new Project() : projectRepository.findById(projectForm.getId())
				.orElseThrow(() -> new IllegalArgumentException("Project not found"));
		// An unchanged box changes nothing; otherwise a number typed in front becomes the project number.
		if (creating || !typed.equals(project.getProjectName())) {
			String[] parts = ddd.wave.util.Numbered.split(typed);
			String code = !parts[0].isEmpty() ? parts[0] : creating ? "P-" + Long.toHexString(System.nanoTime()) : project.getProjectCode();
			Long self = project.getId();
			if (projectRepository.findByProjectCode(code).filter(o -> !o.getId().equals(self)).isPresent()) {
				return FormErrors.back("projectName", "Project number " + code + " already exists.");
			}
			project.setProjectCode(code);
			project.setProjectName(parts[1]);
		}

		project.setDescription(description.isEmpty() ? null : description);
		project.setOffice(Office.valueOf(projectForm.getOffice()));
		project.setServiceLine(ServiceLine.valueOf(projectForm.getServiceLine()));
		project.setSubTaskStatus(projectForm.getSubTaskStatus());
		if ("PENDING".equals(project.getApproval())) project.setSubTaskStatus(SubTaskStatus.CLOSED); // opens on approval
		project.setClient(client);

		// Find or create the Project Down Time task
		Task task = taskRepository.findByTaskName(defaultTaskName).orElseGet(() -> {
			Task newTask = new Task();
			newTask.setTaskName(defaultTaskName);
			return taskRepository.save(newTask);
		});

		// Safely link the project to the task (only once)
		if (!project.getTasks().contains(task)) {
			project.getTasks().add(task);
		}

		// Save the project once
		projectRepository.save(project);

		// Find or create default Project Manager
		ProjectManager manager = projectManagerRepository.findByUsername(defaultPmUsername).orElseGet(() -> {
			ProjectManager pm = new ProjectManager();
			pm.setFullName(defaultPmFullname);
			pm.setEmail(defaultPmEmail);
			pm.setUsername(defaultPmUsername);
			pm.setPassword(bCryptPasswordEncoder.encode(defaultPmStartPassword));

			Role pmRole = roleRepository.findByName("ROLE_MANAGER");
			if (pmRole == null) {
				pmRole = new Role();
				pmRole.setName("ROLE_MANAGER");
				roleRepository.save(pmRole);
			}
			pm.setRoles(new HashSet<>(List.of(pmRole)));
			return projectManagerRepository.save(pm);
		});

		if (manager.getTasks() == null) {
			manager.setTasks(new HashSet<>());
		}
		if (!manager.getTasks().contains(task)) {
			manager.getTasks().add(task);
		}

		if (task.getManagers() == null) {
			task.setManagers(new HashSet<>());
		}
		if (!task.getManagers().contains(manager)) {
			task.getManagers().add(manager);
		}

		// Save manager only (don’t resave task separately for join table)
		projectManagerRepository.save(manager);

		Role supervisorRole = roleRepository.findByName("ROLE_SUPERVISOR");
		if (supervisorRole == null) {
			supervisorRole = new Role();
			supervisorRole.setName("ROLE_SUPERVISOR");
			roleRepository.save(supervisorRole);
		}

		Supervisor defaultSupervisor = supervisorRepository.findByUsername(defaultSupervisorUsername);
		if (defaultSupervisor == null) {
			Supervisor sup = new Supervisor();
			sup.setFullName(defaultSupervisorFullname);
			sup.setEmail(defaultSupervisorEmail);
			sup.setUsername(defaultSupervisorUsername);
			sup.setPassword(bCryptPasswordEncoder.encode(defaultSupervisorStartPassword));
			sup.setRoles(new HashSet<>(List.of(supervisorRole)));
			defaultSupervisor = supervisorRepository.save(sup);
		}

		for (String subtaskName : defaultSubtaskNames) {
			Subtask subtask = subtaskRepository.findBySubtaskName(subtaskName);
			if (subtask == null) {
				subtask = new Subtask();
				subtask.setSubtaskName(subtaskName);
				subtask.setUnitType(UnitType.HOURS);
				subtask.setSubTaskStatus(SubTaskStatus.OPEN);
				subtask.setTargetProductivity(60);
				subtask.setUpperBoundProductivity(61);
				subtask.setTargetLevel("Not Managed");
				subtask = subtaskRepository.save(subtask);
			}

			// Link subtask to the Project Down Time task if not already linked
			if (!task.getSubtasks().contains(subtask)) {
				task.getSubtasks().add(subtask);
			}

			if (!subtask.getTasks().contains(task)) {
				subtask.getTasks().add(task);
			}

			// Link subtask to default supervisor if not already linked
			if (!subtask.getSupervisors().contains(defaultSupervisor)) {
				subtask.getSupervisors().add(defaultSupervisor);
			}

			if (!defaultSupervisor.getSubtasks().contains(subtask)) {
				defaultSupervisor.getSubtasks().add(subtask);
			}

			subtaskRepository.save(subtask);
		}

		supervisorRepository.save(defaultSupervisor);
		taskRepository.save(task);

		if (creating) {
			var r = approvalService.submitProject(project, principal.getName(), projectForm.getApproverId());
			if (r.pending()) ra.addFlashAttribute("waveNotice", r.message());
		}
		if (!isAdminUser()) return "redirect:/approvals?show=all";
		return "redirect:/admin/view-projects/" + client.getId();
	}

	@GetMapping("/admin/edit-project/{projectId}")
	public String editProject(@PathVariable Long projectId, Model model) {
		if (!mayEdit("PROJECT", projectId)) return refuse(ONLY_ADMINS_EDIT);

		Optional<Project> projectOp = projectRepository.findById(projectId);

		if (projectOp.isEmpty()) {

			model.addAttribute("message", "Could not find that project");
			return "error";
		}

		Project project = projectOp.get();
		ProjectForm projectForm = project.toProjectForm();

		List<Client> clients = selectableClients(project.getClient().getId());

		model.addAttribute("clients", clients);
		model.addAttribute("edit", true);
		model.addAttribute("projectForm", projectForm);
		model.addAttribute("offices", Office.values());
		model.addAttribute("serviceLines", ServiceLine.values());
		model.addAttribute("subTaskStatuses", SubTaskStatus.values());
		return "admin-add-project";
	}

	@Transactional
	@GetMapping("/admin/delete-project/{projectId}")
	public String deleteProject(@PathVariable Long projectId, Model model) {

		Optional<Project> projectOp = projectRepository.findById(projectId);

		if (projectOp.isEmpty()) {

			model.addAttribute("message", "Project not found");
			return "error";
		}

		Project project = projectOp.get();

		if (sharesWork(project)) {
			return FormErrors.back(project.getProjectName() + " was not deleted: its tasks are shared with other projects, "
					+ "so deleting it would remove their subtasks and time logs too. Archive it instead.");
		}

		// Eagerly load all collections without detaching
		for (Task task : project.getTasks()) {
			task.getManagers().size();
			task.getProjects().size();
			for (Subtask sub : task.getSubtasks()) {
				sub.getSupervisors().size();
				sub.getEmployees().size();
				sub.getTasks().size();
				for (Supervisor sup : sub.getSupervisors()) {
					sup.getSubtasks().size();
				}
			}
		}
		for (Task task : project.getTasks()) {
			for (ProjectManager pm : task.getManagers()) {
				pm.getTasks().size();
			}
		}

		// START DELETION
		for (Task task : new HashSet<>(project.getTasks())) {
			if (isCommonTask(task)) { // company-wide downtime belongs to every project: only unlink this one
				task.getProjects().remove(project);
				project.getTasks().remove(task);
				taskRepository.save(task);
				continue;
			}

			for (Subtask sub : new HashSet<>(task.getSubtasks())) {

				// Remove sub from employees
				for (Employee e : new HashSet<>(sub.getEmployees())) {
					e.getSubtasks().remove(sub);
					employeeRepository.save(e);
				}
				sub.getEmployees().clear();

				// Remove sub from supervisors
				for (Supervisor s : new HashSet<>(sub.getSupervisors())) {
					s.getSubtasks().remove(sub);
					supervisorRepository.save(s);
				}
				sub.getSupervisors().clear();

				// Remove sub from tasks
				sub.getTasks().remove(task);
				subtaskRepository.save(sub);

				task.getSubtasks().remove(sub);
				taskRepository.save(task);

				// Delete productivity records
				productivityRepository.deleteBySubtaskId(sub.getId());

				if (sub.getTasks().isEmpty()) {
					subtaskRepository.delete(sub);
				}
			}

			// Remove task from managers
			for (ProjectManager pm : new HashSet<>(task.getManagers())) {
				pm.getTasks().remove(task);
				projectManagerRepository.save(pm);
			}
			task.getManagers().clear();

			// Remove task from projects
			for (Project proj : new HashSet<>(task.getProjects())) {
				proj.getTasks().remove(task);
				projectRepository.save(proj);
			}
			task.getProjects().clear();

			taskRepository.save(task);
			taskRepository.delete(task);
		}

		// Remove tasks from the project
		project.getTasks().clear();
		projectRepository.save(project);
		projectRepository.delete(project);

		model.addAttribute("message", "The project was deleted along with its tasks & subtasks");
		return "success";
	}

	// ---- Enable / disable: switched-off work stays in the system but cannot be logged against ----

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.StatusHistory statusHistory;

	@PostMapping("/admin/project/{id}/enabled")
	@org.springframework.transaction.annotation.Transactional
	public String toggleProjectEnabled(@PathVariable Long id, jakarta.servlet.http.HttpServletRequest request,
			jakarta.servlet.http.HttpSession session, java.security.Principal who,
			@org.springframework.web.bind.annotation.RequestParam(required = false) String reason) {
		var found = projectRepository.findById(id);
		if (found.isPresent() && found.get().isEnabled() && !ddd.wave.service.StatusHistory.validReason(reason)) {
			session.setAttribute("waveNotice", "Say why you are disabling " + found.get().getProjectName() + " (at least 5 characters). It stays on record.");
			session.setAttribute("waveNoticeType", "error");
			return "redirect:" + backTo(request, "/admin/view-all-projects");
		}
		found.ifPresent(p -> {
			p.setEnabled(!p.isEnabled());
			projectRepository.save(p);
			statusHistory.record("PROJECT", p.getId(), p.getId(), p.getProjectName(), p.isEnabled(), who.getName(), reason);
			notice(session, p.getProjectName() + (p.isEnabled() ? " is enabled. People can log work on it again."
					: " is disabled. Nobody can log work on it until you enable it."));
		});
		return "redirect:" + backTo(request, "/admin/view-all-projects");
	}

	@PostMapping("/admin/task/{id}/enabled")
	@org.springframework.transaction.annotation.Transactional
	public String toggleTaskEnabled(@PathVariable Long id, jakarta.servlet.http.HttpServletRequest request,
			jakarta.servlet.http.HttpSession session, java.security.Principal who,
			@org.springframework.web.bind.annotation.RequestParam(required = false) String reason) {
		var found = taskRepository.findById(id);
		if (found.isPresent() && found.get().isEnabled() && !ddd.wave.service.StatusHistory.validReason(reason)) {
			session.setAttribute("waveNotice", "Say why you are disabling " + found.get().getTaskName() + " (at least 5 characters). It stays on record.");
			session.setAttribute("waveNoticeType", "error");
			return "redirect:" + backTo(request, "/admin/view-all-tasks");
		}
		found.ifPresent(t -> {
			t.setEnabled(!t.isEnabled());
			taskRepository.save(t);
			Long pid = t.getProjects().stream().map(ddd.wave.entity.Project::getId).findFirst().orElse(null);
			statusHistory.record("TASK", t.getId(), pid, t.getTaskName(), t.isEnabled(), who.getName(), reason);
			notice(session, t.getTaskName() + (t.isEnabled() ? " is enabled. People can log work on it again."
					: " is disabled. Nobody can log work on it until you enable it."));
		});
		return "redirect:" + backTo(request, "/admin/view-all-tasks");
	}

	@PostMapping("/admin/subtask/{id}/enabled")
	@org.springframework.transaction.annotation.Transactional
	public String toggleSubtaskEnabled(@PathVariable Long id, jakarta.servlet.http.HttpServletRequest request,
			jakarta.servlet.http.HttpSession session, java.security.Principal who,
			@org.springframework.web.bind.annotation.RequestParam(required = false) String reason) {
		var found = subtaskRepository.findById(id);
		if (found.isPresent() && found.get().isEnabled() && !ddd.wave.service.StatusHistory.validReason(reason)) {
			session.setAttribute("waveNotice", "Say why you are disabling " + found.get().getSubtaskName() + " (at least 5 characters). It stays on record.");
			session.setAttribute("waveNoticeType", "error");
			return "redirect:" + backTo(request, "/admin/view-all-subtasks");
		}
		found.ifPresent(st -> {
			st.setEnabled(!st.isEnabled());
			subtaskRepository.save(st);
			Long pid = st.getTasks().stream().flatMap(x -> x.getProjects().stream()).map(ddd.wave.entity.Project::getId)
					.findFirst().orElse(null);
			statusHistory.record("SUBTASK", st.getId(), pid, st.getSubtaskName(), st.isEnabled(), who.getName(), reason);
			notice(session, st.getSubtaskName() + (st.isEnabled() ? " is enabled. People can log work on it again."
					: " is disabled. Nobody can log work on it until you enable it."));
		});
		return "redirect:" + backTo(request, "/admin/view-all-subtasks");
	}

	private static void notice(jakarta.servlet.http.HttpSession session, String message) {
		session.setAttribute("waveNotice", message.trim());
		session.setAttribute("waveNoticeType", "success");
	}

	/** Back to the page the button was on (same site, admin pages only), else the given list. */
	private static String backTo(jakarta.servlet.http.HttpServletRequest request, String fallback) {
		String ref = request.getHeader("Referer");
		if (ref != null) {
			try {
				java.net.URI u = java.net.URI.create(ref);
				if (u.getPath() != null && u.getPath().startsWith("/admin/")
						&& (u.getHost() == null || u.getHost().equalsIgnoreCase(request.getServerName())))
					return u.getPath() + (u.getRawQuery() == null ? "" : "?" + u.getRawQuery());
			} catch (IllegalArgumentException ignored) {
			}
		}
		return fallback;
	}

	@GetMapping("/admin/archive-project/{projectId}")
	public String archiveProject(@PathVariable Long projectId, Model model) {

		Optional<Project> projectOp = projectRepository.findById(projectId);

		if (projectOp.isEmpty()) {
			model.addAttribute("message", "Could not find that project");
			return "error";
		}

		Project project = projectOp.get();
		project.setArchived(true);
		projectRepository.save(project);

		model.addAttribute("message", "Project archived successfully");
		return "success";
	}

	@GetMapping("/admin/unarchive-project/{projectId}")
	public String unarchiveProject(@PathVariable Long projectId, Model model) {

		Optional<Project> projectOp = projectRepository.findById(projectId);

		if (projectOp.isEmpty()) {
			model.addAttribute("message", "Could not find that project");
			return "error";
		}

		Project project = projectOp.get();
		project.setArchived(false);
		projectRepository.save(project);

		model.addAttribute("message", "Project restored successfully");
		return "success";
	}

	@GetMapping("/admin/view-archived-projects")
	public String viewArchivedProjects(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Model model) {

		Pageable pageable = PageRequest.of(page, Math.min(size, 5000), org.springframework.data.domain.Sort.by("id"));
		Page<Project> projects = projectRepository.findByArchivedTrue(pageable);

		model.addAttribute("projects", projects);
		model.addAttribute("offices", Office.values());
		model.addAttribute("archivedView", true);
		addProjectCounts(model);
		return "admin-view-all-projects";
	}

	private void addProjectCounts(Model model) {
		model.addAttribute("activeCount", projectRepository.findByArchivedFalse(PageRequest.of(0, 1)).getTotalElements());
		model.addAttribute("archivedCount", projectRepository.findByArchivedTrue(PageRequest.of(0, 1)).getTotalElements());
	}
	
	@GetMapping("/admin/view-subtasks/{taskId}")
	public String viewSubtasks(@PathVariable Long taskId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, @RequestParam(required = false) String show, Model model) {

		Task task = taskRepository.findById(taskId).orElseThrow(() -> new IllegalArgumentException("Invalid task ID"));

		Page<Subtask> subtasks = sliced(subtaskRepository.findByTasks_Id(taskId, PageRequest.of(0, 5000, org.springframework.data.domain.Sort.by("id"))).getContent(),
				Subtask::getApproval, show, page, size, "/admin/view-subtasks/" + taskId, model);

		model.addAttribute("subtasks", subtasks);
		model.addAttribute("task", task);
		model.addAttribute("currentPage", page);
		model.addAttribute("totalPages", subtasks.getTotalPages());

		model.addAttribute("disabledNames", defaultSubtaskNames);

		return "admin-view-subtasks";
	}

	@GetMapping("/admin/view-all-subtasks")
	public String viewAllSubTasks(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Model model) {

		Pageable pageable = PageRequest.of(page, Math.min(size, 5000), org.springframework.data.domain.Sort.by("id"));
		Page<Subtask> subtasks = subtaskRepository.findAll(pageable);

		model.addAttribute("disabledNames", defaultSubtaskNames);
		model.addAttribute("subtasks", subtasks);
		return "admin-view-all-subtasks";
	}

	public record SubtaskChoice(Long id, Long taskId, String name, String label) {
	}

	/** Every subtask that can be set up, with where it sits now, for the subtask box on the setup form. */
	private List<SubtaskChoice> subtaskChoices() {
		List<SubtaskChoice> choices = new ArrayList<>();
		for (Subtask s : subtaskRepository.findAll()) {
			if (defaultSubtaskNames.contains(s.getSubtaskName())) continue; // built in, not editable
			s.getTasks().forEach(t -> t.getProjects().forEach(p -> choices.add(new SubtaskChoice(s.getId(), t.getId(),
					s.getSubtaskName(), s.getSubtaskName() + "  ·  " + p.getProjectName() + " > " + t.getTaskName()))));
		}
		choices.sort(java.util.Comparator.comparing(SubtaskChoice::label, String.CASE_INSENSITIVE_ORDER));
		return choices;
	}

	@GetMapping("/admin/add-subtask")
	public String adminAddSubtask(@RequestParam(required = false) Long taskId,
			@RequestParam(defaultValue = "false") boolean add, Model model) {
		if (!rights.mayOrganise()) return refuse(NOT_ORGANISER);
		SubtaskForm subtaskForm = new SubtaskForm();
		subtaskForm.setTaskId(taskId);
		model.addAttribute("subtaskForm", subtaskForm);

		List<Task> tasks = taskRepository.findAll(); // the downtime task too, so its list can be extended

		List<Supervisor> supervisorList = supervisorRepository.findByUsernameNot(defaultSupervisorUsername);

		if (tasks.isEmpty()) {
			return FormErrors.to("/admin/add-task", "You need first to add tasks before adding subtask, because subtasks are linked to tasks");
		}

		if (supervisorList.isEmpty()) {
			return FormErrors.to("/admin/add-supervisor", "You need first to add atleast one supervisor before adding subtask,because when creating a subtask a supervisor need to be attached");
		}

		List<SubtaskNameOption> subtaskNames = subtaskNameOptionRepository.findAllByOrderByNameAsc();
		model.addAttribute("subtaskNames", subtaskNames);
		model.addAttribute("existing", subtaskChoices());
		model.addAttribute("adding", add);
		if (taskId != null) taskRepository.findById(taskId).ifPresent(t -> {
			model.addAttribute("setupTask", t);
			model.addAttribute("setupProject", t.getProjects().stream().findFirst().orElse(null));
			model.addAttribute("setupSubtasks", subtaskRepository.findByTasks_Id(taskId).stream()
					.filter(x -> !"WITHDRAWN".equals(x.getApproval())).sorted((a, b) -> Long.compare(a.getId(), b.getId())).toList());
		});

		// A new subtask starts with the task's supervisors (those on its other subtasks and the project's supervisors);
		// more can be added. A task with none leaves the box empty, and saving requires one.
		java.util.Set<Long> usable = supervisorList.stream().filter(x -> !x.isArchived()).map(Supervisor::getId)
				.collect(java.util.stream.Collectors.toSet());
		java.util.Map<Long, java.util.LinkedHashSet<Long>> ofTask = new java.util.HashMap<>();
		jdbc.query("select ts.task_id, ss.supervisor_id from task_subtask ts join supervisor_subtask ss on ss.subtask_id = ts.subtask_id"
				+ " union select tp.task_id, pl.user_id from task_project tp join project_lead pl on pl.project_id = tp.project_id"
				+ " join task t on t.id = tp.task_id where pl.kind = 'SUPERVISOR' and t.task_name <> ?", rs -> {
					if (usable.contains(rs.getLong(2))) ofTask.computeIfAbsent(rs.getLong(1), k -> new java.util.LinkedHashSet<>()).add(rs.getLong(2));
				}, defaultTaskName);
		model.addAttribute("taskSupervisors", ofTask.entrySet().stream().collect(java.util.stream.Collectors.toMap(java.util.Map.Entry::getKey,
				e -> e.getValue().stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",")))));
		if (taskId != null && ofTask.containsKey(taskId)) subtaskForm.setSupervisorIds(new ArrayList<>(ofTask.get(taskId)));

		model.addAttribute("tasks", tasks);
		model.addAttribute("supervisors", supervisorList);
		model.addAttribute("unitTypes", UnitType.values());
		model.addAttribute("subTaskStatuses", SubTaskStatus.values());
		return "admin-add-subtask";
	}

//	@PostMapping("/admin/add-subtask")
//	public String addSubtask(@ModelAttribute SubtaskForm subtaskForm, Model model) {
//
//		Optional<Task> taskOpp = taskRepository.findById(subtaskForm.getTaskId());
//		Task task = null;
//		
//		if (taskOpp.isPresent() && subtaskForm.getId() == null) {
//			task = taskOpp.get();
//
//			List<Subtask> subtaskList = new ArrayList<>(task.getSubtasks());
//
//			for (Subtask subtask : subtaskList) {
//				if (subtask.getSubtaskName().equals(subtaskForm.getSubtaskName())) {
//					model.addAttribute("message", "Subtask named " + subtask.getSubtaskName()
//							+ " already exists in task " + task.getTaskName());
//					return "error";
//				}
//			}
//		}
//
//		if (subtaskForm.getTaskId() == null) {
//			model.addAttribute("message", "You must select at least one task.");
//			return "error";
//		}
//
//		if (subtaskForm.getSupervisorIds().isEmpty()) {
//			model.addAttribute("message", "You must at least select 1 supervisor for the subtask");
//			return "error";
//		}
//
//		if (subtaskForm.getUpperBoundProductivity() <= subtaskForm.getTargetProductivity()) {
//			model.addAttribute("message", "The upper bound must be greater than target productivity");
//			return "error";
//		}
//
//		task = taskOpp.get();
//		
////		Set<Supervisor> supervisors = new HashSet<>(supervisorRepository.findAllById(subtaskForm.getSupervisorIds()));
//
//		if (subtaskForm.getId() == null) {
//			// CREATE NEW SUBTASK
//
//			Subtask subtask = new Subtask();
//			subtask.setSubtaskName(subtaskForm.getSubtaskName());
//			subtask.setUnitType(subtaskForm.getUnitType());
//			subtask.setSubTaskStatus(subtaskForm.getSubTaskStatus());
//			subtask.setTargetProductivity(subtaskForm.getTargetProductivity());
//			subtask.setUpperBoundProductivity(subtaskForm.getUpperBoundProductivity());
//
//			// set both sides
//			subtask.getTasks().add(task);
//			task.getSubtasks().add(subtask);
//
//			subtask.getSupervisors().addAll(supervisors);
//
//			subtaskRepository.save(subtask);
//			taskRepository.saveAll(subtask.getTasks());
//
//			for (Supervisor supervisor : supervisors) {
//				supervisor.getSubtasks().add(subtask);
//				subtask.getSupervisors().add(supervisor);
//			}
//			supervisorRepository.saveAll(supervisors);
//
//		} else
//
//		{
//			// UPDATE EXISTING SUBTASK
//
//			Optional<Subtask> subTaskOp = subtaskRepository.findById(subtaskForm.getId());
//			Subtask subtask = subTaskOp.orElseThrow();
//
//			subtask.setSubtaskName(subtaskForm.getSubtaskName());
//			subtask.setUnitType(subtaskForm.getUnitType());
//			subtask.setSubTaskStatus(subtaskForm.getSubTaskStatus());
//			subtask.setTargetProductivity(subtaskForm.getTargetProductivity());
//			subtask.setUpperBoundProductivity(subtaskForm.getUpperBoundProductivity());
//
//			subtask.getTasks().add(task);
//			task.getSubtasks().add(subtask);
//
//			subtask.getSupervisors().addAll(supervisors);
//
//			subtaskRepository.save(subtask);
//			taskRepository.saveAll(subtask.getTasks());
//
//			for (Supervisor supervisor : supervisors) {
//				supervisor.getSubtasks().add(subtask);
//				subtask.getSupervisors().add(supervisor);
//			}
//			supervisorRepository.saveAll(supervisors);
//		}
//
//		model.addAttribute("message", "Operation successful");
//		return "success";
//	}

	@PostMapping("/admin/add-subtask")
	public String addSubtask(@ModelAttribute SubtaskForm subtaskForm, Model model, java.security.Principal principal,
			org.springframework.web.servlet.mvc.support.RedirectAttributes ra) {
		boolean creating = subtaskForm.getId() == null;
		if (!rights.mayOrganise()) return refuse(NOT_ORGANISER);
		if (!creating && !mayEdit("SUBTASK", subtaskForm.getId())) return FormErrors.back(ONLY_ADMINS_EDIT);

		// Validate task selection
		if (subtaskForm.getTaskId() == null) {
			return FormErrors.back("You must select at least one task.");
		}

		Optional<Task> taskOpp = taskRepository.findById(subtaskForm.getTaskId());
		if (taskOpp.isEmpty()) {
			return FormErrors.back("Selected task does not exist.");
		}

		Task task = taskOpp.get();

		// Validate supervisor list
		if (subtaskForm.getSupervisorIds().isEmpty()) {
			return FormErrors.back("You must at least select 1 supervisor for the subtask");
		}

		// A target is optional: not every project knows it when the subtask is created (it can be added later).
		if (!subtaskForm.isTargetsManaged()) {
			if (subtaskForm.getTargetProductivity() < 0 || subtaskForm.getUpperBoundProductivity() < 0)
				return FormErrors.back("targetProductivity", "Targets cannot be negative. Leave them empty if they are not known yet.");
			if (subtaskForm.getTargetProductivity() > 0 && subtaskForm.getUpperBoundProductivity() > 0
					&& subtaskForm.getUpperBoundProductivity() <= subtaskForm.getTargetProductivity())
				return FormErrors.back("upperBoundProductivity", "The upper bound must be higher than the target productivity.");
		}

		// Check for duplicates only when creating new subtask
		if (subtaskForm.getId() == null) {
			List<Subtask> subtaskList = new ArrayList<>(task.getSubtasks());
			for (Subtask existing : subtaskList) {
				if (existing.getSubtaskName().equalsIgnoreCase(subtaskForm.getSubtaskName())) {
					return FormErrors.back("Subtask named " + existing.getSubtaskName()
							+ " already exists in task " + task.getTaskName());
				}
			}
		}

		// A name typed straight into the form joins the name list for next time.
		String typed = subtaskForm.getSubtaskName() == null ? "" : subtaskForm.getSubtaskName().trim();
		if (typed.isEmpty()) {
			return FormErrors.back("subtaskName", "Choose a subtask name or type a new one.");
		}
		subtaskForm.setSubtaskName(typed);

		Set<Supervisor> supervisors = new HashSet<>(supervisorRepository.findAllById(subtaskForm.getSupervisorIds()));
		Subtask subtask;

		if (subtaskForm.getId() == null) {
			// Creating new subtask
			subtask = new Subtask();
		} else {
			// Editing existing subtask
			subtask = subtaskRepository.findById(subtaskForm.getId())
					.orElseThrow(() -> new RuntimeException("Subtask not found"));
		}

		// Common fields
		subtask.setSubtaskName(subtaskForm.getSubtaskName());
		subtask.setUnitType(subtaskForm.getUnitType());
		subtask.setSubTaskStatus(subtaskForm.getSubTaskStatus());
		String officeText = subtaskForm.getOffice() == null ? "" : subtaskForm.getOffice().trim();
		subtask.setOffice(officeText.isEmpty() ? null : Office.valueOf(officeText));
		if ("PENDING".equals(subtask.getApproval())) subtask.setSubTaskStatus(SubTaskStatus.CLOSED); // opens on approval

//		subtask.setTasks(Set.of(task));
//		subtask.setSupervisors(supervisors);
		/*****************************/

		// Ensure collections are mutable
		if (subtask.getTasks() == null)
			subtask.setTasks(new HashSet<>());
		if (subtask.getSupervisors() == null)
			subtask.setSupervisors(new HashSet<>());

		// ===== Replace SUPERVISORS (remove old, set new) =====
		Set<Supervisor> oldSupers = new HashSet<>(subtask.getSupervisors()); // snapshot before we mutate

		// 1) detach from old supervisors that are not in the new selection
		for (Supervisor old : oldSupers) {
			if (!supervisors.contains(old)) {
				old.getSubtasks().remove(subtask); // inverse side
			}
		}

		// 2) replace on the owning side
		subtask.getSupervisors().clear();
		subtask.getSupervisors().addAll(supervisors);

		// 3) attach to new supervisors (inverse side)
		for (Supervisor s : supervisors) {
			s.getSubtasks().add(subtask);
		}

		// A subtask shared by several tasks (Sick Leave) keeps them all unless the admin picks a different task.
		if (subtask.getTasks().stream().noneMatch(t -> Objects.equals(t.getId(), task.getId()))) {
			Set<Task> oldTasks = new HashSet<>(subtask.getTasks());
			for (Task tOld : oldTasks) {
				if (!Objects.equals(tOld.getId(), task.getId())) {
					tOld.getSubtasks().remove(subtask); // inverse side
				}
			}
			subtask.getTasks().clear();
			subtask.getTasks().add(task);
			task.getSubtasks().add(subtask);
		}

		/********************************/

		// Target productivity logic
		if (subtaskForm.isTargetsManaged()) {
			Optional<TargetLevel> levelOp = targetLevelRepository.findByLevelName(subtaskForm.getTargetLevel());

			if (levelOp.isEmpty()) {
				return FormErrors.back("Target level " + subtaskForm.getTargetLevel() + " not found in system.");
			}

			TargetLevel level = levelOp.get();
			subtask.setIsTargetsManaged(true);
			subtask.setTargetLevel(subtaskForm.getTargetLevel());
			subtask.setTargetProductivity(level.getTarget());
			subtask.setUpperBoundProductivity((int) (level.getTarget() * 3));
		} else {
			subtask.setIsTargetsManaged(false);
			subtask.setTargetLevel(null);
			subtask.setTargetProductivity(subtaskForm.getTargetProductivity());
			subtask.setUpperBoundProductivity(subtaskForm.getUpperBoundProductivity());
		}

		// Save subtask and related entities
		subtaskRepository.save(subtask);

		// maintain bidirectional relationships
		task.getSubtasks().add(subtask);
		taskRepository.save(task);

		for (Supervisor supervisor : supervisors) {
			supervisor.getSubtasks().add(subtask);
		}
		supervisorRepository.saveAll(supervisors);

		String done = "Operation successful";
		if (creating) {
			var r = approvalService.submitSubtask(subtask, task, principal.getName());
			for (Supervisor sv : supervisors)
				if (!sv.getUsername().equals(principal.getName()) && !sv.getUsername().equals(defaultSupervisorUsername)) inbox.supervising(sv.getId(), subtask.getId(), true);
			if (r.pending()) done = r.message();
		}
		model.addAttribute("message", done);
		if (creating || !isAdminUser()) {
			if (subtaskNameOptionRepository.findAll().stream().noneMatch(n -> n.getName().equalsIgnoreCase(typed))) {
				subtaskNameOptionRepository.save(new SubtaskNameOption(typed));
			}
			if (creating) {
				// Back to the same task, ready for the next subtask.
				ra.addFlashAttribute("waveNotice", ("Operation successful".equals(done) ? "Subtask " + subtask.getSubtaskName() + " was added." : done)
						+ " Add another subtask to this task, or press Done.");
				return "redirect:/admin/add-subtask?taskId=" + task.getId();
			}
			ra.addFlashAttribute("waveNotice", done);
			return "redirect:/approvals?show=all";
		}
		if (subtaskNameOptionRepository.findAll().stream().noneMatch(n -> n.getName().equalsIgnoreCase(typed))) {
			subtaskNameOptionRepository.save(new SubtaskNameOption(typed));
		}
		return "success";
	}

	@GetMapping("/admin/edit-subtask/{subTaskId}")
	public String adminEditSubtask(@PathVariable Long subTaskId,
			@RequestParam(name = "task", required = false) Long moveTo, Model model) {
		if (!mayEdit("SUBTASK", subTaskId)) return refuse(ONLY_ADMINS_EDIT);

		Optional<Subtask> subTaskOp = subtaskRepository.findById(subTaskId);

		if (subTaskOp.isPresent()) {
			Subtask subtask = subTaskOp.get();
			SubtaskForm subtaskForm = subtask.toSubTaskForm();
			// Loaded from another task's setup: show it under that task, ready to be saved there.
			boolean moving = moveTo != null && subtask.getTasks().stream().noneMatch(t -> moveTo.equals(t.getId()));
			if (moving) subtaskForm.setTaskId(moveTo);
			model.addAttribute("moving", moving);
			model.addAttribute("subtaskForm", subtaskForm);

			List<Task> tasks = taskRepository.findBytaskNameNot(defaultTaskName);

			model.addAttribute("tasks", tasks);
			model.addAttribute("supervisors", supervisorRepository.findAll());
			model.addAttribute("unitTypes", UnitType.values());
			model.addAttribute("subTaskStatuses", SubTaskStatus.values());
			model.addAttribute("subtaskNames", subtaskNameOptionRepository.findAllByOrderByNameAsc());
			model.addAttribute("existing", subtaskChoices());
			model.addAttribute("edit", true);
			return "admin-add-subtask";
		}

		model.addAttribute("message", "SubTask not found");
		return "error";
	}

	/** Admins use the same searchable list as supervisors (it adds Delete for them). */
	@GetMapping("/admin/view-subtask-employees/{subtaskId}")
	public String viewSubtaskEmployees(@PathVariable Long subtaskId) {
		return "redirect:/supervisor/view-employees/" + subtaskId;
	}

	@Transactional
	@GetMapping("/admin/view-subtask-supervisors/{subtaskId}")
	public String viewSubtaskSupervisors(@PathVariable Long subtaskId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Model model, @RequestParam(name = "range", required = false) String teamRange) {

		Optional<Subtask> subTaskOp = subtaskRepository.findById(subtaskId);

		if (subTaskOp.isEmpty()) {
			model.addAttribute("message", "Could not get specified subtask");
			return "error";
		}

		Subtask subtask = subTaskOp.get();

		// Convert to list
		List<Supervisor> allSupervisors = new ArrayList<>(subtask.getSupervisors());

		// Calculate paging boundaries
		int start = page * size;
		int end = Math.min(start + size, allSupervisors.size());

		List<Supervisor> pageOfSupervisors = allSupervisors.subList(start, end);

		// Add to model
		model.addAttribute("subtask", subtask);
		model.addAttribute("supervisors", pageOfSupervisors);
		model.addAttribute("currentPage", page);
		model.addAttribute("totalPages", (int) Math.ceil((double) allSupervisors.size() / size));

		subtaskTeam.fill(model, subtask, teamRange);
		return "admin-view-subtask-supervisors";
	}

	@GetMapping("/admin/search-all-subtasks")
	public String searchAllSubTasks(@RequestParam(required = false) String term) {
		return backToList("/admin/view-all-subtasks", term);
	}

	@GetMapping("/admin/delete-subtask/{subtaskId}")
	public String deleteSubtask(@PathVariable Long subtaskId, Model model) {

		Optional<Subtask> subTaskOp = subtaskRepository.findById(subtaskId);
		if (subTaskOp.isEmpty()) {
			model.addAttribute("message", "Subtask not found");
			return "error";
		}

		Subtask subtask = subTaskOp.get();

		for (Task t : new HashSet<>(subtask.getTasks())) {
			t.getSubtasks().remove(subtask);
			taskRepository.save(t);
		}
		subtask.getTasks().clear();

		if (subtask.getEmployees() != null) {
			for (Employee e : new ArrayList<>(subtask.getEmployees())) {
				e.getSubtasks().remove(subtask);
				employeeRepository.save(e);
			}
			subtask.getEmployees().removeIf(e -> !e.isArchived()); // archived people are not on the form: keep them
		}

		for (Supervisor s : new HashSet<>(subtask.getSupervisors())) {
			s.getSubtasks().remove(subtask);
			supervisorRepository.save(s);
		}
		subtask.getSupervisors().clear();

		List<Productivity> logs = productivityRepository.findBySubtask(subtask);
		productivityRepository.deleteAll(logs);

		subtaskRepository.delete(subtask);

		model.addAttribute("message", "Subtask deleted successfully");
		return "success";
	}

	@Transactional
	@GetMapping("/admin/delete-all-subtask-logs/{subtaskId}")
	public String clearSubtaskLogs(@PathVariable Long subtaskId, Model model) {
		
		Optional<Subtask> stOp = subtaskRepository.findById(subtaskId);
		if (stOp.isEmpty()) {
			model.addAttribute("message", "Subtask not found");
			return "error";
		}
		// deleteBySubtaskId is in repo
		productivityRepository.deleteBySubtaskId(subtaskId);
		model.addAttribute("message", "All productivity logs for subtask " + subtaskId + " have been removed");
		return "success";
	}

	@GetMapping("/admin/view-tasks/{projectId}")
	public String viewTasks(@PathVariable Long projectId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, @RequestParam(required = false) String show, Model model) {

		Project project = projectRepository.findById(projectId)
				.orElseThrow(() -> new IllegalArgumentException("Invalid project ID"));

		Page<Task> tasks = sliced(taskRepository.findByProjectId(projectId, PageRequest.of(0, 5000, org.springframework.data.domain.Sort.by("id"))).getContent(),
				Task::getApproval, show, page, size, "/admin/view-tasks/" + projectId, model);

		model.addAttribute("tasks", tasks);
		model.addAttribute("project", project);
		model.addAttribute("currentPage", page);
		model.addAttribute("totalPages", tasks.getTotalPages());

		return "admin-view-tasks";
	}

	@GetMapping("/admin/view-all-tasks")
	public String viewAllTaks(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, // override
			@RequestParam(required = false) String show, Model model) {

		Page<Task> tasks = sliced(taskRepository.findAll(org.springframework.data.domain.Sort.by("id")), Task::getApproval, show, page, size,
				"/admin/view-all-tasks", model);

		model.addAttribute("disabledTaskNames", defaultTaskName);
		model.addAttribute("tasks", tasks);
		return "admin-view-all-tasks";
	}
	
	@GetMapping("/admin/add-task")
	public String adminAddTask(@RequestParam(required = false) Long projectId, Model model) {
		if (!rights.mayOrganise()) return refuse(NOT_ORGANISER);
		TaskForm taskForm = new TaskForm();
		taskForm.setProjectId(projectId);
		model.addAttribute("taskForm", taskForm);

		List<Project> projects = projectRepository.findAll();
		if (projects.isEmpty()) {
			return FormErrors.to("/admin/add-project", "You need first to add project before adding a task, because tasks are linked to projects.");
		}

		model.addAttribute("projects", projects);

		List<ProjectManager> pms = projectManagerRepository.findAllExceptUsername(defaultPmUsername);

		if (pms.isEmpty()) {
			return FormErrors.to("/admin/add-project-manager", "You need first to add atleast 1 project manager before adding a task, because tasks are managed by project managers");
		}
		model.addAttribute("projectManagers", pms);
		if (projectId != null) projectRepository.findById(projectId).ifPresent(project -> {
			model.addAttribute("fixedProject", project);
			// whoever already manages this project's tasks is picked, and can be changed
			var theirs = project.getTasks().stream().map(Task::getId).collect(java.util.stream.Collectors.toSet());
			taskForm.setManagerIds(pms.stream().filter(m -> !m.isArchived() && m.getTasks().stream().anyMatch(t -> theirs.contains(t.getId())))
					.map(m -> m.getId()).toList());
		});

		List<TaskNameOption> taskNames = taskNameOptionRepository.findAllByOrderByNameAsc();
		model.addAttribute("taskNames", taskNames);
		model.addAttribute("subtaskNames", subtaskNameOptionRepository.findAllByOrderByNameAsc());
		model.addAttribute("supervisors", supervisorRepository.findByUsernameNot(defaultSupervisorUsername));
		model.addAttribute("unitTypes", UnitType.values());

		return "admin-add-task";
	}
	
	@PostMapping("/admin/add-task")
	@Transactional
	public String adminAddTaskPost(@ModelAttribute TaskForm taskForm, Model model, java.security.Principal principal,
			org.springframework.web.servlet.mvc.support.RedirectAttributes ra) {
		boolean creating = taskForm.getId() == null;
		if (!rights.mayOrganise()) return refuse(NOT_ORGANISER);
		if (!creating && !mayEdit("TASK", taskForm.getId())) return FormErrors.back(ONLY_ADMINS_EDIT);

		if (taskForm.getTaskName() == null || taskForm.getTaskName().isBlank()) {
			return FormErrors.back("taskName", "Give the task a name.");
		}
		taskForm.setTaskName(taskForm.getTaskName().trim());

		if (taskForm.getProjectId() == null) {
			return FormErrors.back("Ensure that you select at least 1 project from list");
		}

		if (taskForm.getManagerIds() == null || taskForm.getManagerIds().isEmpty()) {
			return FormErrors.back("You must at least select 1 project manager for task");
		}

		Optional<Project> projectOpp = projectRepository.findById(taskForm.getProjectId());

		// Subtasks typed on the same form; blank rows are ignored.
		List<SubtaskRow> rows = creating ? taskForm.getSubtasks().stream()
				.filter(r -> r != null && (r.getSubtaskName() != null && !r.getSubtaskName().isBlank() || r.getUnitType() != null
						|| !r.getSupervisorIds().isEmpty()))
				.toList() : List.of();
		if (creating && projectOpp.isPresent()) {
			String problem = checkRows(rows);
			if (problem != null) return FormErrors.back(problem);
			Task existing = projectOpp.get().getTasks().stream()
					.filter(t -> t.getTaskName().equalsIgnoreCase(taskForm.getTaskName())).findFirst().orElse(null);
			if (existing != null && !rows.isEmpty()) {
				if (existing.getTaskName().equalsIgnoreCase(defaultTaskName))
					return FormErrors.back("taskName", defaultTaskName + " is shared by every project. Add to it from the Subtasks page.");
				for (SubtaskRow r : rows) {
					if (existing.getSubtasks().stream().anyMatch(x -> x.getSubtaskName().equalsIgnoreCase(r.getSubtaskName().trim())))
						return FormErrors.back("Subtask named " + r.getSubtaskName().trim() + " already exists in task " + existing.getTaskName());
				}
				int pending = createSubtasks(existing, rows, principal.getName());
				ra.addFlashAttribute("waveNotice", rows.size() + " subtask(s) added to " + existing.getTaskName() + "."
						+ (pending > 0 ? " " + pending + " wait for approval." : ""));
				return "redirect:/project-page/" + projectOpp.get().getId();
			}
		}

		if (projectOpp.isPresent() && taskForm.getId() == null) {
			Project project = projectOpp.get();

			List<Task> tasks = new ArrayList<>(project.getTasks());

			for (Task t : tasks) {
				if (t.getTaskName().equals(taskForm.getTaskName())) {
					return FormErrors.back("Task with name " + taskForm.getTaskName()
							+ " is already in the project " + project.getProjectName());
				}
			}
		}

		Task task;
		if (taskForm.getId() == null) {
			task = new Task();
		} else {
			Optional<Task> taskOp = taskRepository.findById(taskForm.getId());
			if (taskOp.isEmpty()) {
				return FormErrors.back("Invalid task ID");
			}
			task = taskOp.get();

//			// Clear old relationships
//			for (ProjectManager pm : task.getManagers()) {
//				pm.getTasks().remove(task);
//			}
//			task.getProjects().clear();
//			task.getManagers().clear();
		}

		task.setTaskName(taskForm.getTaskName());
		task.setOffice(taskForm.getOffice() == null || taskForm.getOffice().isBlank() ? null
				: ddd.wave.util.Office.valueOf(taskForm.getOffice()));

		if (task.getId() == null) {
			task = taskRepository.save(task);
		}

		// Add new project
		Optional<Project> projectOp = projectRepository.findById(taskForm.getProjectId());

		if (projectOp.isEmpty()) {
			return FormErrors.back("Ensure you select a project");
		}

		Project project = projectOp.get();

		task.getProjects().add(project);
		project.getTasks().add(task);

		// Add new managers on both sides of relationship
		List<ProjectManager> managers = projectManagerRepository.findAllById(taskForm.getManagerIds());
		for (ProjectManager pm : managers) {
			task.getManagers().add(pm);
			pm.getTasks().add(task);
		}

		taskRepository.save(task);
		projectManagerRepository.saveAll(managers);
		projectRepository.save(project);

		if (creating) {
			var r = approvalService.submitTask(task, project, principal.getName());
			inbox.system(managers.stream().map(m -> (Long) m.getId()).toList(), inbox.currentUserId(), "You manage a new task: " + task.getTaskName(),
					inbox.currentUserName() + " made you a project manager of task " + task.getTaskName() + " in project "
							+ ddd.wave.config.CompanyActivity.projectLabel(project) + (r.pending() ? ". It waits for an admin's approval before employees can use it." : "."),
					"/project-manager/panel");
			if (!rows.isEmpty()) {
				int pending = createSubtasks(task, rows, principal.getName());
				ra.addFlashAttribute("waveNotice", "Task " + task.getTaskName() + " and " + rows.size() + " subtask(s) were set up."
						+ (r.pending() || pending > 0 ? " They wait for approval before employees can use them." : ""));
				return "redirect:/project-page/" + project.getId();
			}
			// A task holds subtasks: go straight on to adding them.
			ra.addFlashAttribute("waveNotice", (r.pending() ? r.message() : "Task " + task.getTaskName() + " was created.")
					+ " Now add its subtasks: as many as it needs.");
			return "redirect:/admin/add-subtask?taskId=" + task.getId();
		}
		if (!isAdminUser()) {
			ra.addFlashAttribute("waveNotice", "Task " + task.getTaskName() + " was saved. It still waits for approval.");
			return "redirect:/approvals?show=all";
		}
		model.addAttribute("message", "Operation successful");
		return "success";
	}

	private static String checkRows(List<SubtaskRow> rows) {
		Set<String> seen = new HashSet<>();
		for (SubtaskRow r : rows) {
			String name = r.getSubtaskName() == null ? "" : r.getSubtaskName().trim();
			if (name.isEmpty()) return "Every subtask needs a name.";
			if (!seen.add(name.toLowerCase())) return "Subtask " + name + " is listed twice.";
			if (r.getUnitType() == null) return name + ": choose a unit type.";
			if (r.getTargetProductivity() == null) return name + ": Target is required. Enter 0 if it has none.";
			int target = r.getTargetProductivity();
			int upper = r.getUpperBoundProductivity() == null ? 0 : r.getUpperBoundProductivity();
			if (target < 0 || upper < 0) return name + ": targets cannot be negative.";
			if (target > 0 && upper > 0 && upper <= target) return name + ": the upper bound must be higher than the target.";
			if (r.getSupervisorIds().isEmpty()) return name + ": select at least 1 supervisor.";
		}
		return null;
	}

	/** Creates the checked rows under the task; returns how many wait for approval. */
	private int createSubtasks(Task task, List<SubtaskRow> rows, String username) {
		int pending = 0;
		for (SubtaskRow r : rows) {
			Subtask subtask = new Subtask();
			subtask.setSubtaskName(r.getSubtaskName().trim());
			subtask.setUnitType(r.getUnitType());
			subtask.setSubTaskStatus(SubTaskStatus.OPEN);
			subtask.setIsTargetsManaged(false);
			subtask.setTargetProductivity(r.getTargetProductivity());
			subtask.setUpperBoundProductivity(r.getUpperBoundProductivity() == null ? 0 : r.getUpperBoundProductivity());
			Set<Supervisor> supervisors = new HashSet<>(supervisorRepository.findAllById(r.getSupervisorIds()));
			subtask.setSupervisors(new HashSet<>(supervisors));
			subtask.setTasks(new HashSet<>(Set.of(task)));
			subtaskRepository.save(subtask);
			task.getSubtasks().add(subtask);
			for (Supervisor sv : supervisors) sv.getSubtasks().add(subtask);
			supervisorRepository.saveAll(supervisors);

			if (approvalService.submitSubtask(subtask, task, username).pending()) pending++;
			for (Supervisor sv : supervisors)
				if (!sv.getUsername().equals(username) && !sv.getUsername().equals(defaultSupervisorUsername)) inbox.supervising(sv.getId(), subtask.getId(), true);
			if (subtaskNameOptionRepository.findAll().stream().noneMatch(n -> n.getName().equalsIgnoreCase(subtask.getSubtaskName())))
				subtaskNameOptionRepository.save(new SubtaskNameOption(subtask.getSubtaskName()));
		}
		taskRepository.save(task);
		return pending;
	}

	@GetMapping("/admin/edit-task/{taskId}")
	public String adminEditTask(@PathVariable Long taskId, Model model) {
		if (!mayEdit("TASK", taskId)) return refuse(ONLY_ADMINS_EDIT);

		Optional<Task> taskOp = taskRepository.findById(taskId);

		if (taskOp.isEmpty()) {
			model.addAttribute("message", "Task was not found");
			return "error";
		}

		Task task = taskOp.get();
		TaskForm taskForm = task.toTaskForm();

		model.addAttribute("taskForm", taskForm);
		model.addAttribute("projects", projectRepository.findAll());

		List<ProjectManager> pms = projectManagerRepository.findAll();

		if (pms.isEmpty()) {
			model.addAttribute("message", "You need first to project manager beforeadding a task");
			return "error";
		}
		model.addAttribute("projectManagers", pms);
		model.addAttribute("taskNames", taskNameOptionRepository.findAllByOrderByNameAsc());
		model.addAttribute("edit", true);

		return "admin-add-task";
	}

	@GetMapping("/admin/search-all-tasks")
	public String searchAllTasks(@RequestParam(required = false) String term) {
		return backToList("/admin/view-all-tasks", term);
	}

	@GetMapping("/admin/delete-task/{taskId}")
	public String deleteTask(@PathVariable Long taskId, Model model) {

		Optional<Task> taskOp = taskRepository.findById(taskId);

		if (taskOp.isEmpty()) {

			model.addAttribute("message", "Could not find that subtask");
			return "error";
		}

		Task task = taskOp.get();

		if (taskOp.isEmpty()) {
			model.addAttribute("message", "Task not found");
			return "error";
		}

		// Make a defensive copy to avoid ConcurrentModificationException
		Set<Subtask> subtasksCopy = new HashSet<>(task.getSubtasks());

		for (Subtask subtask : subtasksCopy) {
			// Remove the task from the subtask
			subtask.getTasks().remove(task);

			// Remove the subtask from the task
			task.getSubtasks().remove(subtask);

			// If the subtask has no more tasks, delete it completely
			if (subtask.getTasks().isEmpty()) {
				// Delete productivity logs
				List<Productivity> logs = productivityRepository.findBySubtask(subtask);
				productivityRepository.deleteAll(logs);

				// Remove subtask from supervisors
				for (Supervisor sup : subtask.getSupervisors()) {
					sup.getSubtasks().remove(subtask);
					supervisorRepository.save(sup);
				}

				// Remove subtask from employees
				for (Employee emp : subtask.getEmployees()) {
					emp.getSubtasks().remove(subtask);
					employeeRepository.save(emp);
				}

				// Finally delete subtask
				subtaskRepository.delete(subtask);
			} else {
				subtaskRepository.save(subtask);
			}
		}

		// Remove the task from all project managers
		for (ProjectManager pm : task.getManagers()) {
			pm.getTasks().remove(task);
			projectManagerRepository.save(pm);
		}

		// Remove the task from all projects
		for (Project project : task.getProjects()) {
			project.getTasks().remove(task);
			projectRepository.save(project);
		}

		// Clear remaining associations
		task.getManagers().clear();
		task.getProjects().clear();

		// Save the cleared task
		taskRepository.save(task);

		// Finally delete the task
		taskRepository.delete(task);

		model.addAttribute("message", "Task and its depended subtasks deleted successfully");
		return "success";
	}
	
	
	@GetMapping("/admin/view-task-names")
	public String viewTaskNames(Model model) {
		model.addAttribute("taskNames", taskNameOptionRepository.findAllByOrderByNameAsc());
		return "admin-view-task-names";
	}

	@GetMapping("/admin/add-task-name")
	public String showAddTaskNameForm(Model model) {
		model.addAttribute("taskNameOption", new TaskNameOption());
		return "admin-add-task-name";
	}

	@PostMapping("/admin/add-task-name")
	public String addTaskName(@ModelAttribute TaskNameOption taskNameOption, Model model) {

		if (taskNameOption.getName() == null || taskNameOption.getName().isBlank()) {
			return FormErrors.back("Task name cannot be empty");
		}

		String trimmedName = taskNameOption.getName().trim();

		if (taskNameOption.getId() != null) {
			// EDIT
			Optional<TaskNameOption> existingOp = taskNameOptionRepository.findById(taskNameOption.getId());
			if (existingOp.isEmpty()) {
				return FormErrors.back("Task name not found");
			}
			TaskNameOption existing = existingOp.get();
			existing.setName(trimmedName);
			taskNameOptionRepository.save(existing);
			return "redirect:/admin/view-task-names";
		}

		// CREATE
		if (taskNameOptionRepository.findByNameIgnoreCase(trimmedName).isPresent()) {
			return FormErrors.back("Task name '" + trimmedName + "' already exists");
		}

		taskNameOptionRepository.save(new TaskNameOption(trimmedName));
		return "redirect:/admin/view-task-names";
	}

	@GetMapping("/admin/edit-task-name/{id}")
	public String editTaskName(@PathVariable Long id, Model model) {
		Optional<TaskNameOption> op = taskNameOptionRepository.findById(id);
		if (op.isEmpty()) {
			model.addAttribute("message", "Task name not found");
			return "error";
		}
		model.addAttribute("taskNameOption", op.get());
		model.addAttribute("edit", true);
		return "admin-add-task-name";
	}

	@GetMapping("/admin/delete-task-name/{id}")
	public String deleteTaskName(@PathVariable Long id, Model model) {
		Optional<TaskNameOption> op = taskNameOptionRepository.findById(id);
		if (op.isEmpty()) {
			model.addAttribute("message", "Task name not found");
			return "error";
		}
		taskNameOptionRepository.delete(op.get());
		model.addAttribute("message", "Task name deleted. Existing tasks using this name are unaffected.");
		return "success";
	}
	
	@GetMapping("/admin/view-subtask-names")
	public String viewSubtaskNames(Model model) {
		model.addAttribute("subtaskNames", subtaskNameOptionRepository.findAllByOrderByNameAsc());
		return "admin-view-subtask-names";
	}

	@GetMapping("/admin/add-subtask-name")
	public String showAddSubtaskNameForm(Model model) {
		model.addAttribute("subtaskNameOption", new SubtaskNameOption());
		return "admin-add-subtask-name";
	}

	@PostMapping("/admin/add-subtask-name")
	public String addSubtaskName(@ModelAttribute SubtaskNameOption subtaskNameOption, Model model) {

		if (subtaskNameOption.getName() == null || subtaskNameOption.getName().isBlank()) {
			return FormErrors.back("Subtask name cannot be empty");
		}

		String trimmedName = subtaskNameOption.getName().trim();

		if (subtaskNameOption.getId() != null) {
			Optional<SubtaskNameOption> existingOp = subtaskNameOptionRepository.findById(subtaskNameOption.getId());
			if (existingOp.isEmpty()) {
				return FormErrors.back("Subtask name not found");
			}
			SubtaskNameOption existing = existingOp.get();
			existing.setName(trimmedName);
			subtaskNameOptionRepository.save(existing);
			return "redirect:/admin/view-subtask-names";
		}

		if (subtaskNameOptionRepository.findByNameIgnoreCase(trimmedName).isPresent()) {
			return FormErrors.back("Subtask name '" + trimmedName + "' already exists");
		}

		subtaskNameOptionRepository.save(new SubtaskNameOption(trimmedName));
		return "redirect:/admin/view-subtask-names";
	}

	@GetMapping("/admin/edit-subtask-name/{id}")
	public String editSubtaskName(@PathVariable Long id, Model model) {
		Optional<SubtaskNameOption> op = subtaskNameOptionRepository.findById(id);
		if (op.isEmpty()) {
			model.addAttribute("message", "Subtask name not found");
			return "error";
		}
		model.addAttribute("subtaskNameOption", op.get());
		model.addAttribute("edit", true);
		return "admin-add-subtask-name";
	}

	@GetMapping("/admin/delete-subtask-name/{id}")
	public String deleteSubtaskName(@PathVariable Long id, Model model) {
		Optional<SubtaskNameOption> op = subtaskNameOptionRepository.findById(id);
		if (op.isEmpty()) {
			model.addAttribute("message", "Subtask name not found");
			return "error";
		}
		subtaskNameOptionRepository.delete(op.get());
		model.addAttribute("message", "Subtask name deleted. Existing subtasks using this name are unaffected.");
		return "success";
	}	

	@GetMapping("/admin/view-supervisors")
	public String viewSupervisors(Model model, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size) {
		Page<Supervisor> supervisors = supervisorRepository.findAll(PageRequest.of(page, size));
		model.addAttribute("offices", peopleOffices.all());
		model.addAttribute("supervisors", supervisors);
		return "admin-view-supervisors";
	}

	@GetMapping("/admin/add-supervisor")
	public String showAddSupervisorForm(Model model) {

		model.addAttribute("supervisorForm", new SupervisorForm());
		return "admin-add-supervisor";
	}

	@PostMapping("/admin/add-supervisor")
	public String handleAddSupervisorForm(@Valid @ModelAttribute("supervisorForm") SupervisorForm supervisorForm,
			BindingResult result, Model model) {

		if (result.hasErrors()) {
			return FormErrors.back(result);
		}

		if (supervisorForm.getId() == null) {
			String conflict = identityConflict(supervisorForm.getUsername(), supervisorForm.getEmail());
			if (conflict != null) {
				return FormErrors.back(conflict);
			}
		}
		if ((supervisorRepository.findByUsername(supervisorForm.getUsername()) != null
				|| supervisorRepository.findByEmail(supervisorForm.getEmail()) != null)
				&& supervisorForm.getId() == null) {
			return FormErrors.back("The supervisor with email or username you are trying to add exists already");
		}

		ddd.wave.util.Office office = null;
		if (supervisorForm.getOffice() != null && !supervisorForm.getOffice().isBlank()) {
			try {
				office = ddd.wave.util.Office.valueOf(supervisorForm.getOffice().trim().toUpperCase());
			} catch (IllegalArgumentException e) {
				return FormErrors.back("office", "Unknown office.");
			}
		}

		if (supervisorForm.getId() == null && supervisorRepository.findByEmail(supervisorForm.getEmail()) == null
				&& supervisorRepository.findByUsername(supervisorForm.getUsername()) == null) {

			Supervisor supervisor = new Supervisor();
			supervisor.setPassword(accounts.unusablePassword()); // the welcome email sets theirs
			supervisor.setMustChangePassword(true);
			supervisor.setEmail(supervisorForm.getEmail());
			supervisor.setFullName(supervisorForm.getFullName());
			supervisor.setUsername(supervisorForm.getUsername());
			supervisor.setOffice(office);

			Role supervisorRole = roleRepository.findByName("ROLE_SUPERVISOR");
			if (supervisorRole == null) {
				supervisorRole = new Role();
				supervisorRole.setName("ROLE_SUPERVISOR");
				roleRepository.save(supervisorRole);
			}
			// supervisor.setRoles(Set.of(supervisorRole));
			supervisor.setRoles(new HashSet<>(Arrays.asList(supervisorRole)));

			/*
			 * if (supervisorForm.getSelectedSubtaskIds() != null &&
			 * !supervisorForm.getSelectedSubtaskIds().isEmpty()) { List<Subtask> subtasks =
			 * subtaskRepository.findAllById(supervisorForm.getSelectedSubtaskIds()); for
			 * (Subtask subtask : subtasks) { subtask.setSupervisor(supervisor); } }
			 */

			supervisorRepository.save(supervisor);
			((org.springframework.web.context.request.ServletRequestAttributes) org.springframework.web.context.request.RequestContextHolder
					.currentRequestAttributes()).getRequest().getSession().setAttribute("waveNotice", accounts.welcome(java.util.List.of(supervisor), org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getName()));
			return "redirect:/admin/view-supervisors";
		}

		Optional<Supervisor> supervisorOp = supervisorRepository.findById(supervisorForm.getId());

		Supervisor supervisor = supervisorOp.get();
		supervisor.setEmail(supervisorForm.getEmail());
		supervisor.setFullName(supervisorForm.getFullName());
		supervisor.setUsername(supervisorForm.getUsername());
		supervisor.setOffice(office);

		/*
		 * if (supervisorForm.getSelectedSubtaskIds() != null &&
		 * !supervisorForm.getSelectedSubtaskIds().isEmpty()) { List<Subtask> subtasks =
		 * subtaskRepository.findAllById(supervisorForm.getSelectedSubtaskIds()); for
		 * (Subtask subtask : subtasks) { subtask.setSupervisor(supervisor); } }
		 */

		supervisorRepository.save(supervisor);
		return "redirect:/admin/view-supervisors";

	}

	@GetMapping("/admin/edit-supervisor/{supervisorId}")
	public String adminEditSupervisor(@PathVariable Long supervisorId, Model model) {

		Optional<Supervisor> supervisorOp = supervisorRepository.findById(supervisorId);

		if (supervisorOp.isEmpty()) {

			model.addAttribute("message", "Supervisor was not found");
			return "error";
		}

		Supervisor supervisor = supervisorOp.get();
		SupervisorForm supervisorForm = supervisor.toSupervisorForm();

		model.addAttribute("supervisorForm", supervisorForm);
		model.addAttribute("edit", true);
		model.addAttribute("subtasks", subtaskRepository.findAll());
		return "admin-add-supervisor";
	}

	@GetMapping("/admin/delete-supervisor/{supId}")
	@Transactional
	public String deleteSupervisor(@PathVariable Long supId, Model model) {

		Optional<Supervisor> supervisorOp = supervisorRepository.findById(supId);

		if (supervisorOp.isEmpty()) {

			model.addAttribute("message", "Could not find that supervisor");
			return "error";
		}

		Supervisor sup = supervisorOp.get();

		// detach from each Subtask
		for (Subtask st : new HashSet<>(sup.getSubtasks())) {
			st.getSupervisors().remove(sup);
			entityManager.merge(st);
		}

		// flush & clear to avoid auto-flush issues
		entityManager.flush();
		entityManager.clear();

		// now safe to delete
		supervisorRepository.deleteById(supId);

		model.addAttribute("message", "Supervisor unlinked and deleted");
		return "success";
	}

	@GetMapping("/admin/delete-employee/{empId}")
	@Transactional
	public String deleteEmployee(@PathVariable Long empId, Model model) {
		Employee emp = employeeRepository.findById(empId)
				.orElseThrow(() -> new IllegalArgumentException("Employee not found"));

		// 1) Remove all Productivity entries
		for (Productivity log : new ArrayList<>(emp.getProductivityRecords())) {
			emp.getProductivityRecords().remove(log);
			entityManager.remove(entityManager.contains(log) ? log : entityManager.merge(log));
		}

		// 2) Unlink from all Subtasks
		for (Subtask sub : new HashSet<>(emp.getSubtasks())) {
			sub.getEmployees().remove(emp);
			entityManager.merge(sub);
		}
		emp.getSubtasks().clear();

		// flush clears any dangling references
		entityManager.flush();
		entityManager.clear();

		// 3) Finally delete the employee
		employeeRepository.deleteById(empId);

		model.addAttribute("message", "Employee and all their links have been removed");
		return "success";
	}

	@GetMapping("/admin/add-project-manager")
	public String showAddAdminForm(Model model) {

		List<Task> tasks = taskRepository.findAll();

		model.addAttribute("tasks", tasks);
		model.addAttribute("projectManagerForm", new ProjectManagerForm());
		return "admin-add-project-manager";
	}

	/**
	 * Usernames and emails are unique across every role (one user table), so a new person
	 * cannot reuse them even if the existing account is a different kind of user.
	 * Returns a clear message, or null when both are free.
	 */
	private String identityConflict(String username, String email) {

		if (username != null && !username.isBlank()) {
			Optional<ddd.wave.entity.User> u = userRepository.findByUsername(username.trim());
			if (u.isPresent()) {
				return "Username '" + username.trim() + "' is already used by " + describeUser(u.get())
						+ ". Choose a different username.";
			}
		}
		if (email != null && !email.isBlank()) {
			Optional<ddd.wave.entity.User> u = userRepository.findByEmail(email.trim());
			if (u.isPresent()) {
				return "Email '" + email.trim() + "' is already used by " + describeUser(u.get())
						+ ". Use a different email.";
			}
		}
		return null;
	}

	private String describeUser(ddd.wave.entity.User u) {
		String roles = u.getRoles().stream().map(r -> switch (r.getName().replace("ROLE_", "")) {
			case "MANAGER" -> "project manager";
			case "SOLUTIONS" -> "solutions manager";
			default -> r.getName().replace("ROLE_", "").toLowerCase();
		}).collect(java.util.stream.Collectors.joining("/"));
		return u.getUsername() + (roles.isBlank() ? "" : " (" + roles + ")");
	}

	@PostMapping("/admin/add-project-manager")
	public String handleAddProjectManagerForm(
			@Valid @ModelAttribute("projectManagerForm") ProjectManagerForm projectManagerForm, BindingResult result,
			Model model) {

		if (result.hasErrors()) {
			return FormErrors.back(result);
		}

		if (projectManagerForm.getId() == null) {
			String conflict = identityConflict(projectManagerForm.getUsername(), projectManagerForm.getEmail());
			if (conflict != null) {
				return FormErrors.back(conflict);
			}
		}

		if (projectManagerRepository.findByUsername(projectManagerForm.getUsername()).isEmpty()
				&& projectManagerRepository.findByEmail(projectManagerForm.getEmail()) == null
				&& projectManagerForm.getId() == null) {

			ProjectManager projectManager = new ProjectManager();
			projectManager.setPassword(accounts.unusablePassword()); // the welcome email sets theirs
			projectManager.setMustChangePassword(true);
			projectManager.setEmail(projectManagerForm.getEmail());
			projectManager.setFullName(projectManagerForm.getFullName());
			projectManager.setUsername(projectManagerForm.getUsername());

			Role projectManagerRole = roleRepository.findByName("ROLE_MANAGER");
			if (projectManagerRole == null) {
				projectManagerRole = new Role();
				projectManagerRole.setName("ROLE_MANAGER");
				roleRepository.save(projectManagerRole);
			}
			// projectManager.setRoles(Set.of(projectManagerRole));
			projectManager.setRoles(new HashSet<Role>(Arrays.asList(projectManagerRole)));

			projectManagerRepository.save(projectManager);
			((org.springframework.web.context.request.ServletRequestAttributes) org.springframework.web.context.request.RequestContextHolder
					.currentRequestAttributes()).getRequest().getSession().setAttribute("waveNotice", accounts.welcome(java.util.List.of(projectManager), org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getName()));
			return "redirect:/admin/view-project-managers";
		}

		Optional<ProjectManager> projectManagerOp = projectManagerRepository.findById(projectManagerForm.getId());

		ProjectManager projectManager = projectManagerOp.get();
		projectManager.setEmail(projectManagerForm.getEmail());
		projectManager.setFullName(projectManagerForm.getFullName());
		projectManager.setUsername(projectManagerForm.getUsername());

		projectManagerRepository.save(projectManager);
		return "redirect:/admin/view-project-managers";

	}

	@GetMapping("/admin/edit-project-manager/{projectManagerId}")
	public String adminEditProjectManager(@PathVariable Long projectManagerId, Model model) {

		Optional<ProjectManager> projectManagerOp = projectManagerRepository.findById(projectManagerId);

		if (projectManagerOp.isEmpty()) {

			model.addAttribute("message", "Project Manager was not found");
			return "error";
		}

		ProjectManager projectManager = projectManagerOp.get();
		ProjectManagerForm projectManagerForm = projectManager.toProjectManagerForm();

		model.addAttribute("projectManagerForm", projectManagerForm);
		model.addAttribute("edit", true);
		return "admin-add-project-manager";
	}

	@GetMapping("/admin/view-project-managers")
	public String viewProjectManagers(Model model, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size) {
		Page<ProjectManager> projectManagers = projectManagerRepository.findAll(PageRequest.of(page, size));
		model.addAttribute("offices", peopleOffices.all());
		model.addAttribute("projectManagers", projectManagers);
		return "admin-view-project-managers";
	}

	@GetMapping("/admin/view-project-managers/{taskId}")
	public String adminViewProjectManager(@PathVariable Long taskId, Model model,
			@RequestParam(defaultValue = "0") int page) {

		Page<ProjectManager> projectManagers = projectManagerRepository.findAllByTaskId(taskId,
				PageRequest.of(page, 10));
		model.addAttribute("offices", peopleOffices.all());

		model.addAttribute("projectManagers", projectManagers);
		return "admin-view-project-managers";
	}

	@Transactional
	@GetMapping("/admin/delete-project-manager/{pmId}")
	public String deleteProjectManager(@PathVariable Long pmId, Model model) {

		Optional<ProjectManager> projectManagerOp = projectManagerRepository.findById(pmId);

		if (projectManagerOp.isEmpty()) {

			model.addAttribute("message", "Could not find that project manager");
			return "error";
		}

		ProjectManager pm = projectManagerOp.get();

		// remove from each Task
		for (Task t : new HashSet<>(pm.getTasks())) {
			t.getManagers().remove(pm);
			// persist change
			entityManager.merge(t);
		}

		// flush & clear to avoid auto-flush on findBy...
		entityManager.flush();
		entityManager.clear();

		projectManagerRepository.delete(pm);

		model.addAttribute("message", "Deleted manager and unlinked from tasks");
		return "success";
	}

	@GetMapping("/admin/search-project-managers")
	public String searchProjectManagers(@RequestParam(required = false) String term) {
		return backToList("/admin/view-project-managers", term);
	}

	@GetMapping("/admin/add-solutions-manager")
	public String showAddSolutionsManagerForm(Model model) {

		model.addAttribute("solutionsManagerForm", new SolutionsManagerForm());
		return "admin-add-solutions-manager";
	}

	@PostMapping("/admin/add-solutions-manager")
	public String handleAddSolutionsManager(
			@Valid @ModelAttribute("solutionsManagerForm") SolutionsManagerForm solutionsManagerForm,
			BindingResult result, Model model) {

		if (result.hasErrors()) {
			return FormErrors.back(result);
		}

		if (solutionsManagerForm.getId() == null) {
			String conflict = identityConflict(solutionsManagerForm.getUsername(), solutionsManagerForm.getEmail());
			if (conflict != null) {
				return FormErrors.back(conflict);
			}
		}
		if ((solutionsManagerRepository.findByUsername(solutionsManagerForm.getUsername()) != null
				|| solutionsManagerRepository.findByEmail(solutionsManagerForm.getEmail()) != null)
				&& solutionsManagerForm.getId() == null) {
			return FormErrors.back("The solutions manager with email or username you are trying to add exists already");
		}

		if (solutionsManagerForm.getId() == null && solutionsManagerRepository.findByEmail(solutionsManagerForm.getEmail()) == null
				&& solutionsManagerRepository.findByUsername(solutionsManagerForm.getUsername()) == null) {

			SolutionsManager solutionsManager = new SolutionsManager();
			solutionsManager.setPassword(accounts.unusablePassword()); // the welcome email sets theirs
			solutionsManager.setMustChangePassword(true);
			solutionsManager.setEmail(solutionsManagerForm.getEmail());
			solutionsManager.setFullName(solutionsManagerForm.getFullName());
			solutionsManager.setUsername(solutionsManagerForm.getUsername());

			Role solutionsManagerRole = roleRepository.findByName("ROLE_SOLUTIONS");
			if (solutionsManagerRole == null) {
				solutionsManagerRole = new Role();
				solutionsManagerRole.setName("ROLE_SOLUTIONS");
				roleRepository.save(solutionsManagerRole);
			}
			// solutionsManager.setRoles(Set.of(solutionsManagerRole));
			solutionsManager.setRoles(new HashSet<>(Arrays.asList(solutionsManagerRole)));

			solutionsManagerRepository.save(solutionsManager);
			((org.springframework.web.context.request.ServletRequestAttributes) org.springframework.web.context.request.RequestContextHolder
					.currentRequestAttributes()).getRequest().getSession().setAttribute("waveNotice", accounts.welcome(java.util.List.of(solutionsManager), org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getName()));
			return "redirect:/admin/view-solutions-managers";
		}

		Optional<SolutionsManager> solutionsOp = solutionsManagerRepository.findById(solutionsManagerForm.getId());

		SolutionsManager solutionsManager = solutionsOp.get();
		solutionsManager.setEmail(solutionsManagerForm.getEmail());
		solutionsManager.setFullName(solutionsManagerForm.getFullName());
		solutionsManager.setUsername(solutionsManagerForm.getUsername());

		solutionsManagerRepository.save(solutionsManager);
		return "redirect:/admin/view-solutions-managers";

	}

	@GetMapping("/admin/edit-solutions-manager/{solutionsManagerId}")
	public String showEditSolutionsManagerForm(@PathVariable Long solutionsManagerId, Model model) {

		Optional<SolutionsManager> solutionsManagerOp = solutionsManagerRepository.findById(solutionsManagerId);

		if (solutionsManagerOp.isEmpty()) {

			model.addAttribute("message", "Solutions Manager was not found");
			return "error";
		}

		SolutionsManager solutionsManager = solutionsManagerOp.get();
		SolutionsManagerForm solutionManagersForm = solutionsManager.toSolutionsManagerForm();

		model.addAttribute("solutionsManagerForm", solutionManagersForm);
		model.addAttribute("edit", true);
		return "admin-add-solutions-manager";
	}

	@GetMapping("/admin/view-solutions-managers")
	public String viewSolutionsManagers(Model model, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size) {
		Page<SolutionsManager> solutionManagers = solutionsManagerRepository.findAll(PageRequest.of(page, size));
		model.addAttribute("offices", peopleOffices.all());
		model.addAttribute("solutionsManagers", solutionManagers);
		return "admin-view-solutions-managers";
	}

	@GetMapping("/admin/delete-solutions-manager/{solId}")
	@Transactional
	public String deleteSolutionsManager(@PathVariable Long solId, Model model) {

		Optional<SolutionsManager> solutionsManagerOp = solutionsManagerRepository.findById(solId);

		if (solutionsManagerOp.isEmpty()) {

			model.addAttribute("message", "Could not find that supervisor");
			return "error";
		}

		SolutionsManager sol = solutionsManagerOp.get();

		solutionsManagerRepository.delete(sol);

		model.addAttribute("message", "Solutions Manager deleted");
		return "success";
	}

	@GetMapping("/admin/view-all-employees")
	public String viewAllEmployees(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, // override
			Model model) {

		Pageable pageable = PageRequest.of(page, size);
		Page<Employee> employees = employeeRepository.findAll(pageable);
		model.addAttribute("offices", peopleOffices.all());

		model.addAttribute("employees", employees);
		// Projects each person is assigned to (whole-project assignments, plus any they reach through older subtask assignments).
		java.util.Map<Long, java.util.List<String>> projectsOf = new java.util.HashMap<>();
		for (Employee emp : employees) {
			java.util.TreeSet<String> names = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
			projectAssignmentRepository.findByEmployeeId(emp.getId()).forEach(a -> projectRepository.findById(a.getProjectId())
					.filter(p -> !p.isArchived()).ifPresent(p -> names.add(ddd.wave.config.CompanyActivity.projectLabel(p))));
			names.addAll(emp.getAssignedProjectNames());
			projectsOf.put(emp.getId(), new java.util.ArrayList<>(names));
		}
		model.addAttribute("projectsOf", projectsOf);
		return "admin-view-all-employees";
	}

	@GetMapping("/admin/search-all-employees")
	public String searchAllEmployees(@RequestParam(required = false) String term) {
		return backToList("/admin/view-all-employees", term);
	}

	private static final String DEFAULT_SUPERVISOR = "DddDefaultSupervisor";

	/** Same tick list as employees: choose from the supervisors that already exist. */
	@Autowired
	private org.springframework.jdbc.core.JdbcTemplate jdbc;

	/** One person on the assign page. */
	public record Pick(long id, String name, String username, String office, String type, boolean supervisor, boolean assigned) {
	}

	private List<Pick> picks(String sql, Object... args) {
		return jdbc.query(sql, (rs, i) -> new Pick(rs.getLong("id"), rs.getString("full_name") == null ? rs.getString("username") : rs.getString("full_name"),
				rs.getString("username"), rs.getString("office"), rs.getString("user_type"), rs.getBoolean("sup"), rs.getBoolean("assigned")), args);
	}

	private String assignPage(Subtask subtask, String kind, List<Pick> people, boolean all, Model model) {
		model.addAttribute("subtask", subtask);
		model.addAttribute("kind", kind);
		model.addAttribute("all", all);
		model.addAttribute("assignedPeople", people.stream().filter(Pick::assigned).toList());
		model.addAttribute("otherPeople", people.stream().filter(p -> !p.assigned()).toList());
		return "admin-assign-employees";
	}

	@GetMapping("/admin/assign-supervisors/{subtaskId}")
	public String assignSupervisorsForm(@PathVariable Long subtaskId, @RequestParam(defaultValue = "false") boolean all, Model model) {
		Subtask subtask = subtaskRepository.findById(subtaskId)
				.orElseThrow(() -> new IllegalArgumentException("Invalid subtask ID"));
		// People with the supervisor role, and anyone already supervising this subtask; with all=true, every active user.
		List<Pick> people = picks("""
				select * from (select u.id, u.full_name, u.username, u.office, u.user_type,
				  exists(select 1 from user_roles ur join role r on r.id = ur.role_id where ur.user_id = u.id and r.name = 'ROLE_SUPERVISOR') sup,
				  exists(select 1 from supervisor_subtask ss where ss.supervisor_id = u.id and ss.subtask_id = ?) assigned
				  from user u where u.is_active and not u.archived and u.username <> ?) x
				where ? or sup or assigned order by full_name""", subtaskId, DEFAULT_SUPERVISOR, all);
		return assignPage(subtask, "supervisors", people, all, model);
	}

	@Transactional
	@PostMapping("/admin/assign-supervisors/{subtaskId}")
	public String assignSupervisors(@PathVariable Long subtaskId, @RequestParam(defaultValue = "false") boolean all,
			@RequestParam(required = false) List<Long> personIds, jakarta.servlet.http.HttpSession session) {
		subtaskRepository.findById(subtaskId).orElseThrow(() -> new IllegalArgumentException("Invalid subtask ID"));
		if (personIds == null || personIds.isEmpty()) {
			session.setAttribute("waveNotice", "Tick at least one supervisor. Nothing was changed.");
			session.setAttribute("waveNoticeType", "error");
		} else {
			java.util.Set<Long> before = new java.util.HashSet<>(jdbc.queryForList("select supervisor_id from supervisor_subtask where subtask_id = ?", Long.class, subtaskId));
			// Any active user can supervise; the default supervisor link is kept as it is.
			jdbc.update("delete ss from supervisor_subtask ss join user u on u.id = ss.supervisor_id where ss.subtask_id = ? and u.username <> ?",
					subtaskId, DEFAULT_SUPERVISOR);
			for (Long id : new java.util.LinkedHashSet<>(personIds))
				jdbc.update("insert ignore into supervisor_subtask (supervisor_id, subtask_id) select id, ? from user where id = ? and is_active and not archived",
						subtaskId, id);
			java.util.Set<Long> after = new java.util.HashSet<>(jdbc.queryForList("select supervisor_id from supervisor_subtask where subtask_id = ?", Long.class, subtaskId));
			for (Long id : after) if (!before.contains(id)) inbox.supervising(id, subtaskId, true);
			for (Long id : before) if (!after.contains(id)) inbox.supervising(id, subtaskId, false);
			session.setAttribute("waveNotice", personIds.size() + (personIds.size() == 1 ? " supervisor is" : " supervisors are") + " now assigned.");
			session.setAttribute("waveNoticeType", "success");
		}
		return "redirect:/admin/assign-supervisors/" + subtaskId + (all ? "?all=true" : "");
	}

	@GetMapping("/admin/assign-employees/{subtaskId}")
	public String assignEmployeesForm(@PathVariable Long subtaskId, Model model) {
		Subtask subtask = subtaskRepository.findById(subtaskId)
				.orElseThrow(() -> new IllegalArgumentException("Invalid subtask ID"));
		List<Pick> people = picks("""
				select u.id, u.full_name, u.username, u.office, u.user_type, false sup,
				  exists(select 1 from subtask_employee se where se.employee_id = u.id and se.subtask_id = ?) assigned
				from user u where u.user_type = 'Employee' and not u.archived order by u.full_name""", subtaskId);
		return assignPage(subtask, "employees", people, false, model);
	}

	@Transactional
	@PostMapping("/admin/assign-employees/{subtaskId}")
	public String assignEmployees(@PathVariable Long subtaskId,
			@RequestParam(name = "personIds", required = false) List<Long> employeeIds,
			jakarta.servlet.http.HttpSession session) {
		Subtask subtask = subtaskRepository.findById(subtaskId)
				.orElseThrow(() -> new IllegalArgumentException("Invalid subtask ID"));
		java.util.Set<Long> before = subtask.getEmployees().stream().map(e -> (long) e.getId()).collect(java.util.stream.Collectors.toSet());
		subtask.getEmployees().clear();
		if (employeeIds != null) {
			subtask.getEmployees().addAll(employeeRepository.findAllById(employeeIds));
		}
		subtaskRepository.save(subtask);
		java.util.Set<Long> after = employeeIds == null ? java.util.Set.of() : new java.util.HashSet<>(employeeIds);
		for (Long id : after) if (!before.contains(id)) inbox.assigned(id, subtaskId);
		for (Long id : before) if (!after.contains(id)) inbox.unassigned(id, subtaskId);
		int n = employeeIds == null ? 0 : employeeIds.size();
		session.setAttribute("waveNotice", n + (n == 1 ? " employee is" : " employees are") + " now assigned.");
		session.setAttribute("waveNoticeType", "success");
		return "redirect:/admin/assign-employees/" + subtaskId;
	}

	@GetMapping("/admin/view-employee-subtasks/{employeeId}")
	public String viewEmployeeSubtasks(@PathVariable Long employeeId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Model model) {

		Pageable pageable = PageRequest.of(page, Math.min(size, 5000), org.springframework.data.domain.Sort.by("id"));
		Page<Subtask> subtasks = subtaskRepository.findAllByEmployeeId(employeeId, pageable);

		Optional<Employee> employeeOp = employeeRepository.findById(employeeId);

		if (employeeOp.isEmpty()) {
			model.addAttribute("message", "Employee not found");
			return "error";
		}

		model.addAttribute("employee", employeeOp.get());
		model.addAttribute("subtasks", subtasks);
		model.addAttribute("currentPage", page);
		model.addAttribute("totalPages", subtasks.getTotalPages());

		model.addAttribute("disabledNames", defaultSubtaskNames);

		return "admin-view-subtasks-for-an-employee";
	}

	@Autowired
	private ddd.wave.service.PmpImportService pmpImportService;
	@Autowired
	private ddd.wave.repo.WorkCatalogueRepository workCatalogueRepository;

	@PostMapping("/admin/work-catalogue")
	public String uploadWorkCatalogue(@RequestParam("file") org.springframework.web.multipart.MultipartFile file,
			jakarta.servlet.http.HttpSession session) {
		String message = "No catalogue rows found. Choose the PMP task and subtask workbook (.xlsx).";
		boolean loaded = false;
		try {
			if (pmpImportService.isPmpWorkbook(file)) {
				int rows = pmpImportService.loadCatalogueOnly(file);
				loaded = rows > 0;
				if (loaded) message = "Work catalogue loaded: " + rows + " rows";
			}
		} catch (java.io.IOException | RuntimeException e) {
			org.slf4j.LoggerFactory.getLogger(getClass()).error("Work catalogue upload failed", e);
			Throwable cause = e;
			while (cause.getCause() != null) cause = cause.getCause();
			message = "The catalogue was not loaded: " + cause.getMessage();
		}
		session.setAttribute("waveNotice", message);
		session.setAttribute("waveNoticeType", loaded ? "success" : "error");
		return "redirect:/admin/work-catalogue";
	}

	@GetMapping("/admin/work-catalogue")
	public String workCatalogue(Model model) {
		model.addAttribute("rows", workCatalogueRepository.findAllByOrderBySourceAscTaskNameAscSubtaskNameAsc());
		return "admin-work-catalogue";
	}

	@GetMapping({ "/admin/work-catalogue/new", "/admin/work-catalogue/{id}" })
	public String workCatalogueForm(@PathVariable(required = false) Long id, Model model) {
		var entry = id == null ? new ddd.wave.entity.WorkCatalogue("Current", "", "") : workCatalogueRepository.findById(id).orElse(null);
		if (entry == null) return "redirect:/admin/work-catalogue";
		var rows = workCatalogueRepository.findAll();
		model.addAttribute("entry", entry);
		model.addAttribute("tasks", rows.stream().map(r -> r.getTaskName()).filter(java.util.Objects::nonNull).distinct().sorted().toList());
		model.addAttribute("classes", rows.stream().map(r -> r.getClassification()).filter(v -> v != null && !v.isBlank()).distinct().sorted().toList());
		model.addAttribute("states", rows.stream().map(r -> r.getWorkState()).filter(v -> v != null && !v.isBlank()).distinct().sorted().toList());
		return "admin-work-catalogue-form";
	}

	@PostMapping("/admin/work-catalogue/save")
	public String saveWorkCatalogue(@RequestParam(required = false) Long id, @RequestParam java.util.Map<String, String> in,
			jakarta.servlet.http.HttpSession session) {
		java.util.function.BiFunction<String, Integer, String> value = (name, max) -> {
			String v = in.getOrDefault(name, "").trim();
			return v.length() > max ? v.substring(0, max) : v;
		};
		String task = value.apply("taskName", 255), sub = value.apply("subtaskName", 255), source = value.apply("source", 40);
		if (task.isEmpty() || sub.isEmpty() || source.isEmpty()) return FormErrors.back("Enter the list, the task and the subtask.");
		boolean taken = workCatalogueRepository.findAll().stream().anyMatch(r -> !r.getId().equals(id) && source.equalsIgnoreCase(r.getSource())
				&& task.equalsIgnoreCase(r.getTaskName()) && sub.equalsIgnoreCase(r.getSubtaskName()));
		if (taken) return FormErrors.back("That task and subtask are already in this list.");
		var entry = id == null ? new ddd.wave.entity.WorkCatalogue() : workCatalogueRepository.findById(id).orElse(null);
		if (entry == null) return "redirect:/admin/work-catalogue";
		entry.setSource(source);
		entry.setTaskName(task);
		entry.setSubtaskName(sub);
		entry.setClassification(value.apply("classification", 255));
		entry.setWorkState(value.apply("workState", 255));
		entry.setProposedTaskName(value.apply("proposedTaskName", 255));
		entry.setProposedSubtaskName(value.apply("proposedSubtaskName", 255));
		entry.setBillingStatus(value.apply("billingStatus", 255));
		entry.setApplicableRole(value.apply("applicableRole", 255));
		entry.setGuidance(value.apply("guidance", 1000));
		entry.setDecision(value.apply("decision", 255));
		entry.setManual(true);
		workCatalogueRepository.save(entry);
		session.setAttribute("waveNotice", "Catalogue entry saved");
		session.setAttribute("waveNoticeType", "success");
		return "redirect:/admin/work-catalogue";
	}

	@PostMapping("/admin/work-catalogue/{id}/delete")
	public String deleteWorkCatalogue(@PathVariable Long id, jakarta.servlet.http.HttpSession session) {
		workCatalogueRepository.findById(id).ifPresent(workCatalogueRepository::delete);
		session.setAttribute("waveNotice", "Catalogue entry deleted");
		session.setAttribute("waveNoticeType", "success");
		return "redirect:/admin/work-catalogue";
	}

	/** A ready-to-fill workbook for the project upload: the columns it needs, a sample row and the allowed values. */
	@GetMapping("/admin/batch-upload-projects/template")
	public void projectUploadTemplate(jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
		try (var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
			String[] cols = { "ClientID", "ProjectID", "ProjectName", "Office", "ServiceLine", "ProjectStatus", "TaskName",
					"SubtaskName", "SubtaskUnitType", "SubtaskStatus", "SubtaskProductivity", "SubtaskUpperBoundProductivity" };
			var clients = clientRepository.findAll().stream().filter(c -> !c.isArchived() && c.getClientCode() != null)
					.sorted(java.util.Comparator.comparing(c -> c.getClientCode())).toList();
			String client = clients.isEmpty() ? "C001" : clients.get(0).getClientCode();
			String[][] sample = {
					{ client, "100001", "Sample Project", "NBO", "DATA_SERVICES", "OPEN", "Annotation", "Bounding boxes", "TASK", "OPEN", "40", "60" },
					{ client, "100001", "Sample Project", "NBO", "DATA_SERVICES", "OPEN", "Annotation", "Quality check", "TASK", "OPEN", "80", "120" } };
			var sh = wb.createSheet("Projects");
			var h = sh.createRow(0);
			for (int c = 0; c < cols.length; c++) h.createCell(c).setCellValue(cols[c]);
			for (int r = 0; r < sample.length; r++) {
				var row = sh.createRow(r + 1);
				for (int c = 0; c < cols.length; c++) {
					if (c >= 10) row.createCell(c).setCellValue(Integer.parseInt(sample[r][c]));
					else row.createCell(c).setCellValue(sample[r][c]);
				}
			}
			// Drop-down lists on the columns with fixed values, from the "Allowed values" sheet.
			var allowed = wb.createSheet("Allowed values");
			String[][] lists = { { "Office", "ServiceLine", "Status", "UnitType" } };
			java.util.List<java.util.List<String>> values = java.util.List.of(
					java.util.Arrays.stream(ddd.wave.util.Office.values()).map(Enum::name).toList(),
					java.util.Arrays.stream(ddd.wave.util.ServiceLine.values()).map(Enum::name).toList(),
					java.util.Arrays.stream(ddd.wave.util.SubTaskStatus.values()).map(Enum::name).toList(),
					java.util.Arrays.stream(ddd.wave.util.UnitType.values()).map(Enum::name).toList());
			var ah = allowed.createRow(0);
			for (int c = 0; c < 4; c++) ah.createCell(c).setCellValue(lists[0][c]);
			int longest = values.stream().mapToInt(java.util.List::size).max().orElse(0);
			for (int r = 0; r < longest; r++) {
				var row = allowed.createRow(r + 1);
				for (int c = 0; c < 4; c++) if (r < values.get(c).size()) row.createCell(c).setCellValue(values.get(c).get(r));
			}
			var dv = sh.getDataValidationHelper();
			int[][] map = { { 3, 0 }, { 4, 1 }, { 5, 2 }, { 9, 2 }, { 8, 3 } };   // Projects column -> Allowed values column
			for (int[] m : map) {
				String col = String.valueOf((char) ('A' + m[1]));
				var rule = dv.createValidation(dv.createFormulaListConstraint("'Allowed values'!$" + col + "$2:$" + col + "$" + (values.get(m[1]).size() + 1)),
						new org.apache.poi.ss.util.CellRangeAddressList(1, 500, m[0], m[0]));
				rule.setShowErrorBox(true);
				sh.addValidationData(rule);
			}
			var cl = wb.createSheet("Clients");
			var chd = cl.createRow(0);
			chd.createCell(0).setCellValue("ClientID");
			chd.createCell(1).setCellValue("Client name");
			for (int i = 0; i < clients.size(); i++) {
				var row = cl.createRow(i + 1);
				row.createCell(0).setCellValue(clients.get(i).getClientCode());
				row.createCell(1).setCellValue(clients.get(i).getClientName());
			}
			var help = wb.createSheet("How to fill");
			String[] lines = { "How to fill the Projects sheet",
					"1. One row per project + task + subtask. A project with 3 subtasks takes 3 rows with the same ProjectID.",
					"2. ClientID must be one from the Clients sheet. Office, ServiceLine, statuses and unit type have drop-down lists.",
					"3. SubtaskProductivity is the target per hour; SubtaskUpperBoundProductivity is the most that is believable per hour.",
					"4. Replace the two sample rows. Keep the headings in row 1 as they are.",
					"5. A PMP/PRS workbook can also be uploaded as it is." };
			for (int i = 0; i < lines.length; i++) help.createRow(i).createCell(0).setCellValue(lines[i]);
			ddd.wave.util.ReportDownloads.applyLook(wb);
			help.setColumnWidth(0, 120 * 256);
			wb.setActiveSheet(0);
			response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
			response.setHeader("Content-Disposition", "attachment; filename=\"wave-project-upload-template.xlsx\"");
			wb.write(response.getOutputStream());
		}
	}

	@GetMapping("/admin/batch-upload-projects")
	public String adminBatchUploadExistingProjects() {

		return "admin-batch-project-upload";
	}

	@PostMapping("/admin/batch-upload-projects")
	public String handleBatchUpload(@RequestParam("batchFile") MultipartFile batchFile, Model model,
			RedirectAttributes ra) {
		if (batchFile == null || batchFile.isEmpty()) {
			model.addAttribute("message", "Please upload a non-empty Excel file.");

			return "admin-batch-project-upload";
		}
		if (!batchFile.getOriginalFilename().endsWith(".xlsx") && !batchFile.getOriginalFilename().endsWith(".xls")) {
			model.addAttribute("message", "File must be .xlsx or .xls");

			return "admin-batch-project-upload";
		}

		// The PMP/PRS export has its own sheets; load all of them.
		if (pmpImportService.isPmpWorkbook(batchFile)) {
			try {
				String done = pmpImportService.load(batchFile);
				ddd.wave.config.UploadProgress.set(100);
				model.addAttribute("message", done);
				return "success";
			} catch (java.io.IOException | RuntimeException ex) {
				org.slf4j.LoggerFactory.getLogger(AdminController.class).error("PMP import failed", ex);
				return FormErrors.back("Nothing was saved. The workbook could not be loaded: " + ex.getMessage());
			}
		}

		BatchUploadResult result = batchService.processExcel(batchFile);

		if (!result.getErrors().isEmpty()) {

			model.addAttribute("errors", result.getErrors());
			return FormErrors.back(String.format("Projects Uploaded: %d, Tasks Uploaded: %d, Subtasks Uploaded: %d",
							result.getProjectsCreated(), result.getTasksCreated(), result.getSubtasksCreated()) + " :"
							+ result.getErrors());
		}

		ddd.wave.config.UploadProgress.set(100);
		ra.addFlashAttribute("success", "Batch upload completed. Projects: " + result.getProjectsCreated() + ", Tasks: "
				+ result.getTasksCreated() + ", Subtasks: " + result.getSubtasksCreated());

		model.addAttribute("message", "Project added successfully");
		return "success";
	}


	@GetMapping("/admin/toggle-project-manager/{projectManagerId}")
	public String enableDisableProjectManager(Model model, @PathVariable Long projectManagerId) {

		Optional<ProjectManager> projectManagerOp = projectManagerRepository.findById(projectManagerId);
		String message = "Could not complete the operation";

		if (projectManagerOp.isPresent()) {

			ProjectManager projectManager = projectManagerOp.get();
			projectManager.setActive(!projectManager.isActive());
			userRepository.save(projectManager);

			message = "Operation completed successfully";
			model.addAttribute("message", message);
			return "success";
		}

		model.addAttribute("message", "Operation completed successfully");
		return "error";

	}

	@GetMapping("/admin/reset-project-manager/{projectManagerId}")
	public String resetProjectManager(Model model, @PathVariable Long projectManagerId) {

		// The new password is generated or typed on the reset page and shown there once.
		return "redirect:/manage/reset-password?userId=" + projectManagerId;
	}

	@GetMapping("/admin/toggle-solutions-manager/{solutionsMangerId}")
	public String enableDisableSolutionsManager(Model model, @PathVariable Long solutionsMangerId) {

		Optional<SolutionsManager> solutionsManagerOpp = solutionsManagerRepository.findById(solutionsMangerId);
		String message = "Could not complete the operation";

		if (solutionsManagerOpp.isPresent()) {

			SolutionsManager solutionsManager = solutionsManagerOpp.get();
			solutionsManager.setActive(!solutionsManager.isActive());
			userRepository.save(solutionsManager);

			message = "Operation completed successfully";
			model.addAttribute("message", message);
			
			return "success";
		}

		model.addAttribute("message", "Operation completed successfully");
		return "error";

	}

	@GetMapping("/admin/reset-solutions-manager/{solutionsManagerId}")
	public String resetSolutionsManager(Model model, @PathVariable Long solutionsManagerId) {

		// The new password is generated or typed on the reset page and shown there once.
		return "redirect:/manage/reset-password?userId=" + solutionsManagerId;
	}

	@GetMapping("/admin/toggle-supervisor/{supervisorId}")
	public String enableDisableSupervisor(Model model, @PathVariable Long supervisorId) {

		Optional<Supervisor> supervisorOpp = supervisorRepository.findById(supervisorId);
		String message = "Could not complete the operation";

		if (supervisorOpp.isPresent()) {

			Supervisor supervisor = supervisorOpp.get();
			supervisor.setActive(!supervisor.isActive());
			userRepository.save(supervisor);

			message = "Operation completed successfully";
			model.addAttribute("message", message);
			return "success";
		}

		model.addAttribute("message", "Operation completed successfully");
		
		return "error";

	}

	@GetMapping("/admin/reset-supervisor/{supervisorId}")
	public String resetSupervisor(Model model, @PathVariable Long supervisorId) {

		// The new password is generated or typed on the reset page and shown there once.
		return "redirect:/manage/reset-password?userId=" + supervisorId;
	}

	/** Searching happens on the list itself, so old search addresses open the list with the term filled in. */
	private static String backToList(String list, String term) {
		return "redirect:" + list + (term == null || term.isBlank() ? ""
				: "?q=" + java.net.URLEncoder.encode(term.trim(), java.nio.charset.StandardCharsets.UTF_8));
	}
}