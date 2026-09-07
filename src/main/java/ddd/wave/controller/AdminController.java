package ddd.wave.controller;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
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

	@Autowired
	UserRepository userRepository;

	@Autowired
	RoleRepository roleRepository;

	@Autowired
	ClientRepository clientRepository;

	@Autowired
	ProjectRepository projectRepository;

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

	@GetMapping("/admin/panel")
	public String adminPanel() {

		return "admin-panel";
	}

	@GetMapping("/admin/view-clients")
	public String viewClients(@RequestParam(defaultValue = "0") int page, Model model) {

		Page<Client> clients = clientRepository.findByArchivedFalse(PageRequest.of(page, 10));
		model.addAttribute("clients", clients);
		model.addAttribute("archivedView", false);
		return "admin-view-clients";
	}

	@GetMapping("/admin/add-client")
	public String adminAddClient(Model model) {
		
		model.addAttribute("clientForm", new ClientForm());
		return "admin-add-client";
	}

	@PostMapping("/admin/add-client")
	public String addClient(@ModelAttribute ClientForm clientForm, Model model) {
		Client client = clientForm.toClient();

		if (client.getId() != null) {
			Optional<Client> clientOp = clientRepository.findById(client.getId());

			Client clientExist = clientOp.get();
			clientExist.setClientCode(client.getClientCode());
			clientExist.setClientName(client.getClientName());
			clientRepository.save(clientExist);
			return "redirect:/admin/view-clients";
		}

		Optional<Client> clientOpCode = clientRepository.findByClientCode(client.getClientCode());

		if (clientOpCode.isPresent()) {
			model.addAttribute("message", "Client with provided ID: " + client.getClientCode() + " exists");
			return "error";
		}

		clientRepository.save(client);
		return "redirect:/admin/view-clients";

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
	public String searchClients(@RequestParam(required = false) String name, @RequestParam(defaultValue = "0") int page,
			Model model) {

		Page<Client> clientsPage;

		if (name != null && !name.isEmpty()) {
			clientsPage = clientRepository.searchByNameOrCode(name, PageRequest.of(page, 10));
			model.addAttribute("name", name); // for form field
		} else {
			clientsPage = clientRepository.findAll(PageRequest.of(page, 10));
		}

		model.addAttribute("clients", clientsPage);
		return "admin-search-clients";
	}

	@Transactional
	@GetMapping("/admin/delete-client/{clientId}")
	public String deleteClient(@PathVariable Long clientId, Model model) {
		Client client = clientRepository.findById(clientId)
				.orElseThrow(() -> new IllegalArgumentException("Client not found"));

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
		return "admin-view-clients";
	}

	@GetMapping("/admin/view-all-projects")
	public String viewAllProjects(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size,
			Model model) {

		Pageable pageable = PageRequest.of(page, size);
		Page<Project> projects = projectRepository.findByArchivedFalse(pageable);

		model.addAttribute("projects", projects);
		model.addAttribute("offices", Office.values());
		model.addAttribute("archivedView", false);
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
	public String searchProjects(@PathVariable Long clientId, @RequestParam(required = false) String term,
			@RequestParam(defaultValue = "0") int page, Model model) {

		Page<Project> projectsPage;

		if (term != null && !term.isBlank()) {
			projectsPage = projectRepository.searchByNameCodeOrOffice(term, clientId, PageRequest.of(page, 10));
			model.addAttribute("term", term);
		} else {
			projectsPage = projectRepository.findByClientId(clientId, PageRequest.of(page, 10));
		}

		Optional<Client> clientOp = clientRepository.findById(clientId);

		Client client = null;

		if (clientOp.isEmpty()) {
			model.addAttribute("message", "client with the provided search id not found");
			return "error";
		}

		client = clientOp.get();

		model.addAttribute("client", client);
		model.addAttribute("projects", projectsPage);
		return "admin-search-projects";
	}

	@GetMapping("/admin/search-all-projects")
	public String searchAllProjects(@RequestParam(required = false) String term,
			@RequestParam(defaultValue = "0") int page, Model model) {

		Page<Project> projects;

		Pageable pageable = PageRequest.of(page, 10);

		if (term != null && !term.isBlank()) {
			projects = projectRepository.searchByNameCodeOrOffice(term, pageable);
			model.addAttribute("term", term);
		} else {
			projects = projectRepository.findAll(pageable);
		}

		model.addAttribute("projects", projects);
		model.addAttribute("offices", Office.values());
		return "admin-search-all-projects";
	}

	@GetMapping("/admin/add-project")
	public String showAddProjectForm(Model model) {
		List<Client> clients = clientRepository.findAll();

		if (clients.isEmpty()) {

			model.addAttribute("message",
					"You need first to add clients before adding project, because projects are linked to clients");
			return "error";
		}
		model.addAttribute("clients", clients);
		model.addAttribute("offices", Office.values());
		model.addAttribute("serviceLines", ServiceLine.values());
		model.addAttribute("projectForm", new ProjectForm());
		model.addAttribute("subTaskStatuses", SubTaskStatus.values());
		return "admin-add-project";
	}

	@PostMapping("/admin/add-project")
	@Transactional
	public String addProject(@ModelAttribute ProjectForm projectForm, Model model) {

		Optional<Client> clientOp = clientRepository.findById(projectForm.getClientId());
		if (clientOp.isEmpty()) {
			model.addAttribute("message", "Client not found");
			return "error";
		}

		Client client = clientOp.get();

		Project project;
		if (projectForm.getId() == null) {
			// CREATE
			project = new Project();
			if (projectRepository.findByProjectCode(projectForm.getProjectCode()).isPresent()) {
				model.addAttribute("message", "Project Id already exists");
				return "error";
			}
		} else {
			// UPDATE
			project = projectRepository.findById(projectForm.getId())
					.orElseThrow(() -> new IllegalArgumentException("Project not found"));
			// Clear tasks for update to avoid duplicates
			// project.getTasks().clear();
		}

		project.setProjectCode(projectForm.getProjectCode());
		project.setProjectName(projectForm.getProjectName());
		project.setOffice(Office.valueOf(projectForm.getOffice()));
		project.setServiceLine(ServiceLine.valueOf(projectForm.getServiceLine()));
		project.setSubTaskStatus(projectForm.getSubTaskStatus());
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
		ProjectManager manager = projectManagerRepository.findByUsername("DddDefaultPm").orElseGet(() -> {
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

		Supervisor defaultSupervisor = supervisorRepository.findByUsername("DddDefaultSupervisor");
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

		return "redirect:/admin/view-projects/" + client.getId();
	}

	@GetMapping("/admin/edit-project/{projectId}")
	public String editProject(@PathVariable Long projectId, Model model) {

		Optional<Project> projectOp = projectRepository.findById(projectId);

		if (projectOp.isEmpty()) {

			model.addAttribute("message", "Could not find that project");
			return "error";
		}

		Project project = projectOp.get();
		ProjectForm projectForm = project.toProjectForm();

		List<Client> clients = clientRepository.findAll();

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

		Pageable pageable = PageRequest.of(page, size);
		Page<Project> projects = projectRepository.findByArchivedTrue(pageable);

		model.addAttribute("projects", projects);
		model.addAttribute("offices", Office.values());
		model.addAttribute("archivedView", true);
		return "admin-view-all-projects";
	}
	
	@GetMapping("/admin/view-subtasks/{taskId}")
	public String viewSubtasks(@PathVariable Long taskId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Model model) {

		Task task = taskRepository.findById(taskId).orElseThrow(() -> new IllegalArgumentException("Invalid task ID"));

		Pageable pageable = PageRequest.of(page, size);
		Page<Subtask> subtasks = subtaskRepository.findByTasks_Id(taskId, pageable);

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

		Pageable pageable = PageRequest.of(page, size);
		Page<Subtask> subtasks = subtaskRepository.findAll(pageable);

		model.addAttribute("disabledNames", defaultSubtaskNames);
		model.addAttribute("subtasks", subtasks);
		return "admin-view-all-subtasks";
	}

	@GetMapping("/admin/add-subtask")
	public String adminAddSubtask(Model model) {
		model.addAttribute("subtaskForm", new SubtaskForm());

		List<Task> tasks = taskRepository.findBytaskNameNot(defaultTaskName);

		List<Supervisor> supervisorList = supervisorRepository.findByUsernameNot(defaultSupervisorUsername);

		if (tasks.isEmpty()) {
			model.addAttribute("message",
					"You need first to add tasks before adding subtask, because subtasks are linked to tasks");
			return "error";
		}

		if (supervisorList.isEmpty()) {
			model.addAttribute("message",
					"You need first to add atleast one supervisor before adding subtask,because when creating a subtask a supervisor need to be attached");
			return "error";
		}

		List<SubtaskNameOption> subtaskNames = subtaskNameOptionRepository.findAllByOrderByNameAsc();
		if (subtaskNames.isEmpty()) {
			model.addAttribute("message",
					"You need first to add at least 1 subtask name option. Go to Manage Subtask Names.");
			return "error";
		}
		model.addAttribute("subtaskNames", subtaskNames);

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
//		Set<Supervisor> supervisors = new HashSet<>(supervisorRepository.findAllById(subtaskForm.getSupervisorIds()));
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
	public String addSubtask(@ModelAttribute SubtaskForm subtaskForm, Model model) {

		// Validate task selection
		if (subtaskForm.getTaskId() == null) {
			model.addAttribute("message", "You must select at least one task.");
			return "error";
		}

		Optional<Task> taskOpp = taskRepository.findById(subtaskForm.getTaskId());
		if (taskOpp.isEmpty()) {
			model.addAttribute("message", "Selected task does not exist.");
			return "error";
		}

		Task task = taskOpp.get();

		// Validate supervisor list
		if (subtaskForm.getSupervisorIds().isEmpty()) {
			model.addAttribute("message", "You must at least select 1 supervisor for the subtask");
			return "error";
		}

		// Only validate manual targets when not using level-based management
		if (!subtaskForm.isTargetsManaged()
				&& subtaskForm.getUpperBoundProductivity() <= subtaskForm.getTargetProductivity()) {
			model.addAttribute("message", "The upper bound must be greater than target productivity");
			return "error";
		}

		// Check for duplicates only when creating new subtask
		if (subtaskForm.getId() == null) {
			List<Subtask> subtaskList = new ArrayList<>(task.getSubtasks());
			for (Subtask existing : subtaskList) {
				if (existing.getSubtaskName().equalsIgnoreCase(subtaskForm.getSubtaskName())) {
					model.addAttribute("message", "Subtask named " + existing.getSubtaskName()
							+ " already exists in task " + task.getTaskName());
					return "error";
				}
			}
		}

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

		// ===== Replace TASKS with exactly the one from the form =====
		Set<Task> oldTasks = new HashSet<>(subtask.getTasks());
		for (Task tOld : oldTasks) {
			if (!Objects.equals(tOld.getId(), task.getId())) {
				tOld.getSubtasks().remove(subtask); // inverse side
			}
		}
		subtask.getTasks().clear();
		subtask.getTasks().add(task);
		task.getSubtasks().add(subtask);

		/********************************/

		// Target productivity logic
		if (subtaskForm.isTargetsManaged()) {
			Optional<TargetLevel> levelOp = targetLevelRepository.findByLevelName(subtaskForm.getTargetLevel());

			if (levelOp.isEmpty()) {
				model.addAttribute("message", "Target level " + subtaskForm.getTargetLevel() + " not found in system.");
				return "error";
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

		model.addAttribute("message", "Operation successful");
		return "success";
	}

	@GetMapping("/admin/edit-subtask/{subTaskId}")
	public String adminEditSubtask(@PathVariable Long subTaskId, Model model) {

		Optional<Subtask> subTaskOp = subtaskRepository.findById(subTaskId);

		if (subTaskOp.isPresent()) {
			Subtask subtask = subTaskOp.get();
			SubtaskForm subtaskForm = subtask.toSubTaskForm();
			model.addAttribute("subtaskForm", subtaskForm);

			List<Task> tasks = taskRepository.findBytaskNameNot(defaultTaskName);

			model.addAttribute("tasks", tasks);
			model.addAttribute("supervisors", supervisorRepository.findAll());
			model.addAttribute("unitTypes", UnitType.values());
			model.addAttribute("subTaskStatuses", SubTaskStatus.values());
			model.addAttribute("subtaskNames", subtaskNameOptionRepository.findAllByOrderByNameAsc());
			model.addAttribute("edit", true);
			return "admin-add-subtask";
		}

		model.addAttribute("message", "SubTask not found");
		return "error";
	}

	@GetMapping("/admin/view-subtask-employees/{subtaskId}")
	public String viewSubtaskEmployees(@PathVariable Long subtaskId, @RequestParam(defaultValue = "0") int page,
			Model model) {

		// Get the subtask
		Optional<Subtask> subtaskOp = subtaskRepository.findById(subtaskId);
		if (subtaskOp.isEmpty()) {
			model.addAttribute("message", "Cannot find the specified subtask");
			return "error";
		}

		Subtask subtask = subtaskOp.get();

		Pageable pageable = PageRequest.of(page, 10);
		Page<Employee> employeePage = employeeRepository.findBySubtasksId(subtaskId, pageable);

		// Add data for UI
		model.addAttribute("canDelete", true);
		model.addAttribute("subtask", subtask);
		model.addAttribute("employees", employeePage.getContent()); // Current page employees
		model.addAttribute("currentPage", page);
		model.addAttribute("totalPages", employeePage.getTotalPages());
		return "supervisor-view-employees"; // Shared UI
	}

	@Transactional
	@GetMapping("/admin/view-subtask-supervisors/{subtaskId}")
	public String viewSubtaskSupervisors(@PathVariable Long subtaskId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Model model) {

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

		return "admin-view-subtask-supervisors";
	}

	@GetMapping("/admin/search-all-subtasks")
	public String searchAllSubTasks(@RequestParam(required = false) String term,
			@RequestParam(defaultValue = "0") int page, Model model) {

		Page<Subtask> subtasks;

		Pageable pageable = PageRequest.of(page, 10);

		if (term != null && !term.isBlank()) {

			subtasks = subtaskRepository.searchBySubTaskNameProjectNameTaskNameOrOffice(term, pageable);
			model.addAttribute("term", term);

		} else {
			subtasks = subtaskRepository.findAll(pageable);
		}

		model.addAttribute("subtasks", subtasks);
		model.addAttribute("disabledNames", defaultSubtaskNames);

		return "admin-search-all-subtasks";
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
			subtask.getEmployees().clear();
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
			@RequestParam(defaultValue = "10") int size, Model model) {

		Project project = projectRepository.findById(projectId)
				.orElseThrow(() -> new IllegalArgumentException("Invalid project ID"));

		Pageable pageable = PageRequest.of(page, size);
		Page<Task> tasks = taskRepository.findByProjectId(projectId, pageable);

		model.addAttribute("tasks", tasks);
		model.addAttribute("project", project);
		model.addAttribute("currentPage", page);
		model.addAttribute("totalPages", tasks.getTotalPages());

		return "admin-view-tasks";
	}

	@GetMapping("/admin/view-all-tasks")
	public String viewAllTaks(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, // override
			Model model) {

		Pageable pageable = PageRequest.of(page, size);
		Page<Task> tasks = taskRepository.findAll(pageable);

		model.addAttribute("disabledTaskNames", defaultTaskName);
		model.addAttribute("tasks", tasks);
		return "admin-view-all-tasks";
	}
	
	@GetMapping("/admin/add-task")
	public String adminAddTask(Model model) {
		model.addAttribute("taskForm", new TaskForm());

		List<Project> projects = projectRepository.findAll();
		if (projects.isEmpty()) {
			model.addAttribute("message",
					"You need first to add project before adding a task, because tasks are linked to projects.");
			return "error";
		}

		model.addAttribute("projects", projects);

		List<ProjectManager> pms = projectManagerRepository.findAllExceptUsername(defaultPmUsername);

		if (pms.isEmpty()) {
			model.addAttribute("message",
					"You need first to add atleast 1 project manager before adding a task, because tasks are managed by project managers");
			return "error";
		}
		model.addAttribute("projectManagers", pms);

		List<TaskNameOption> taskNames = taskNameOptionRepository.findAllByOrderByNameAsc();
		if (taskNames.isEmpty()) {
			model.addAttribute("message",
					"You need first to add at least 1 task name option. Go to Manage Task Names.");
			return "error";
		}
		model.addAttribute("taskNames", taskNames);

		return "admin-add-task";
	}
	
	@PostMapping("/admin/add-task")
	@Transactional
	public String adminAddTaskPost(@ModelAttribute TaskForm taskForm, Model model) {

		if (taskForm.getProjectId() == null) {
			model.addAttribute("message", "Ensure that you select at least 1 project from list");
			return "error";
		}

		if (taskForm.getManagerIds() == null || taskForm.getManagerIds().isEmpty()) {
			model.addAttribute("message", "You must at least select 1 project manager for task");
			return "error";
		}

		Optional<Project> projectOpp = projectRepository.findById(taskForm.getProjectId());

		if (projectOpp.isPresent() && taskForm.getId() == null) {
			Project project = projectOpp.get();

			List<Task> tasks = new ArrayList<>(project.getTasks());

			for (Task t : tasks) {
				if (t.getTaskName().equals(taskForm.getTaskName())) {
					model.addAttribute("message", "Task with name " + taskForm.getTaskName()
							+ " is already in the project " + project.getProjectName());
					return "error";
				}
			}
		}

		Task task;
		if (taskForm.getId() == null) {
			task = new Task();
		} else {
			Optional<Task> taskOp = taskRepository.findById(taskForm.getId());
			if (taskOp.isEmpty()) {
				model.addAttribute("message", "Invalid task ID");
				return "error";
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

		if (task.getId() == null) {
			task = taskRepository.save(task);
		}

		// Add new project
		Optional<Project> projectOp = projectRepository.findById(taskForm.getProjectId());

		if (projectOp.isEmpty()) {
			model.addAttribute("message", "Ensure you select a project");
			return "error";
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

		model.addAttribute("message", "Operation successful");
		return "success";
	}

	@GetMapping("/admin/edit-task/{taskId}")
	public String adminEditTask(@PathVariable Long taskId, Model model) {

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
	public String searchAllTasks(@RequestParam(required = false) String term,
			@RequestParam(defaultValue = "0") int page, Model model) {

		Page<Task> tasks;

		Pageable pageable = PageRequest.of(page, 10);

		if (term != null && !term.isBlank()) {
			tasks = taskRepository.searchByTaskNameProjectNameOrOffice(term, pageable);
			model.addAttribute("term", term);
		} else {
			tasks = taskRepository.findAll(pageable);
		}

		model.addAttribute("tasks", tasks);
		return "admin-search-all-tasks";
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
			model.addAttribute("message", "Task name cannot be empty");
			return "error";
		}

		String trimmedName = taskNameOption.getName().trim();

		if (taskNameOption.getId() != null) {
			// EDIT
			Optional<TaskNameOption> existingOp = taskNameOptionRepository.findById(taskNameOption.getId());
			if (existingOp.isEmpty()) {
				model.addAttribute("message", "Task name not found");
				return "error";
			}
			TaskNameOption existing = existingOp.get();
			existing.setName(trimmedName);
			taskNameOptionRepository.save(existing);
			return "redirect:/admin/view-task-names";
		}

		// CREATE
		if (taskNameOptionRepository.findByNameIgnoreCase(trimmedName).isPresent()) {
			model.addAttribute("message", "Task name '" + trimmedName + "' already exists");
			return "error";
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
			model.addAttribute("message", "Subtask name cannot be empty");
			return "error";
		}

		String trimmedName = subtaskNameOption.getName().trim();

		if (subtaskNameOption.getId() != null) {
			Optional<SubtaskNameOption> existingOp = subtaskNameOptionRepository.findById(subtaskNameOption.getId());
			if (existingOp.isEmpty()) {
				model.addAttribute("message", "Subtask name not found");
				return "error";
			}
			SubtaskNameOption existing = existingOp.get();
			existing.setName(trimmedName);
			subtaskNameOptionRepository.save(existing);
			return "redirect:/admin/view-subtask-names";
		}

		if (subtaskNameOptionRepository.findByNameIgnoreCase(trimmedName).isPresent()) {
			model.addAttribute("message", "Subtask name '" + trimmedName + "' already exists");
			return "error";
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
	public String viewSupervisors(Model model, @RequestParam(defaultValue = "0") int page) {
		Page<Supervisor> supervisors = supervisorRepository.findAll(PageRequest.of(page, 10));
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
			return "admin-add-supervisor";
		}

		if ((supervisorRepository.findByUsername(supervisorForm.getUsername()) != null
				|| supervisorRepository.findByEmail(supervisorForm.getEmail()) != null)
				&& supervisorForm.getId() == null) {
			model.addAttribute("message", "The supervisor with email or username you are trying to add exists already");

			return "error";
		}

		if (supervisorRepository.findByEmail(supervisorForm.getEmail()) == null
				&& supervisorRepository.findByUsername(supervisorForm.getUsername()) == null) {

			Supervisor supervisor = new Supervisor();
			supervisor.setPassword(bCryptPasswordEncoder.encode(startPassword));
			supervisor.setEmail(supervisorForm.getEmail());
			supervisor.setFullName(supervisorForm.getFullName());
			supervisor.setUsername(supervisorForm.getUsername());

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
			return "redirect:/admin/view-supervisors";
		}

		Optional<Supervisor> supervisorOp = supervisorRepository.findById(supervisorForm.getId());

		Supervisor supervisor = supervisorOp.get();
		supervisor.setEmail(supervisorForm.getEmail());
		supervisor.setFullName(supervisorForm.getFullName());
		supervisor.setUsername(supervisorForm.getUsername());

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

	@PostMapping("/admin/add-project-manager")
	public String handleAddProjectManagerForm(
			@Valid @ModelAttribute("projectManagerForm") ProjectManagerForm projectManagerForm, BindingResult result,
			Model model) {

		if (result.hasErrors()) {
			return "admin-add-project-manager";
		}

		if ((projectManagerRepository.findByUsername(projectManagerForm.getUsername()).isPresent()
				|| projectManagerRepository.findByEmail(projectManagerForm.getEmail()) != null)
				&& projectManagerForm.getId() == null) {
			model.addAttribute("message", "The manager with provided username or email already exists");
			return "error";
		}

		if (projectManagerRepository.findByUsername(projectManagerForm.getUsername()).isEmpty()
				&& projectManagerRepository.findByEmail(projectManagerForm.getEmail()) == null
				&& projectManagerForm.getId() == null) {

			ProjectManager projectManager = new ProjectManager();
			projectManager.setPassword(bCryptPasswordEncoder.encode(startPassword));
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
	public String viewProjectManagers(Model model, @RequestParam(defaultValue = "0") int page) {
		Page<ProjectManager> projectManagers = projectManagerRepository.findAll(PageRequest.of(page, 10));
		model.addAttribute("projectManagers", projectManagers);
		return "admin-view-project-managers";
	}

	@GetMapping("/admin/view-project-managers/{taskId}")
	public String adminViewProjectManager(@PathVariable Long taskId, Model model,
			@RequestParam(defaultValue = "0") int page) {

		Page<ProjectManager> projectManagers = projectManagerRepository.findAllByTaskId(taskId,
				PageRequest.of(page, 10));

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
	public String searchProjectManagers(@RequestParam(required = false) String term, // ← was 'name'
			@RequestParam(defaultValue = "0") int page, Model model) {
		Page<ProjectManager> pageOfPMs;
		if (term != null && !term.isBlank()) {
			pageOfPMs = projectManagerRepository.searchByNameEmailOrUsername(term, PageRequest.of(page, 10));
			model.addAttribute("term", term);
		} else {
			pageOfPMs = projectManagerRepository.findAll(PageRequest.of(page, 10));
		}
		model.addAttribute("projectManagers", pageOfPMs);
		return "admin-search-project-managers";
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
			return "admin-add-supervisor";
		}

		if ((solutionsManagerRepository.findByUsername(solutionsManagerForm.getUsername()) != null
				|| solutionsManagerRepository.findByEmail(solutionsManagerForm.getEmail()) != null)
				&& solutionsManagerForm.getId() == null) {
			model.addAttribute("message",
					"The solutions manager with email or username you are trying to add exists already");

			return "error";
		}

		if (solutionsManagerRepository.findByEmail(solutionsManagerForm.getEmail()) == null
				&& solutionsManagerRepository.findByUsername(solutionsManagerForm.getUsername()) == null) {

			SolutionsManager solutionsManager = new SolutionsManager();
			solutionsManager.setPassword(bCryptPasswordEncoder.encode(startPassword));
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

		model.addAttribute("solutionsManagersForm", solutionManagersForm);
		model.addAttribute("edit", true);
		return "admin-add-solutions-manager";
	}

	@GetMapping("/admin/view-solutions-managers")
	public String viewSolutionsManagers(Model model, @RequestParam(defaultValue = "0") int page) {
		Page<SolutionsManager> solutionManagers = solutionsManagerRepository.findAll(PageRequest.of(page, 10));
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

		model.addAttribute("employees", employees);
		return "admin-view-all-employees";
	}

	@GetMapping("/admin/search-all-employees")
	public String searchAllEmployees(@RequestParam(required = false) String term,
			@RequestParam(defaultValue = "0") int page, Model model) {

		Page<Employee> employees;

		Pageable pageable = PageRequest.of(page, 10);

		if (term != null && !term.isBlank()) {
			employees = employeeRepository.searchByFullNameOrUsernameOrEmail(term, pageable);
			model.addAttribute("term", term);
		} else {
			employees = employeeRepository.findAll(pageable);
		}

		model.addAttribute("employees", employees);
		return "admin-search-all-employees";
	}

	@GetMapping("/admin/view-employee-subtasks/{employeeId}")
	public String viewEmployeeSubtasks(@PathVariable Long employeeId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Model model) {

		Pageable pageable = PageRequest.of(page, size);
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

		BatchUploadResult result = batchService.processExcel(batchFile);

		if (!result.getErrors().isEmpty()) {

			model.addAttribute("errors", result.getErrors());
			model.addAttribute("message",
					String.format("Projects Uploaded: %d, Tasks Uploaded: %d, Subtasks Uploaded: %d",
							result.getProjectsCreated(), result.getTasksCreated(), result.getSubtasksCreated()) + " :"
							+ result.getErrors());
			return "error";
		}

		ra.addFlashAttribute("success", "Batch upload completed. Projects: " + result.getProjectsCreated() + ", Tasks: "
				+ result.getTasksCreated() + ", Subtasks: " + result.getSubtasksCreated());

		model.addAttribute("message", "Project added successfully");
		return "success";
	}

	@GetMapping("/admin/clone-project")
	public String adminCloneProject(Model model) {

		List<Project> projects = projectRepository.findBySubTaskStatus(SubTaskStatus.OPEN);

		model.addAttribute("projects", projects);
		model.addAttribute("projectCloneForm", new ProjectCloneForm());
		return "admin-clone-project";
	}

	@PostMapping("/admin/clone-project")
	public String handleAddProjectManagerForm(
			@Valid @ModelAttribute("projectCloneForm") ProjectCloneForm projectCloneForm, Model model) {

		if (projectCloneForm != null) {
			String projectCodeOfProjectToBeCloned = projectCloneForm.getProjectCode();
			String projectNameOfProjectToBeCloned = projectCloneForm.getProjectName();
			Long idOfProjectToBeClonedFrom = projectCloneForm.getSelectedProjectId();

			Optional<Project> projectToBeClonedFromOptional = projectRepository.findById(idOfProjectToBeClonedFrom);

			if (projectToBeClonedFromOptional.isPresent()) {

				Project projectOriginal = projectToBeClonedFromOptional.get();
				projectCloneService.cloneProject(projectOriginal, projectNameOfProjectToBeCloned,
						projectCodeOfProjectToBeCloned);

			} else {
				model.addAttribute("message", "Project to be cloned from not found");
				return "error";
			}
		}

		model.addAttribute("message", "Project Cloned Successfully");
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

		Optional<ProjectManager> projectManagerOpp = projectManagerRepository.findById(projectManagerId);
		String message = "Could not complete the operation";

		if (projectManagerOpp.isPresent()) {

			ProjectManager projectManager = projectManagerOpp.get();
			
			projectManager.setPassword(bCryptPasswordEncoder.encode(startPassword));
			userRepository.save(projectManager);

			message = "Operation completed successfully";
			model.addAttribute("message", message);
			return "success";
		}

		model.addAttribute("message", message);
		return "error";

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

		Optional<SolutionsManager> solutionsManagerOpp = solutionsManagerRepository.findById(solutionsManagerId);
		String message = "Could not complete the operation";

		if (solutionsManagerOpp.isPresent()) {

			SolutionsManager solutionsManager = solutionsManagerOpp.get();
			solutionsManager.setPassword(bCryptPasswordEncoder.encode(startPassword));
			userRepository.save(solutionsManager);

			message = "Operation completed successfully";
			model.addAttribute("message", message);
			return "success";
		}

		model.addAttribute("message", message);
		return "error";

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

		Optional<Supervisor> supervisorOpp = supervisorRepository.findById(supervisorId);
		String message = "Could not complete the operation";

		if (supervisorOpp.isPresent()) {

			Supervisor supervisor = supervisorOpp.get();
			supervisor.setPassword(bCryptPasswordEncoder.encode(startPassword));
			userRepository.save(supervisor);

			message = "Operation completed successfully";
			model.addAttribute("message", message);
			return "success";
		}

		model.addAttribute("message", message);
		return "error";
	}
}