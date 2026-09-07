package ddd.wave.controller;

/*
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import ddd.wave.entity.Admin;
import ddd.wave.entity.Client;
import ddd.wave.entity.Employee;
import ddd.wave.entity.Productivity;
import ddd.wave.entity.Project;
import ddd.wave.entity.ProjectManager;
import ddd.wave.entity.Role;
import ddd.wave.entity.SolutionsManager;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Supervisor;
import ddd.wave.entity.Task;
import ddd.wave.repo.ClientRepository;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.ProductivityRepository;
import ddd.wave.repo.ProjectManagerRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.RoleRepository;
import ddd.wave.repo.SolutionsManagerRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.SupervisorRepository;
import ddd.wave.repo.TargetLevelRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.repo.UserRepository;
import ddd.wave.service.ProjectBatchUploadService;
import ddd.wave.service.ProjectCloneService;
import ddd.wave.util.Office;
import ddd.wave.util.ServiceLine;
import ddd.wave.util.SubTaskStatus;
import ddd.wave.util.UnitType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Controller*/
public class Tester {
	/*
	 * @Autowired UserRepository userRepository;
	 * 
	 * @Autowired RoleRepository roleRepository;
	 * 
	 * @Autowired ClientRepository clientRepository;
	 * 
	 * @Autowired ProjectRepository projectRepository;
	 * 
	 * @Autowired TaskRepository taskRepository;
	 * 
	 * @Autowired SubtaskRepository subtaskRepository;
	 * 
	 * @Autowired SupervisorRepository supervisorRepository;
	 * 
	 * @Autowired EmployeeRepository employeeRepository;
	 * 
	 * @Autowired BCryptPasswordEncoder bCryptPasswordEncoder;
	 * 
	 * @Autowired ProjectManagerRepository projectManagerRepository;
	 * 
	 * @Autowired ProductivityRepository productivityRepository;
	 * 
	 * @PersistenceContext private EntityManager entityManager;
	 * 
	 * @Autowired private SolutionsManagerRepository solutionsManagerRepository;
	 * 
	 * @Autowired private ProjectBatchUploadService batchService;
	 * 
	 * @Autowired private ProjectCloneService projectCloneService;
	 * 
	 * @Autowired private TargetLevelRepository targetLevelRepository;
	 * 
	 * @Value("${app.users.start.password}") private String startPassword;
	 * 
	 * @Value("${default.project.manager.fullname}") private String
	 * defaultPmFullname;
	 * 
	 * @Value("${default.project.manager.username}") private String
	 * defaultPmUsername;
	 * 
	 * @Value("${default.project.manager.email}") private String defaultPmEmail;
	 * 
	 * @Value("${default.project.manager.startpassword}") private String
	 * defaultPmStartPassword;
	 * 
	 * @Value("${default.supervisor.fullname}") private String
	 * defaultSupervisorFullname;
	 * 
	 * @Value("${default.supervisor.username}") private String
	 * defaultSupervisorUsername;
	 * 
	 * @Value("${default.supervisor.email}") private String defaultSupervisorEmail;
	 * 
	 * @Value("${default.supervisor.startpassword}") private String
	 * defaultSupervisorStartPassword;
	 * 
	 * @Value("${default.task.name}") private String defaultTaskName;
	 * 
	 * @Value("#{'${wave.default.subtaskNames}'.split(',')}") private List<String>
	 * defaultSubtaskNames;
	 * 
	 * @GetMapping("/tt/add") public void tester() { // do your seeding here, inside
	 * a single transaction addClient(); addProjectManager();
	 * addSolutionsManagers(); addSupervisor(); addProject(); addTask();
	 * addSubtask(); addEmployees(); }
	 * 
	 * public void addClient() { for (int i = 0; i < 200; i++) { String code = i +
	 * "CODE"; if (clientRepository.findByClientCode(code).isPresent()) { //
	 * optionally update other fields here if you want an upsert continue; } Client
	 * client = new Client(); client.setClientCode(code);
	 * client.setClientName("Client " + i); client.setCompanyName("Company " + i);
	 * client.setEmail("client" + i + "@client.com"); clientRepository.save(client);
	 * } }
	 * 
	 * public void addProjectManager() { Role projectManagerRole =
	 * roleRepository.findByName("ROLE_MANAGER"); if (projectManagerRole == null) {
	 * projectManagerRole = new Role(); projectManagerRole.setName("ROLE_MANAGER");
	 * roleRepository.save(projectManagerRole); }
	 * 
	 * for (int i = 0; i < 200; i++) { String email = "projectmanager" + i +
	 * "@projectmanager.com"; String username = "pm" + i;
	 * 
	 * // Skip if email OR username exists if
	 * (projectManagerRepository.findByEmail(email) != null ||
	 * projectManagerRepository.findByUsername(username).isPresent()) { continue; }
	 * 
	 * ProjectManager pm = new ProjectManager();
	 * pm.setPassword(bCryptPasswordEncoder.encode(startPassword));
	 * pm.setEmail(email); pm.setFullName("pm" + i); pm.setUsername(username);
	 * pm.setRoles(new HashSet<>(List.of(projectManagerRole)));
	 * 
	 * projectManagerRepository.save(pm); } }
	 * 
	 * public void addSupervisor() {
	 * 
	 * for (int i = 0; i < 200; i++) {
	 * 
	 * Supervisor supervisor = new Supervisor();
	 * supervisor.setPassword(bCryptPasswordEncoder.encode(startPassword));
	 * supervisor.setEmail("supervisor" + i + "@supervisor.com");
	 * supervisor.setFullName("supervisor" + i); supervisor.setUsername("supervisor"
	 * + i);
	 * 
	 * Role supervisorRole = roleRepository.findByName("ROLE_SUPERVISOR"); if
	 * (supervisorRole == null) { supervisorRole = new Role();
	 * supervisorRole.setName("ROLE_SUPERVISOR");
	 * roleRepository.save(supervisorRole); } //
	 * supervisor.setRoles(Set.of(supervisorRole)); supervisor.setRoles(new
	 * HashSet<>(Arrays.asList(supervisorRole)));
	 * supervisorRepository.save(supervisor); }
	 * 
	 * }
	 * 
	 * public void addSolutionsManagers() {
	 * 
	 * for (int i = 0; i < 200; i++) {
	 * 
	 * SolutionsManager solutionsManager = new SolutionsManager();
	 * solutionsManager.setPassword(bCryptPasswordEncoder.encode(startPassword));
	 * solutionsManager.setEmail("sm" + i + "@solutions.com");
	 * solutionsManager.setFullName("sm" + i); solutionsManager.setUsername("sm" +
	 * i);
	 * 
	 * Role solutionsManagerRole = roleRepository.findByName("ROLE_SOLUTIONS"); if
	 * (solutionsManagerRole == null) { solutionsManagerRole = new Role();
	 * solutionsManagerRole.setName("ROLE_SOLUTIONS");
	 * roleRepository.save(solutionsManagerRole); } //
	 * solutionsManager.setRoles(Set.of(solutionsManagerRole));
	 * solutionsManager.setRoles(new
	 * HashSet<>(Arrays.asList(solutionsManagerRole)));
	 * 
	 * solutionsManagerRepository.save(solutionsManager); }
	 * 
	 * }
	 * 
	 * public void addEmployees() { // simulating getting all subtasks List<Subtask>
	 * allsubtasks = subtaskRepository.findAll(); List<Long> subtaskIds = new
	 * ArrayList<>();
	 * 
	 * for (Subtask s : allsubtasks) { subtaskIds.add(s.getId()); }
	 * 
	 * for (int i = 0; i < 200; i++) {
	 * 
	 * Employee employee = new Employee();
	 * employee.setPassword(bCryptPasswordEncoder.encode(startPassword)); // Only
	 * for new employee
	 * 
	 * employee.setFullName("emp" + i); employee.setEmail("emp" + i + "@emp.com");
	 * employee.setUsername("emp" + i); employee.setActive(true);
	 * 
	 * // Set default role if not present if (employee.getRoles() == null ||
	 * employee.getRoles().isEmpty()) { Role employeeRole =
	 * roleRepository.findByName("ROLE_EMPLOYEE"); if (employeeRole == null) {
	 * employeeRole = new Role(); employeeRole.setName("ROLE_EMPLOYEE");
	 * roleRepository.save(employeeRole); } Set<Role> roles = new HashSet<>();
	 * roles.add(employeeRole); employee.setRoles(roles); }
	 * 
	 * // Fetch subtasks chosen from form List<Subtask> selectedSubtasks =
	 * subtaskRepository.findAllById(subtaskIds);
	 * 
	 * // Add default subtasks for (String subtaskName : defaultSubtaskNames) {
	 * Subtask subtask = subtaskRepository.findBySubtaskName(subtaskName); if
	 * (subtask != null && !selectedSubtasks.contains(subtask)) {
	 * selectedSubtasks.add(subtask); } }
	 * 
	 * // Assign new subtasks to the employee
	 * employee.setSubtasks(selectedSubtasks);
	 * 
	 * // Add the employee to each subtask's employee list for (Subtask subtask :
	 * selectedSubtasks) { if (!subtask.getEmployees().contains(employee)) {
	 * subtask.getEmployees().add(employee); } }
	 * 
	 * // Save employee first employeeRepository.save(employee);
	 * 
	 * // Save subtasks (updates join table)
	 * subtaskRepository.saveAll(selectedSubtasks); } }
	 * 
	 * public void addProject() {
	 * 
	 * List<Client> clients = clientRepository.findAll(); for (int i = 0; i < 200;
	 * i++) {
	 * 
	 * Client client = clients.get(new Random().nextInt(clients.size()));
	 * 
	 * Project project = new Project();
	 * 
	 * project.setProjectCode(i + "CODE"); project.setProjectName("PR" + i);
	 * project.setOffice(Office.NBO); project.setServiceLine(ServiceLine.ADAPTIVE);
	 * project.setSubTaskStatus(SubTaskStatus.OPEN); project.setClient(client);
	 * 
	 * // Find or create the Project Down Time task Task task =
	 * taskRepository.findByTaskName(defaultTaskName).orElseGet(() -> { Task newTask
	 * = new Task(); newTask.setTaskName(defaultTaskName); return
	 * taskRepository.save(newTask); });
	 * 
	 * // Safely link the project to the task (only once) if
	 * (!project.getTasks().contains(task)) { project.getTasks().add(task); }
	 * 
	 * // Save the project once projectRepository.save(project);
	 * 
	 * // Find or create default Project Manager ProjectManager manager =
	 * projectManagerRepository.findByUsername("DddDefaultPm").orElseGet(() -> {
	 * ProjectManager pm = new ProjectManager(); pm.setFullName(defaultPmFullname);
	 * pm.setEmail(defaultPmEmail); pm.setUsername(defaultPmUsername);
	 * pm.setPassword(bCryptPasswordEncoder.encode(defaultPmStartPassword));
	 * 
	 * Role pmRole = roleRepository.findByName("ROLE_MANAGER"); if (pmRole == null)
	 * { pmRole = new Role(); pmRole.setName("ROLE_MANAGER");
	 * roleRepository.save(pmRole); } pm.setRoles(new HashSet<>(List.of(pmRole)));
	 * return projectManagerRepository.save(pm); });
	 * 
	 * if (manager.getTasks() == null) { manager.setTasks(new HashSet<>()); } if
	 * (!manager.getTasks().contains(task)) { manager.getTasks().add(task); }
	 * 
	 * if (task.getManagers() == null) { task.setManagers(new HashSet<>()); } if
	 * (!task.getManagers().contains(manager)) { task.getManagers().add(manager); }
	 * 
	 * // Save manager only (don’t resave task separately for join table)
	 * projectManagerRepository.save(manager);
	 * 
	 * Role supervisorRole = roleRepository.findByName("ROLE_SUPERVISOR"); if
	 * (supervisorRole == null) { supervisorRole = new Role();
	 * supervisorRole.setName("ROLE_SUPERVISOR");
	 * roleRepository.save(supervisorRole); }
	 * 
	 * Supervisor defaultSupervisor =
	 * supervisorRepository.findByUsername("DddDefaultSupervisor"); if
	 * (defaultSupervisor == null) { Supervisor sup = new Supervisor();
	 * sup.setFullName(defaultSupervisorFullname);
	 * sup.setEmail(defaultSupervisorEmail);
	 * sup.setUsername(defaultSupervisorUsername);
	 * sup.setPassword(bCryptPasswordEncoder.encode(defaultSupervisorStartPassword))
	 * ; sup.setRoles(new HashSet<>(List.of(supervisorRole))); defaultSupervisor =
	 * supervisorRepository.save(sup); }
	 * 
	 * for (String subtaskName : defaultSubtaskNames) { Subtask subtask =
	 * subtaskRepository.findBySubtaskName(subtaskName); if (subtask == null) {
	 * subtask = new Subtask(); subtask.setSubtaskName(subtaskName);
	 * subtask.setUnitType(UnitType.HOURS);
	 * subtask.setSubTaskStatus(SubTaskStatus.OPEN);
	 * subtask.setTargetProductivity(60); subtask.setUpperBoundProductivity(61);
	 * subtask.setTargetLevel("Not Managed"); subtask =
	 * subtaskRepository.save(subtask); }
	 * 
	 * // Link subtask to the Project Down Time task if not already linked if
	 * (!task.getSubtasks().contains(subtask)) { task.getSubtasks().add(subtask); }
	 * 
	 * if (!subtask.getTasks().contains(task)) { subtask.getTasks().add(task); }
	 * 
	 * // Link subtask to default supervisor if not already linked if
	 * (!subtask.getSupervisors().contains(defaultSupervisor)) {
	 * subtask.getSupervisors().add(defaultSupervisor); }
	 * 
	 * if (!defaultSupervisor.getSubtasks().contains(subtask)) {
	 * defaultSupervisor.getSubtasks().add(subtask); }
	 * 
	 * subtaskRepository.save(subtask); }
	 * 
	 * supervisorRepository.save(defaultSupervisor); taskRepository.save(task); } }
	 * 
	 * public void addTask() { // pull projects once outside the loop to avoid
	 * repeated flush triggers List<Project> projectList =
	 * projectRepository.findAll();
	 * 
	 * // pull managers once as well (unless you need to vary per iteration)
	 * List<ProjectManager> managers = projectManagerRepository.findAll();
	 * 
	 * for (int i = 0; i < 200; i++) { Project project = projectList.get(new
	 * Random().nextInt(projectList.size()));
	 * 
	 * // 1) create & SAVE the Task FIRST so it’s managed Task task = new Task();
	 * task.setTaskName("Task" + i); task = taskRepository.save(task);
	 * 
	 * // 2) now set relationships task.getProjects().add(project);
	 * project.getTasks().add(task);
	 * 
	 * for (ProjectManager pm : managers) { task.getManagers().add(pm);
	 * pm.getTasks().add(task); }
	 * 
	 * // 3) save owning side (often enough to just save task)
	 * taskRepository.save(task); projectRepository.save(project);
	 * projectManagerRepository.saveAll(managers); } }
	 * 
	 * public void addSubtask() {
	 * 
	 * List<Task> taskList = taskRepository.findAll();
	 * 
	 * List<Supervisor> supervisorList = supervisorRepository.findAll();
	 * 
	 * List<Long> supervisorIds = new ArrayList<>();
	 * 
	 * for (Supervisor s : supervisorList) { supervisorIds.add(s.getId()); }
	 * 
	 * for (int i = 0; i < 200; i++) {
	 * 
	 * Task task = taskList.get(new Random().nextInt(taskList.size()));
	 * 
	 * Set<Supervisor> supervisors = new
	 * HashSet<>(supervisorRepository.findAllById(supervisorIds)); Subtask subtask;
	 * 
	 * subtask = new Subtask();
	 * 
	 * subtask.setSubtaskName("Subtask" + i); subtask.setUnitType(UnitType.HOURS);
	 * subtask.setSubTaskStatus(SubTaskStatus.OPEN);
	 * 
	 * // Ensure collections are mutable if (subtask.getTasks() == null)
	 * subtask.setTasks(new HashSet<>()); if (subtask.getSupervisors() == null)
	 * subtask.setSupervisors(new HashSet<>());
	 * 
	 * // ===== Replace SUPERVISORS (remove old, set new) ===== Set<Supervisor>
	 * oldSupers = new HashSet<>(subtask.getSupervisors()); // snapshot before we
	 * mutate
	 * 
	 * // 1) detach from old supervisors that are not in the new selection for
	 * (Supervisor old : oldSupers) { if (!supervisors.contains(old)) {
	 * old.getSubtasks().remove(subtask); // inverse side } }
	 * 
	 * // 2) replace on the owning side subtask.getSupervisors().clear();
	 * subtask.getSupervisors().addAll(supervisors);
	 * 
	 * // 3) attach to new supervisors (inverse side) for (Supervisor s :
	 * supervisors) { s.getSubtasks().add(subtask); }
	 * 
	 * // ===== Replace TASKS with exactly the one from the form ===== Set<Task>
	 * oldTasks = new HashSet<>(subtask.getTasks()); for (Task tOld : oldTasks) { if
	 * (!Objects.equals(tOld.getId(), task.getId())) {
	 * tOld.getSubtasks().remove(subtask); // inverse side } }
	 * subtask.getTasks().clear(); subtask.getTasks().add(task);
	 * task.getSubtasks().add(subtask);
	 * 
	 * subtask.setIsTargetsManaged(false); subtask.setTargetLevel(null);
	 * subtask.setTargetProductivity(20); subtask.setUpperBoundProductivity(200);
	 * 
	 * // Save subtask and related entities subtaskRepository.save(subtask);
	 * 
	 * // maintain bidirectional relationships task.getSubtasks().add(subtask);
	 * taskRepository.save(task);
	 * 
	 * for (Supervisor supervisor : supervisors) {
	 * supervisor.getSubtasks().add(subtask); }
	 * supervisorRepository.saveAll(supervisors); } }
	 * 
	 * @GetMapping("/tt/add-admin") public String addAdmin() {
	 * 
	 * for (int i = 0; i < 200; i++) { Admin admin = new Admin();
	 * 
	 * admin.setPassword(bCryptPasswordEncoder.encode(startPassword));
	 * admin.setActive(true); admin.setEmail("admin" + i + "@admin.com");
	 * admin.setFullName("admin" + i); admin.setUsername("admin" + i);
	 * 
	 * Role role = new Role(); role.setName("ROLE_ADMIN"); if
	 * (roleRepository.findByName("ADMIN") == null) { roleRepository.save(role); }
	 * 
	 * Set<Role> n = new HashSet<>(Arrays.asList(role)); admin.setRoles(n);
	 * 
	 * userRepository.save(admin); } return "success"; }
	 * 
	 * @GetMapping("/tt/add-productivity") public String addProductivityLog() {
	 * 
	 * List<Subtask> subtaskList=subtaskRepository.findAll();
	 * 
	 * List<Employee>employeeList=employeeRepository.findAll();
	 * 
	 * for (int i = 0; i < 100; i++) {
	 * 
	 * 
	 * Productivity entry = new Productivity(); entry.setDate(LocalDate.now());
	 * 
	 * entry.setEmployee(employeeList.get(122)); entry.setNotes("");
	 * entry.setSubtask(subtaskList.get(122));
	 * 
	 * entry.setStartTime(LocalTime.now());
	 * entry.setEndTime(LocalTime.now().plusHours(2)); entry.setUnitsCompleted(300);
	 * entry.setDuration(Duration.ZERO);
	 * entry.setAffectedSubtaskId(subtaskList.get(122).getId());
	 * entry.setAffectedTaskId(subtaskList.get(122).getId());
	 * productivityRepository.save(entry); } return "success"; }
	 */
}