package ddd.wave.controller;

import jakarta.servlet.http.HttpServletRequest;
import ddd.wave.config.FormErrors;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.Principal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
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
import org.springframework.web.server.ResponseStatusException;

import ddd.wave.backgroundtasks.RawReportGeneratorService;
import ddd.wave.backgroundtasks.ReportGeneratorService;
import ddd.wave.bind.EmployeeForm;
import ddd.wave.bind.ProductivityForm;
import ddd.wave.bind.ReportForm;
import ddd.wave.controller.service.BatchEmployeeService;
import ddd.wave.controller.service.TempEmployeeRow;
import ddd.wave.entity.Employee;
import ddd.wave.entity.Productivity;
import ddd.wave.entity.Project;
import ddd.wave.entity.ReportJob;
import ddd.wave.entity.Role;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Supervisor;
import ddd.wave.entity.Task;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.ProductivityRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.ReportJobRepository;
import ddd.wave.repo.RoleRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.SupervisorRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.repo.UserRepository;
import ddd.wave.util.ChartData;
import ddd.wave.util.EmployeeDashboardRow;
import ddd.wave.util.ExcelFileHandler;
import ddd.wave.util.OverallSummary;
import ddd.wave.util.SubTaskStatus;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@Controller
public class SupervisorController {

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.ReportScope reportScope;

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.AccountEmails accounts;


	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.SupervisorScope supervisorScope;


	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.SubtaskTeam subtaskTeam;

	@Autowired
	private ddd.wave.service.SubtaskSupervisors subtaskSupervisors;

	@Autowired
	SubtaskRepository subtaskRepository;

	@Autowired
	EmployeeRepository employeeRepository;

	@Autowired
	BCryptPasswordEncoder bCryptPasswordEncoder;

	@Autowired
	RoleRepository roleRepository;

	@Autowired
	SupervisorRepository supervisorRepository;

	@Autowired
	UserRepository userRepository;

	@Autowired
	ProductivityRepository productivityRepository;

	@Value("${app.users.start.password}")
	private String startPassword;

	@Value("#{'${wave.default.subtaskNames}'.split(',')}")
	private List<String> defaultSubtaskNames;

	@Autowired
	TempEmployeeRow tempEmployeeRow;

	@Autowired
	ProjectRepository projectRepository;

	@Autowired
	TaskRepository taskRepository;

	@Autowired
	private ReportJobRepository reportJobRepository;

	@Autowired
	private ReportGeneratorService reportGeneratorService;

	@Autowired
	private RawReportGeneratorService rawReportGeneratorService;

	@Autowired
	private ProductivityRepository productivityRepo;
	
	@Autowired
	private BatchEmployeeService batchEmployeeService;

	@Autowired
	private ddd.wave.service.TeamDashboard teamDashboard;

	@GetMapping("/supervisor/panel")
	public String viewSupervisorPanel(@org.springframework.web.bind.annotation.ModelAttribute("dashFilter") ddd.wave.service.TeamDashboard.Filter filter, Authentication authentication, Model model) {
		String username = authentication.getName();
		Supervisor supervisor = supervisorRepository.findByUsername(username);
		// Someone with the supervisor role on another kind of account (e.g. a project manager) still gets the
		// team figures for what they oversee; sending them back to /dashboard would go round in a circle.
		Set<Subtask> subtasks = supervisor == null ? Set.of() : supervisor.getSubtasks();

		// Keys/rows (Java 16+ records; use POJOs if needed)
		record ProjectKey(String code, String name) {
		}
		record TaskKey(Long id, String name) {
		}
		record SubtaskRow(Long subtaskId, String subtaskName, String projectCode, String projectName, Long taskId,
				String taskName) {
		}

		// helpers
		java.util.function.Function<java.util.List<String>, String> firstStr = l -> (l != null && !l.isEmpty())
				? l.get(0)
				: null;
		java.util.function.Function<java.util.List<Long>, Long> firstLong = l -> (l != null && !l.isEmpty()) ? l.get(0)
				: null;

		// flatten
		var rows = subtasks.stream()
				.map(s -> new SubtaskRow(s.getId(), s.getSubtaskName(), firstStr.apply(s.getProjectCodes()), // <<— use
																												// codes
						firstStr.apply(s.getProjectNames()), firstLong.apply(s.getTaskIds()),
						firstStr.apply(s.getTaskNames())))
				.sorted(java.util.Comparator.comparing(SubtaskRow::projectName, java.text.Collator.getInstance())
						.thenComparing(SubtaskRow::projectCode, java.text.Collator.getInstance())
						.thenComparing(SubtaskRow::taskName, java.text.Collator.getInstance())
						.thenComparing(r -> String.valueOf(r.taskId()), java.text.Collator.getInstance())
						.thenComparing(SubtaskRow::subtaskName, java.text.Collator.getInstance())
						.thenComparing(r -> String.valueOf(r.subtaskId())))
				.toList();

		// group: Project(code) -> Task(id) -> Subtasks
		Map<ProjectKey, Map<TaskKey, java.util.List<SubtaskRow>>> projectTaskMap = rows.stream()
				.collect(java.util.stream.Collectors.groupingBy(r -> new ProjectKey(r.projectCode(), r.projectName()),
						java.util.LinkedHashMap::new,
						java.util.stream.Collectors.groupingBy(r -> new TaskKey(r.taskId(), r.taskName()),
								java.util.LinkedHashMap::new, java.util.stream.Collectors.toList())));

		model.addAttribute("projectTaskMap", projectTaskMap);
		model.addAttribute("team", teamDashboard.build(authentication, filter));
		return "supervisor-panel";
	}

	@GetMapping("/supervisor/add-employee")
	public String showAddEmployeeForm(Model model, Principal principal, HttpServletRequest request) {
		model.addAttribute("employeeForm", new EmployeeForm());
		assignChoices(model, principal.getName(), isAdminRole(request));
		model.addAttribute("offices", officeScope.choices(principal.getName()));
		return "supervisor-add-employee";
	}

	@Autowired
	private ddd.wave.service.OfficeScope officeScope;

	@Autowired
	private ddd.wave.repo.ProjectAssignmentRepository projectAssignments;
	@Autowired
	private ddd.wave.repo.ProjectRepository allProjects;

	private static boolean isAdminRole(HttpServletRequest request) {
		return request.isUserInRole("ADMIN") || request.isUserInRole("SUPERADMIN");
	}

	/** Open projects this person may put people on: all of them for admins and organisers, otherwise those they oversee. */
	private List<ddd.wave.entity.Project> offeredProjects(String username) {
		Set<Long> atOffice = supervisorScope.officeProjects(username);
		java.util.stream.Stream<ddd.wave.entity.Project> source = atOffice != null ? allProjects.findAllById(atOffice).stream()
				: rights.mayOrganise() ? allProjects.findAll().stream()
				: supervisorScope.subtasksOf(username).stream().flatMap(x -> x.getTasks().stream())
						.flatMap(t -> t.getProjects().stream()).distinct();
		return source.filter(x -> !x.isArchived() && x.isEnabled() && x.getSubTaskStatus() == ddd.wave.util.SubTaskStatus.OPEN
				&& !ddd.wave.config.CompanyActivity.PROJECT.equals(x.getProjectName()))
				.sorted(java.util.Comparator.comparing(x -> String.valueOf(x.getProjectCode()), String.CASE_INSENSITIVE_ORDER)).toList();
	}

	/** One entry in the "only these" list: a whole task ("t:12") or one subtask ("s:40"). */
	public record Limit(String value, String label) {
	}

	private void assignChoices(Model model, String username, boolean admin) {
		List<ddd.wave.entity.Project> offered = offeredProjects(username);
		model.addAttribute("projects", offered);
		model.addAttribute("noSubtasks", offered.isEmpty());
		model.addAttribute("mayLimit", admin);
		List<Limit> limits = new ArrayList<>();
		if (admin) {
			for (Subtask x : subtaskRepository.findAll()) {
				if (!visibleToEmployees(x) || defaultSubtaskNames.contains(x.getSubtaskName())) continue;
				x.getTasks().stream().findFirst().ifPresent(t -> {
					String project = t.getProjects().stream().findFirst().map(ddd.wave.entity.Project::getProjectCode).orElse("");
					if (ddd.wave.config.CompanyActivity.isSharedDowntimeTask(t.getTaskName())) return;
					if (t.getProjects().size() > 1) project = t.getProjects().size() + " projects";
					Limit whole = new Limit("t:" + t.getId(), project + " · " + t.getTaskName() + " (whole task)");
					if (!limits.contains(whole)) limits.add(whole);
					limits.add(new Limit("s:" + x.getId(), project + " · " + t.getTaskName() + " · " + x.getSubtaskName()));
				});
			}
			limits.sort(java.util.Comparator.comparing(Limit::label, String.CASE_INSENSITIVE_ORDER));
		}
		model.addAttribute("limitChoices", limits);
	}

	@PostMapping("/supervisor/add-employee")
	@org.springframework.transaction.annotation.Transactional
	public String handleAddOrUpdateEmployeeForm(@Valid @ModelAttribute("employeeForm") EmployeeForm employeeForm,
			BindingResult result, Model model, org.springframework.security.core.Authentication auth) {

		if (result.hasErrors()) {
			return FormErrors.back(result);
		}

		ddd.wave.util.Office office = officeScope.choices(auth.getName()).stream()
				.filter(o -> o.name().equals(employeeForm.getOffice())).findFirst().orElse(null);
		if (office == null) {
			var own = officeScope.limit(auth.getName());
			return FormErrors.back(employeeForm.getOffice() == null || employeeForm.getOffice().isBlank()
					? "Choose the location (office)." : "You can only add people to " + own + ", your own office.");
		}

		Employee employee;

		// Check if updating
		if (employeeForm.getId() != null) {
			Optional<Employee> employeeOp = employeeRepository.findById(employeeForm.getId());
			if (employeeOp.isEmpty()) {
				return FormErrors.back("Employee not found.");
			}
			employee = employeeOp.get();
			if (!mayHandleEmployee(auth, employee)) {
				return FormErrors.back("That person is not on a subtask you oversee.");
			}
			var own = officeScope.limit(auth.getName());
			if (own != null && employee.getOffice() != null && employee.getOffice() != own) {
				return FormErrors.back("That person belongs to " + employee.getOffice() + ". You can only change " + own + " people.");
			}
		} else if (employeeForm.getId() == null
				&& (userRepository.findByUsername(employeeForm.getEmployeeId()).isPresent()
						|| userRepository.findByEmail(employeeForm.getEmail()).isPresent())) {

			return FormErrors.back("employee with the provided Staff ID or email already exists");

		} else {
			employee = new Employee();
			employee.setPassword(accounts.unusablePassword()); // Only for new employee; the welcome email sets theirs
			employee.setMustChangePassword(true);
		}

		employee.setFullName(employeeForm.getFullName());
		employee.setEmail(employeeForm.getEmail());
		employee.setUsername(employeeForm.getEmployeeId());
		employee.setActive(true);
		employee.setOffice(office);

		// Set default role if not present
		if (employee.getRoles() == null || employee.getRoles().isEmpty()) {
			Role employeeRole = roleRepository.findByName("ROLE_EMPLOYEE");
			if (employeeRole == null) {
				employeeRole = new Role();
				employeeRole.setName("ROLE_EMPLOYEE");
				roleRepository.save(employeeRole);
			}
			Set<Role> roles = new HashSet<>();
			roles.add(employeeRole);
			employee.setRoles(roles);
		}

		boolean admin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN")
				|| a.getAuthority().equals("ROLE_SUPERADMIN"));
		Set<Long> offered = offeredProjects(auth.getName()).stream().map(ddd.wave.entity.Project::getId).collect(Collectors.toSet());
		Set<Long> chosenProjects = new HashSet<>(employeeForm.getProjectIds() == null ? List.of() : employeeForm.getProjectIds());
		chosenProjects.retainAll(offered);
		// "Only these" (admins): a whole task stands for each of its open subtasks.
		java.util.LinkedHashMap<Long, Subtask> limits = new java.util.LinkedHashMap<>();
		if (admin && employeeForm.getLimits() != null) {
			for (String choice : employeeForm.getLimits()) {
				if (!choice.matches("[ts]:\\d{1,18}")) continue;
				Long ref = Long.valueOf(choice.substring(2));
				List<Subtask> found = choice.startsWith("t:") ? subtaskRepository.findByTasks_Id(ref)
						: subtaskRepository.findAllById(List.of(ref));
				found.stream().filter(this::visibleToEmployees).forEach(x -> limits.put(x.getId(), x));
			}
		}
		List<Long> onNow = employeeForm.getId() == null ? List.of()
				: projectAssignments.findByEmployeeId(employee.getId()).stream()
						.map(ddd.wave.entity.ProjectAssignment::getProjectId).toList();
		if (chosenProjects.isEmpty() && limits.isEmpty() && onNow.stream().allMatch(offered::contains)) {
			return FormErrors.back(admin ? "Choose at least one project, task or subtask for this person."
					: "Choose at least one project for this person.");
		}

		List<Subtask> held = employeeForm.getId() == null ? List.of() : subtaskRepository.findByEmployees_Id(employee.getId());
		employeeRepository.save(employee);

		// Downtime everyone has, plus the limits.
		List<Subtask> give = new ArrayList<>(limits.values());
		for (String subtaskName : defaultSubtaskNames) {
			Subtask subtask = subtaskRepository.findBySubtaskName(subtaskName);
			if (subtask != null && !give.contains(subtask)) give.add(subtask);
		}
		long employeeId = employee.getId();
		for (Subtask subtask : give) {
			if (subtask.getEmployees().stream().noneMatch(e -> e.getId() == employeeId)) {
				subtask.getEmployees().add(employee);
				subtaskRepository.save(subtask);
			}
		}
		// An admin's form shows every current limit, so what was taken off the list is removed. Others leave limits alone.
		if (admin) {
			for (Subtask subtask : held) {
				if (!limits.containsKey(subtask.getId()) && visibleToEmployees(subtask)
						&& !defaultSubtaskNames.contains(subtask.getSubtaskName())) {
					subtask.getEmployees().removeIf(e -> e.getId() == employeeId);
					subtaskRepository.save(subtask);
				}
			}
		}
		// Projects: add the new ones, drop the unticked ones among those on offer. Others are not this person's to change.
		for (Long pid : onNow) {
			if (offered.contains(pid) && !chosenProjects.contains(pid)) projectAssignments.deleteByProjectIdAndEmployeeId(pid, employeeId);
		}
		for (Long pid : chosenProjects) {
			if (onNow.contains(pid)) continue;
			ddd.wave.entity.ProjectAssignment a = new ddd.wave.entity.ProjectAssignment();
			a.setProjectId(pid);
			a.setEmployeeId(employeeId);
			a.setAssignedBy(auth.getName());
			a.setAssignedAt(java.time.LocalDateTime.now());
			projectAssignments.save(a);
		}

		model.addAttribute("message", "Employee saved successfully" + (employeeForm.getId() != null ? ""
				: ". " + accounts.welcome(List.of(employee), auth.getName())));
		return "success";
	}

	@GetMapping("/supervisor/edit-employee/{employeeId}")
	public String showEditEmployeeForm(@PathVariable Long employeeId, Model model, org.springframework.security.core.Authentication auth) {
		Optional<Employee> employeeOpt = employeeRepository.findById(employeeId);
		if (employeeOpt.isEmpty()) {
			model.addAttribute("message", "Could not find that employee");
			return "error";
		}

		Employee employee = employeeOpt.get();
		if (!mayHandleEmployee(auth, employee)) return FormErrors.to("/dashboard", "That is outside the subtasks you oversee.");
		EmployeeForm employeeForm = new EmployeeForm();
		employeeForm.setId(employee.getId()); // Set ID for update reference
		employeeForm.setOffice(employee.getOffice() == null ? "" : employee.getOffice().name());
		model.addAttribute("offices", officeScope.choices(auth.getName()));
		employeeForm.setFullName(employee.getFullName());
		employeeForm.setEmail(employee.getEmail());
		employeeForm.setEmployeeId(employee.getUsername());
		employeeForm.setProjectIds(projectAssignments.findByEmployeeId(employee.getId()).stream()
				.map(ddd.wave.entity.ProjectAssignment::getProjectId).toList());
		employeeForm.setLimits(subtaskRepository.findByEmployees_Id(employee.getId()).stream()
				.filter(x -> !defaultSubtaskNames.contains(x.getSubtaskName())).map(x -> "s:" + x.getId()).toList());

		model.addAttribute("employeeForm", employeeForm);
		model.addAttribute("edit", true);
		assignChoices(model, auth.getName(), auth.getAuthorities().stream()
				.anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_SUPERADMIN")));
		return "supervisor-add-employee";
	}

	@Autowired
	private ddd.wave.service.WorkRights rights;

	@GetMapping("/supervisor/view-employees/{subtaskId}")
	public String viewEmployees(@PathVariable Long subtaskId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, @RequestParam(required = false) String q,
			@RequestParam(required = false) String status, Model model, HttpServletRequest request, @RequestParam(name = "range", required = false) String teamRange, org.springframework.security.core.Authentication auth) {
		if (!mayHandleSubtask(auth, subtaskId)) return FormErrors.to("/dashboard", "That is outside the subtasks you oversee.");

		// Fetch the subtask
		Subtask subtask = subtaskRepository.findById(subtaskId)
				.orElseThrow(() -> new IllegalArgumentException("Invalid subtask ID"));

		// Search + filter every employee on the subtask, then page the result.
		String needle = q == null ? "" : q.trim().toLowerCase();
		String st = status == null ? "" : status;
		List<Employee> hits = new ArrayList<>();
		for (Employee e : subtask.getEmployees()) {
			if (e.isArchived()) continue;
			if (st.equals("active") && !e.isActive()) continue;
			if (st.equals("inactive") && e.isActive()) continue;
			if (!needle.isEmpty()) {
				String hay = ((e.getFullName() == null ? "" : e.getFullName()) + " " + e.getUsername() + " "
						+ (e.getEmail() == null ? "" : e.getEmail())).toLowerCase();
				if (!hay.contains(needle)) continue;
			}
			hits.add(e);
		}
		hits.sort((a, b) -> String.valueOf(a.getFullName()).compareToIgnoreCase(String.valueOf(b.getFullName())));

		int pageSize = Math.min(Math.max(size, 10), 100);
		int totalPages = Math.max(1, (int) Math.ceil(hits.size() / (double) pageSize));
		int current = Math.min(Math.max(page, 0), totalPages - 1);
		int fromIdx = current * pageSize;

		model.addAttribute("canDelete", request.isUserInRole("ADMIN") || request.isUserInRole("SUPERADMIN"));
		boolean canManage = request.isUserInRole("ADMIN") || request.isUserInRole("SUPERADMIN");
		model.addAttribute("canManage", canManage);
		model.addAttribute("subtaskOpen", subtask.getSubTaskStatus() != ddd.wave.util.SubTaskStatus.CLOSED);
		subtaskSupervisors.fill(model, subtaskId, org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication());
		if (canManage) {
			java.util.Set<Long> on = subtask.getEmployees().stream().map(Employee::getId).collect(java.util.stream.Collectors.toSet());
			// Search everyone available, but a supervisor only finds people of their own office (plus people not placed in
			// any office yet). Admins and the overall supervisor see everybody.
			boolean everyone = request.isUserInRole("ADMIN") || request.isUserInRole("SUPERADMIN");
			String myOffice = null;
			java.util.Map<Long, java.util.List<String>> placed = java.util.Map.of();
			if (!everyone) {
				Supervisor me = supervisorRepository.findByUsername(auth.getName());
				placed = peopleOffices.all();
				if (me != null && !me.isOverallSupervisor()) {
					if (me.getOffice() != null) myOffice = me.getOffice().name();
					else {
						java.util.List<String> mine = placed.getOrDefault(me.getId(), java.util.List.of());
						if (mine.size() == 1) myOffice = mine.get(0);
					}
				}
			}
			final String office = myOffice;
			final java.util.Map<Long, java.util.List<String>> where = placed;
			model.addAttribute("candidates", employeeRepository.findAll().stream()
					.filter(e -> e.isActive() && !e.isArchived() && !on.contains(e.getId()))
					.filter(e -> {
						if (everyone || office == null) return true;
						String own = e.getOffice() == null ? null : e.getOffice().name();
						if (own != null) return own.equals(office);
						java.util.List<String> offs = where.getOrDefault(e.getId(), java.util.List.of());
						return offs.isEmpty() || offs.contains(office);
					})
					.sorted((x, y) -> String.valueOf(x.getFullName()).compareToIgnoreCase(String.valueOf(y.getFullName())))
					.toList());
		}
		model.addAttribute("subtask", subtask);
		model.addAttribute("employees", hits.subList(Math.min(fromIdx, hits.size()), Math.min(fromIdx + pageSize, hits.size())));
		model.addAttribute("currentPage", current);
		model.addAttribute("totalPages", totalPages);
		model.addAttribute("matchCount", hits.size());
		model.addAttribute("allCount", subtask.getEmployees().stream().filter(e -> !e.isArchived()).count());
		model.addAttribute("activeCount", subtask.getEmployees().stream().filter(e -> e.isActive() && !e.isArchived()).count());
		model.addAttribute("fQ", q == null ? "" : q.trim());
		model.addAttribute("fStatus", st);
		model.addAttribute("pageSize", pageSize);

		subtaskTeam.fill(model, subtask, teamRange);
		return "supervisor-view-employees";
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.ReportScope uploadScope;

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.PeopleOffices peopleOffices;

	@GetMapping("/supervisor/batch-employee-upload")
	public String batchEmployeeUpload(Model model, org.springframework.security.core.Authentication auth) {
		model.addAttribute("projects", offeredProjects(auth.getName()));
		model.addAttribute("offices", officeScope.choices(auth.getName()));
		return "supervisor-batch-employee-upload";
	}

	/** "Full Name", "full_name", "FullName" all read the same. */
	private static String key(String header) {
		return header == null ? "" : header.toLowerCase().replaceAll("[^a-z]", "");
	}

//	@PostMapping("/supervisor/batch-employee-upload")
//	public String handleBatchUpload(@RequestParam("batchFile") MultipartFile file, Model model) {
//		if (file.isEmpty()) {
//			model.addAttribute("message", "Please select a file to upload.");
//			return "supervisor-batch-employee-upload";
//		}
//
//		try (InputStream is = file.getInputStream(); Workbook workbook = new XSSFWorkbook(is)) {
//			Sheet sheet = workbook.getSheetAt(0);
//			if (sheet == null) {
//				model.addAttribute("message", "Excel file has no sheets.");
//				return "error";
//			}
//
//			// ---- 1) Validate header row ----
//			Row header = sheet.getRow(0);
//			if (header == null) {
//				model.addAttribute("message", "Missing header row.");
//				return "error";
//			}
//
//			Map<String, Integer> colIdx = new HashMap<>();
//			for (Cell c : header) {
//				c.setCellType(CellType.STRING); // normalize
//				colIdx.put(c.getStringCellValue().trim(), c.getColumnIndex());
//			}
//
//			List<String> required = List.of("FullName", "EmployeeID", "Email", "SubtaskID", "SubtaskName");
//			List<String> missing = new ArrayList<>();
//			for (String req : required) {
//				if (!colIdx.containsKey(req))
//					missing.add(req);
//			}
//			if (!missing.isEmpty()) {
//				model.addAttribute("message", "Missing required column(s): " + String.join(", ", missing));
//				return "error";
//			}
//
//			// ---- 2) Parse rows ----
//			List<TempEmployeeRow> rows = new ArrayList<>();
//
//			if (sheet.getLastRowNum() >= 101) {
//				model.addAttribute("message", "You can only upload a max of 100 employees per batch");
//				return "error";
//			}
//			for (int i = 1; i <= sheet.getLastRowNum(); i++) {
//				Row row = sheet.getRow(i);
//				if (row == null)
//					continue;
//
//				String fullName = ExcelFileHandler.getCellAsString(row.getCell(colIdx.get("FullName"))).trim();
//				String employeeId = ExcelFileHandler.getCellAsString(row.getCell(colIdx.get("EmployeeID"))).trim();
//				String email = ExcelFileHandler.getCellAsString(row.getCell(colIdx.get("Email"))).trim();
//				String subtaskIdS = ExcelFileHandler.getCellAsString(row.getCell(colIdx.get("SubtaskID"))).trim();
//				String subtaskName = ExcelFileHandler.getCellAsString(row.getCell(colIdx.get("SubtaskName"))).trim();
//
//				// Stop when the whole row is blank
//				if (fullName.isEmpty() && employeeId.isEmpty() && email.isEmpty() && subtaskIdS.isEmpty()
//						&& subtaskName.isEmpty()) {
//					break;
//				}
//
//				TempEmployeeRow ter = new TempEmployeeRow();
//				ter.setFullName(fullName);
//				ter.setEmployeeId(employeeId);
//				ter.setEmail(email);
//				ter.setSubtaskName(subtaskName);
//				ter.setRowNum(i + 1); // 1-based for user-facing messages
//
//				try {
//					ter.setSubtaskId(Long.parseLong(subtaskIdS));
//				} catch (NumberFormatException nfe) {
//					model.addAttribute("message",
//							"Row " + (i + 1) + ": SubtaskID must be a number (format the column as Text/General).");
//					return "error";
//				}
//
//				rows.add(ter);
//			}
//
//			// ---- 3) Your existing row-level validations ----
//			String validationError = validateBatchRows(rows);
//			if (validationError != null) {
//				model.addAttribute("message", validationError);
//				return "error";
//			}
//
//			// ---- 4) Save, with **correct** SubtaskName ↔ SubtaskID check per row ----
//			for (TempEmployeeRow temp : rows) {
//				Optional<Subtask> subtaskOp = subtaskRepository.findById(temp.getSubtaskId());
//				if (subtaskOp.isEmpty()) {
//					model.addAttribute("message",
//							"Row " + temp.getRowNum() + ": No subtask found with ID " + temp.getSubtaskId());
//					return "error";
//				}
//				Subtask subtask = subtaskOp.get();
//
//				String providedName = temp.getSubtaskName();
//				if (providedName == null || providedName.isBlank() || !providedName.equals(subtask.getSubtaskName())) {
//					model.addAttribute("message",
//							"Row " + temp.getRowNum() + ": SubtaskName \"" + providedName
//									+ "\" does not match subtask \"" + subtask.getSubtaskName() + "\" for ID "
//									+ temp.getSubtaskId());
//					return "error";
//				}
//
//				// --- Create Employee ---
//				Employee employee = new Employee();
//				employee.setFullName(temp.getFullName());
//				employee.setUsername(temp.getEmployeeId());
//				employee.setEmail(temp.getEmail());
//				employee.setPassword(bCryptPasswordEncoder.encode(startPassword));
//				employee.setActive(true);
//
//				Role employeeRole = roleRepository.findByName("ROLE_EMPLOYEE");
//				if (employeeRole == null) {
//					employeeRole = new Role();
//					employeeRole.setName("ROLE_EMPLOYEE");
//					roleRepository.save(employeeRole);
//				}
//				employee.setRoles(new HashSet<>(List.of(employeeRole)));
//				employeeRepository.saveAndFlush(employee);
//
//				// --- Default + specific subtasks ---
//				List<Subtask> allsubtasks = new ArrayList<>();
//				for (String defName : defaultSubtaskNames) {
//					Subtask s = subtaskRepository.findBySubtaskName(defName);
//					if (s != null)
//						allsubtasks.add(s);
//				}
//				allsubtasks.add(subtask);
//
//				employee.setSubtasks(allsubtasks);
//				for (Subtask s : allsubtasks) {
//					if (!s.getEmployees().contains(employee)) {
//						s.getEmployees().add(employee);
//					}
//				}
//				employeeRepository.save(employee);
//				subtaskRepository.saveAll(allsubtasks);
//			}
//
//			model.addAttribute("message", "Employees uploaded successfully.");
//			return "success";
//
//		} catch (IOException e) {
//			model.addAttribute("message", "Failed to read file: " + e.getMessage());
//			return "error";
//		}
//	}

	@PostMapping("/supervisor/batch-employee-upload")
	public String handleBatchUpload(@RequestParam("batchFile") MultipartFile file,
			@RequestParam(name = "projectIds", required = false) List<Long> chosen,
			@RequestParam(required = false) String office, Model model,
			org.springframework.security.core.Authentication auth) {
		if (file.isEmpty()) {
			model.addAttribute("message", "Please select a file to upload.");
			return "supervisor-batch-employee-upload";
		}

		try (InputStream is = file.getInputStream(); Workbook workbook = new XSSFWorkbook(is)) {
			ddd.wave.util.Office location = officeScope.choices(auth.getName()).stream()
					.filter(o -> o.name().equals(office)).findFirst().orElse(null);
			if (location == null) {
				return FormErrors.back("Choose the location (office) for the people in this file.");
			}
			Set<Long> allowed = offeredProjects(auth.getName()).stream().map(ddd.wave.entity.Project::getId).collect(Collectors.toSet());
			List<Long> picked = chosen == null ? List.of() : chosen.stream().distinct().toList();
			if (picked.isEmpty()) {
				return FormErrors.back("projectIds", "Choose the project(s) these people will work on.");
			}
			if (!allowed.containsAll(picked)) {
				return FormErrors.back("projectIds", "One of the chosen projects is not yours to assign.");
			}

			// 2) Parse rows (unchanged)
			List<TempEmployeeRow> rows = new ArrayList<>();
			// Every tab with the Full Name, Staff ID and Email columns is read.
			String lacking = null;
			boolean any = false;
			for (Sheet sheet : workbook) {
			Row header = sheet.getRow(0);
			if (header == null) continue;
			Map<String, Integer> byKey = new HashMap<>();
			for (Cell c : header) {
				// read only: changing the cell type blanks text stored inside the cell
				byKey.put(key(ExcelFileHandler.getCellAsString(c)), c.getColumnIndex());
			}
			// Full Name, Staff ID and Email are needed. Older files used FullName / EmployeeID and a SubtaskID column.
			Map<String, Integer> colIdx = new HashMap<>();
			if (byKey.containsKey("fullname")) colIdx.put("FullName", byKey.get("fullname"));
			else if (byKey.containsKey("name")) colIdx.put("FullName", byKey.get("name"));
			for (String k : List.of("staffid", "employeeid", "staffno"))
				if (byKey.containsKey(k) && !colIdx.containsKey("EmployeeID")) colIdx.put("EmployeeID", byKey.get(k));
			for (String k : List.of("email", "emailaddress"))
				if (byKey.containsKey(k) && !colIdx.containsKey("Email")) colIdx.put("Email", byKey.get(k));
			List<String> missing = new ArrayList<>();
			if (!colIdx.containsKey("FullName")) missing.add("Full Name");
			if (!colIdx.containsKey("EmployeeID")) missing.add("Staff ID");
			if (!colIdx.containsKey("Email")) missing.add("Email");
			if (!missing.isEmpty()) {
				if (lacking == null) lacking = String.join(", ", missing);
				continue;
			}
			any = true;
			for (int i = 1; i <= sheet.getLastRowNum(); i++) {
				Row row = sheet.getRow(i);
				if (row == null)
					continue;

				String fullName = ExcelFileHandler.getCellAsString(row.getCell(colIdx.get("FullName"))).trim();
				String employeeId = ExcelFileHandler.getCellAsString(row.getCell(colIdx.get("EmployeeID"))).trim();
				String email = ExcelFileHandler.getCellAsString(row.getCell(colIdx.get("Email"))).trim();

				if (fullName.isEmpty() && employeeId.isEmpty() && email.isEmpty()) {
					break;
				}

				if (employeeId.toUpperCase().startsWith("EXAMPLE")) continue;   // the template's sample rows
				if (fullName.isEmpty() || employeeId.isEmpty() || email.isEmpty()) {
					return FormErrors.back(sheet.getSheetName() + ", row " + (i + 1) + ": fill in the Full Name, Staff ID and Email.");
				}
				if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
					return FormErrors.back(sheet.getSheetName() + ", row " + (i + 1) + ": " + email + " does not look like an email address.");
				}
				TempEmployeeRow ter = new TempEmployeeRow();
				ter.setFullName(fullName);
				ter.setEmployeeId(employeeId);
				ter.setEmail(email);
				ter.setRowNum(i + 1);
				rows.add(ter);
			}
			}
			if (!any) {
				return FormErrors.back("The first row of the sheet must have the column(s): "
						+ (lacking == null ? "Full Name, Staff ID, Email" : lacking) + ". Download the template to start from the right layout.");
			}
			if (rows.size() > 100) {
				return FormErrors.back("You can only upload a max of 100 employees per batch");
			}

			ddd.wave.config.UploadProgress.set(8);
			// 3) Your existing row-level validations (unchanged)
			String validationError = validateBatchRows(rows);
			if (validationError != null) {
				return FormErrors.back(validationError);
			}

			// 4) Batch save via service (fast path)
			try {
				for (Employee made : batchEmployeeService.saveBatch(rows, location)) {
					for (Long pid : picked) {
						ddd.wave.entity.ProjectAssignment a = new ddd.wave.entity.ProjectAssignment();
						a.setProjectId(pid);
						a.setEmployeeId(made.getId());
						a.setAssignedBy(auth.getName());
						a.setAssignedAt(java.time.LocalDateTime.now());
						projectAssignments.save(a);
					}
				}
			} catch (IllegalArgumentException iae) {
				return FormErrors.back(iae.getMessage());
			}

			ddd.wave.config.UploadProgress.set(100);
			model.addAttribute("message", "Employees uploaded successfully.");
			return "success";

		} catch (IOException e) {
			return FormErrors.back("Failed to read file: " + e.getMessage());
		}
	}

	/** The entry form only lists open subtasks that sit under an open project. */
	private boolean visibleToEmployees(Subtask subtask) {
		return subtask.getSubTaskStatus() == ddd.wave.util.SubTaskStatus.OPEN && subtask.getTasks().stream()
				.anyMatch(t -> t.getProjects().stream()
						// leave is open to everyone, so it is never ticked per person
						.anyMatch(p -> p.getSubTaskStatus() == ddd.wave.util.SubTaskStatus.OPEN
								&& !ddd.wave.config.CompanyActivity.PROJECT.equals(p.getProjectName())));
	}

	private String validateBatchRows(List<TempEmployeeRow> rows) {
		// Check duplicates within the file
		// The same person may appear on several rows, one row per subtask.
		Map<String, TempEmployeeRow> people = new HashMap<>();
		Map<String, String> emailOwner = new HashMap<>();
		for (TempEmployeeRow row : rows) {
			TempEmployeeRow first = people.putIfAbsent(row.getEmployeeId(), row);
			if (first != null && !(first.getEmail().equalsIgnoreCase(row.getEmail())
					&& first.getFullName().equalsIgnoreCase(row.getFullName()))) {
				return "Staff ID " + row.getEmployeeId() + " has a different name or email at row " + row.getRowNum()
						+ " than at row " + first.getRowNum() + ".";
			}
			String owner = emailOwner.putIfAbsent(row.getEmail().toLowerCase(), row.getEmployeeId());
			if (owner != null && !owner.equals(row.getEmployeeId())) {
				return "Duplicate email in file: " + row.getEmail() + " at row " + row.getRowNum();
			}
		}

		// Check duplicates in DB
		for (TempEmployeeRow row : rows) {
			if (userRepository.findByUsername(row.getEmployeeId()).isPresent()) {
				return "Staff ID already exists in system: " + row.getEmployeeId() + " at row " + row.getRowNum();
			}
			if (userRepository.findByEmail(row.getEmail()).isPresent()) {
				return "Email already exists in system: " + row.getEmail() + " at row " + row.getRowNum();
			}
		}

		return null; // No errors
	}

	@PostMapping("/supervisor/request-subtaskreport/{subtaskId}")
	public ResponseEntity<Map<String, Object>> requestReport(@PathVariable Long subtaskId,
			@ModelAttribute("reportForm") ReportForm form, org.springframework.security.core.Authentication auth) {

		Map<String, Object> response = new HashMap<>();
		if (!mayHandleSubtask(auth, subtaskId)) {
			response.put("error", "That subtask is outside the ones you oversee.");
			return ResponseEntity.status(403).body(response);
		}

		if (form.getStartDate() == null || form.getEndDate() == null
				|| form.getStartDate().isAfter(form.getEndDate())) {
			response.put("error", "Invalid date range");
			return ResponseEntity.badRequest().body(response);
		}

		ReportJob job = new ReportJob();
		job.setSubtaskId(subtaskId);
		job.setStartDate(form.getStartDate());
		job.setEndDate(form.getEndDate());
		job.setStatus("PENDING");
		job.setCreatedAt(LocalDateTime.now());
		reportJobRepository.save(job);

		reportGeneratorService.generateReportAsync(job.getId(), reportScope.projectLimit(auth));

		response.put("jobId", job.getId());
		return ResponseEntity.ok(response);
	}

	@GetMapping("/supervisor/download-report/{jobId}")
	public void downloadReport(@PathVariable Long jobId, @RequestParam(defaultValue = "xlsx") String format,
			HttpServletResponse response, org.springframework.security.core.Authentication auth) throws IOException {
		ReportJob job = reportJobRepository.findById(jobId).orElse(null);
		if (job == null || !mayHandleSubtask(auth, job.getSubtaskId())) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND, "Report not found.");
			return;
		}

		if (!"DONE".equals(job.getStatus())) {
			response.sendError(HttpServletResponse.SC_BAD_REQUEST, "The report is not ready yet.");
			return;
		}

		File file = new File(job.getFilePath());
		if (!file.exists()) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND, "The report file is missing. Generate it again.");
			return;
		}

		String subtaskName = subtaskRepository.findById(job.getSubtaskId()).map(Subtask::getSubtaskName).orElse("");
		String title = "Employees Summary Report" + (subtaskName.isBlank() ? "" : ": " + subtaskName) + " ("
				+ job.getStartDate() + " to " + job.getEndDate() + ")";
		String base = file.getName().replaceFirst("(?i)\\.xlsx$", "");
		ddd.wave.util.ReportDownloads.stream(file, base, title, format, response);
	}

	@GetMapping("/supervisor/report-status/{jobId}")
	public ResponseEntity<Map<String, Object>> getReportStatus(@PathVariable Long jobId, org.springframework.security.core.Authentication auth) {
		// Only what the page needs: never the server file path.
		return reportJobRepository.findById(jobId).filter(j -> mayHandleSubtask(auth, j.getSubtaskId())).map(j -> {
			Map<String, Object> out = new HashMap<>();
			out.put("id", j.getId());
			out.put("status", j.getStatus());
			out.put("errorMessage", j.getErrorMessage());
			return ResponseEntity.ok(out);
		}).orElse(ResponseEntity.notFound().build());
	}

	@GetMapping("/supervisor/pull-subtaskreport/{subtaskId}")
	public String viewEmployeesReport(@PathVariable Long subtaskId, Model model, org.springframework.security.core.Authentication auth) {
		if (!mayHandleSubtask(auth, subtaskId)) return FormErrors.to("/dashboard", "That is outside the subtasks you oversee.");

		ReportForm reportForm = new ReportForm();
		// Optionally: set default values
		reportForm.setStartDate(LocalDate.now().minusWeeks(1));
		reportForm.setEndDate(LocalDate.now());

		model.addAttribute("reportForm", reportForm);
		model.addAttribute("subtaskId", subtaskId);

		return "supervisor-pull-subtask-report";
	}

	@PostMapping("/supervisor/request-raw-subtaskreport/{subtaskId}")
	public ResponseEntity<Map<String, Object>> requestRawReport(@PathVariable Long subtaskId,
			@ModelAttribute("reportForm") ReportForm form, org.springframework.security.core.Authentication auth) {

		Map<String, Object> response = new HashMap<>();
		if (!mayHandleSubtask(auth, subtaskId)) {
			response.put("error", "That subtask is outside the ones you oversee.");
			return ResponseEntity.status(403).body(response);
		}

		if (form.getStartDate() == null || form.getEndDate() == null
				|| form.getStartDate().isAfter(form.getEndDate())) {
			response.put("error", "Invalid date range");
			return ResponseEntity.badRequest().body(response);
		}

		ReportJob job = new ReportJob();
		job.setSubtaskId(subtaskId);
		job.setStartDate(form.getStartDate());
		job.setEndDate(form.getEndDate());
		job.setStatus("PENDING");
		job.setCreatedAt(LocalDateTime.now());
		reportJobRepository.save(job);

		rawReportGeneratorService.generateRawDataReportAsync(job.getId(), reportScope.projectLimit(auth));

		response.put("jobId", job.getId());
		return ResponseEntity.ok(response);
	}

	@GetMapping("/supervisor/download-raw-report/{jobId}")
	public void downloadRawReport(@PathVariable Long jobId, @RequestParam(defaultValue = "xlsx") String format,
			HttpServletResponse response, org.springframework.security.core.Authentication auth) throws IOException {
		ReportJob job = reportJobRepository.findById(jobId).orElse(null);
		if (job == null || !mayHandleSubtask(auth, job.getSubtaskId())) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND, "Report not found.");
			return;
		}

		if (!"DONE".equals(job.getStatus())) {
			response.sendError(HttpServletResponse.SC_BAD_REQUEST, "The report is not ready yet.");
			return;
		}

		File file = new File(job.getFilePath());
		if (!file.exists()) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND, "The report file is missing. Generate it again.");
			return;
		}

		String subtaskName = subtaskRepository.findById(job.getSubtaskId()).map(Subtask::getSubtaskName).orElse("");
		String title = "Employees Full Report" + (subtaskName.isBlank() ? "" : ": " + subtaskName) + " ("
				+ job.getStartDate() + " to " + job.getEndDate() + ")";
		String base = file.getName().replaceFirst("(?i)\\.xlsx$", "");
		ddd.wave.util.ReportDownloads.stream(file, base, title, format, response);
	}

	@GetMapping("/supervisor/pull-full-subtaskreport/{subtaskId}")
	public String viewEmployeesFullReport(@PathVariable Long subtaskId, Model model, org.springframework.security.core.Authentication auth) {
		if (!mayHandleSubtask(auth, subtaskId)) return FormErrors.to("/dashboard", "That is outside the subtasks you oversee.");

		ReportForm reportForm = new ReportForm();
		// Optionally: set default values
		reportForm.setStartDate(LocalDate.now().minusWeeks(1));
		reportForm.setEndDate(LocalDate.now());

		model.addAttribute("reportForm", reportForm);
		model.addAttribute("subtaskId", subtaskId);

		return "supervisor-pull-full-subtask-report";
	}

	@Autowired
	private ddd.wave.service.ProductivityLogView logView;

	@GetMapping("/supervisor/view-productivity-logs/{employeeId}")
	public String employeeViewProductivityLogs(@PathVariable Long employeeId, Model model, Principal principal,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size,
			@RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) Long project, @RequestParam(required = false) Long subtask,
			@RequestParam(required = false) String perf, @RequestParam(required = false) String notes,
			@RequestParam(required = false) String q, @RequestParam(required = false) String sort, org.springframework.security.core.Authentication auth) {

		Optional<Employee> employeeOp = employeeRepository.findById(employeeId);

		if (employeeOp.isEmpty()) {

			model.addAttribute("message", "employee with provided id not found");
			return "error";
		}
		Employee employee = employeeOp.get();
		if (!mayHandleEmployee(auth, employee)) return FormErrors.to("/dashboard", "That is outside the subtasks you oversee.");
		if (from != null && to != null && from.isAfter(to)) {
			LocalDate t = from; from = to; to = t;
		}
		logView.fill(model, employee, "/supervisor/view-productivity-logs/" + employeeId, true, from, to, project,
				subtask, perf, "1".equals(notes), q, sort, page, size);
		model.addAttribute("logOwner", employee.getFullName() != null && !employee.getFullName().isBlank()
				? employee.getFullName() : employee.getUsername());
		return "employee-productivity-logs";
	}

	@Transactional
	@GetMapping("/supervisor/delete-productivity-log/{logId}")
	public String deleteProductivityLog(@PathVariable Long logId, Model model, org.springframework.security.core.Authentication auth) {
		var opt = productivityRepository.findById(logId);
		if (opt.isEmpty()) {
			model.addAttribute("message", "Productivity log not found");
			return "error";
		}
		Productivity log = opt.get();
		if (!mayHandleLog(auth, log)) return FormErrors.to("/dashboard", "That is outside the subtasks you oversee.");

		// 1) detach from employee
		Employee emp = log.getEmployee();
		emp.getProductivityRecords().remove(log);
		employeeRepository.save(emp);

		// 2) detach from subtask
		Subtask sub = log.getSubtask();
		sub.getProductivities().remove(log);
		subtaskRepository.save(sub);

		// 3) delete the record
		productivityRepository.delete(log);

		model.addAttribute("message", "Productivity log deleted successfully");
		return "success";
	}

	@GetMapping("/supervisor/edit-productivity-log/{logId}")
	public String showEditForm(@PathVariable Long logId, Model model, Principal principal,
			HttpServletResponse response, org.springframework.security.core.Authentication auth) {
		// (cache headers omitted for brevity)

		Productivity log = productivityRepository.findById(logId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Log not found"));
		if (!mayHandleLog(auth, log)) return FormErrors.to("/dashboard", "That is outside the subtasks you oversee.");

		// 1 Build form
		ProductivityForm form = new ProductivityForm();
		form.setDate(log.getDate());
		form.setStartTime(log.getStartTime());
		form.setEndTime(log.getEndTime());
		// form.setBreakTime(log.getBreakTime().toString());
		form.setUnitsCompleted(log.getUnitsCompleted());
		form.setReasonLow(log.getNotes());
		form.setSelectedSubtaskId(log.getSubtask().getId());
		form.setEmployeeId(log.getEmployee().getId());

		// 2️ Figure out the “parent” Task & Project of this subtask:
		// (we assume 1:1 for simplicity)
		Subtask sub = log.getSubtask();
		Task parentTask = sub.getTasks().stream().findFirst()
				.orElseThrow(() -> new IllegalStateException("Subtask no parent task"));
		form.setSelectedTaskId(parentTask.getId());

		Project parentProj = parentTask.getProjects().stream().findFirst()
				.orElseThrow(() -> new IllegalStateException("Task no parent project"));
		form.setSelectedProjectId(parentProj.getId());

		// 3️ Populate dropdown lists
		List<Project> allProjects = projectRepository.findAll().stream()   // closed ones too: old entries can belong to them
				.filter(x -> !x.isArchived() || x.getId().equals(parentProj.getId())).toList();
		List<Task> tasksForProject = taskRepository.findByProjectId(parentProj.getId());
		List<Subtask> subtasksForTask = subtaskRepository.findByTasks_Id(parentTask.getId());

		model.addAttribute("productivityForm", form);
		model.addAttribute("projects", allProjects);
		model.addAttribute("tasks", tasksForProject);
		model.addAttribute("subtasks", subtasksForTask);
		model.addAttribute("editMode", true);
		model.addAttribute("logId", logId);
		model.addAttribute("defaultSubtaskNames", defaultSubtaskNames);

		return "supervisor-edit-productivity-log";
	}

	@PostMapping("/supervisor/edit-productivity-log/{logId}")
	public String processEdit(@PathVariable Long logId, @ModelAttribute ProductivityForm productivityForm, Model model,
			Principal principal, org.springframework.security.core.Authentication auth) {

		Optional<Productivity> opt = productivityRepository.findById(logId);
		if (opt.isEmpty()) {
			return FormErrors.back("Log not found");
		}
		Productivity log = opt.get();
		if (!mayHandleLog(auth, log)) return FormErrors.back("That log is outside the subtasks you oversee.");

		// re-run all your usual validations (times, break, reasonLow, etc.)
		// (you can extract that into a private validate(...) method)

		// Time off for breaks = what lay between the old start and end but was not worked.
		long breakMinutes = Math.max(0,
				Productivity.minutesBetween(log.getStartTime(), log.getEndTime()) - log.workedMinutes());
		if (productivityForm.getStartTime() == null || productivityForm.getEndTime() == null
				|| productivityForm.getDate() == null) {
			return FormErrors.back("Date, start time and end time are all needed.");
		}
		Duration now = Duration.between(productivityForm.getStartTime(), productivityForm.getEndTime());
		if (now.isNegative()) {
			now = now.plusHours(24);
		}
		now = now.minusMinutes(breakMinutes);
		if (now.isZero() || now.isNegative() || productivityForm.getUnitsCompleted() < 0) {
			return FormErrors.back(
					"The time between start and end must be longer than the recorded break, and units cannot be negative.");
		}

		// apply changes
		log.setDate(productivityForm.getDate());
		log.setStartTime(productivityForm.getStartTime());
		log.setEndTime(productivityForm.getEndTime());
		// log.setBreakTime(LocalTime.parse(productivityForm.getBreakTime()));
		log.setUnitsCompleted(productivityForm.getUnitsCompleted());
		log.setNotes(productivityForm.getReasonLow());

		log.setDuration(now);

		productivityRepository.save(log);

		model.addAttribute("message", "Productivity edited successfully");
		return "success";
	}

	@GetMapping("/supervisor/view-subtask-dashboard-classic/{subtaskId}")
	public String subtaskAnalytics(@PathVariable Long subtaskId, @ModelAttribute("reportForm") ReportForm form,
			Model model, org.springframework.security.core.Authentication auth) {
		if (!mayHandleSubtask(auth, subtaskId)) return FormErrors.to("/dashboard", "That is outside the subtasks you oversee.");

		Subtask subtask = subtaskRepository.findById(subtaskId)
				.orElseThrow(() -> new IllegalArgumentException("Invalid subtask ID"));

		List<Employee> employees = Optional.ofNullable(subtask.getEmployees()).orElseGet(List::of);

		// Dates (default last 7 days)
		LocalDate end = (form != null && form.getEndDate() != null) ? form.getEndDate() : LocalDate.now();
		LocalDate start = (form != null && form.getStartDate() != null) ? form.getStartDate() : end.minusDays(6);
		if (start.isAfter(end)) {
			LocalDate t = start;
			start = end;
			end = t;
		}

		// Day list (inclusive)
		List<LocalDate> periodDays = start.datesUntil(end.plusDays(1)).toList();

		// Bulk fetch (faster)
		List<Productivity> allRecords = productivityRepo.findBySubtaskIdAndDateBetween(subtask.getId(), start, end);

		// Group by employee username (String)
		Map<String, List<Productivity>> byEmployee = allRecords.stream()
				.filter(p -> p.getEmployee() != null && p.getEmployee().getUsername() != null).collect(Collectors
						.groupingBy(p -> p.getEmployee().getUsername(), LinkedHashMap::new, Collectors.toList()));

		// Label map
		Map<String, String> employeeLabels = employees.stream().filter(Objects::nonNull)
				.collect(Collectors.toMap(Employee::getUsername,
						e -> Optional.ofNullable(e.getFullName()).filter(s -> !s.isBlank()).orElse(e.getUsername()),
						(a, b) -> a, LinkedHashMap::new));

		// IMPORTANT: target is UNITS PER HOUR (hourly target)
		int hourlyTarget = subtask.isMeasured(allRecords.stream().mapToLong(Productivity::getUnitsCompleted).sum())
				? subtask.getTargetProductivity() : 0; // leave/downtime/hours-only: no target

		List<EmployeeDashboardRow> rows = new ArrayList<>();
		long overallUnits = 0L;
		long overallDurationHours = 0L;
		double overallExpectedTargetUnits = 0.0;
		int totalAttendanceDays = 0;

		// Per-day total units across all employees
		Map<LocalDate, Long> unitsByDayAll = new LinkedHashMap<>();
		for (LocalDate d : periodDays)
			unitsByDayAll.put(d, 0L);

		for (Employee emp : employees) {
			String username = (emp != null) ? emp.getUsername() : null;
			List<Productivity> records = (username == null) ? List.of() : byEmployee.getOrDefault(username, List.of());

			long totalUnits = records.stream().mapToLong(Productivity::getUnitsCompleted).sum();

			// Use stored Duration when present; otherwise derive from start/end; sum HOURS
			long totalDurationHours = records.stream().map(p -> {
				Duration d = p.getDuration();
				if (d != null && !d.isNegative() && !d.isZero())
					return d;
				if (p.getStartTime() != null && p.getEndTime() != null) {
					long mins = Productivity.minutesBetween(p.getStartTime(), p.getEndTime());
					return Duration.ofMinutes(Math.max(0, mins));
				}
				return Duration.ZERO;
			}).mapToLong(Duration::toHours).sum();

			int daysAttended = (int) records.stream().map(Productivity::getDate).filter(Objects::nonNull)
					.collect(Collectors.toSet()).size();

			double expectedTargetUnits = hourlyTarget * (double) totalDurationHours;

			double performancePct = expectedTargetUnits <= 0 ? 0.0 : (totalUnits * 100.0) / expectedTargetUnits;

			double avgUnitsPerHour = totalDurationHours <= 0 ? 0.0 : (double) totalUnits / (double) totalDurationHours;

			double avgDailyTimeHours = daysAttended == 0 ? 0.0 : (double) totalDurationHours / (double) daysAttended;

			String remark = (performancePct < 80.0) ? "Below Target"
					: (performancePct >= 100.0) ? "Excellent" : "Meets Target";

			rows.add(new EmployeeDashboardRow(null,
					employeeLabels.getOrDefault(username, "Employee: " + (username == null ? "N/A" : username)),
					totalUnits, totalDurationHours, daysAttended, hourlyTarget, expectedTargetUnits,
					round(performancePct), round(avgUnitsPerHour), round(avgDailyTimeHours), remark));

			overallUnits += totalUnits;
			overallDurationHours += totalDurationHours;
			overallExpectedTargetUnits += expectedTargetUnits;
			totalAttendanceDays += daysAttended;

			// Per-day totals
			Map<LocalDate, Long> empUnitsByDay = records.stream().filter(r -> r.getDate() != null).collect(Collectors
					.groupingBy(Productivity::getDate, Collectors.summingLong(Productivity::getUnitsCompleted)));

			for (LocalDate d : periodDays) {
				long units = empUnitsByDay.getOrDefault(d, 0L);
				unitsByDayAll.put(d, unitsByDayAll.get(d) + units);
			}
		}

		double overallPerfPct = overallExpectedTargetUnits <= 0 ? 0.0
				: (overallUnits * 100.0) / overallExpectedTargetUnits;

		OverallSummary overall = new OverallSummary(overallUnits, overallDurationHours, // now HOURS
				0L, // overallBreak (unused)
				(long) Math.round(overallExpectedTargetUnits), // show as long for KPI
				round(overallPerfPct), employees.size(), totalAttendanceDays);

		ChartData charts = new ChartData(rows.stream().map(EmployeeDashboardRow::employeeLabel).toList(),
				rows.stream().map(EmployeeDashboardRow::totalUnits).map(Long::valueOf).toList(),
				rows.stream().map(EmployeeDashboardRow::performancePct).toList(),
				rows.stream().map(EmployeeDashboardRow::avgUnitsPerHour).toList(), // changed: rate not minutes
				periodDays.stream().map(LocalDate::toString).toList(),
				periodDays.stream().map(d -> unitsByDayAll.getOrDefault(d, 0L)).toList(),
				rows.stream().map(EmployeeDashboardRow::avgDailyTimeHours).toList() // extra for UI
		);

		model.addAttribute("subtask", subtask);
		model.addAttribute("rows", rows);
		model.addAttribute("overall", overall);
		model.addAttribute("charts", charts);
		model.addAttribute("startDate", start);
		model.addAttribute("endDate", end);

		return "supervisor-view-subtask-dashboard";
	}

	/** round to 2dp */
	private static double round(double v) {
		return new java.math.BigDecimal(v).setScale(2, java.math.RoundingMode.HALF_UP).doubleValue();
	}

	@GetMapping("/supervisor/toggle-employee/{employeeId}")
	public String enableDisableEmployee(Model model, @PathVariable Long employeeId, org.springframework.security.core.Authentication auth) {

		Optional<Employee> emplyeeOpp = employeeRepository.findById(employeeId);
		String message = "Could not complete the operation";

		if (emplyeeOpp.isPresent() && !mayHandleEmployee(auth, emplyeeOpp.get())) {
			return FormErrors.to("/dashboard", "That is outside the subtasks you oversee.");
		}
		if (emplyeeOpp.isPresent()) {

			Employee employee = emplyeeOpp.get();
			employee.setActive(!employee.isActive());
			userRepository.save(employee);

			message = "Operation completed successfully";
			model.addAttribute("message", message);
			return "success";
		}

		model.addAttribute("message", "Operation completed successfully");
		return "error";

	}

	@GetMapping("/supervisor/reset-employee/{employeeId}")
	public String resetSupervisor(Model model, @PathVariable Long employeeId) {

		// The new password is generated or typed on the reset page and shown there once.
		return "redirect:/manage/reset-password?userId=" + employeeId;
	}

	// ---- Who may handle whom: admins and managers anyone; a supervisor only what they oversee (as /people/{id} does) ----

	private boolean seesEveryone(org.springframework.security.core.Authentication a) {
		return a != null && a.getAuthorities().stream().anyMatch(g -> g.getAuthority().equals("ROLE_ADMIN")
				|| g.getAuthority().equals("ROLE_SUPERADMIN") || g.getAuthority().equals("ROLE_MANAGER"));
	}

	private boolean mayHandleSubtask(org.springframework.security.core.Authentication a, Long subtaskId) {
		return a != null && subtaskId != null && ((seesEveryone(a) && officeScope.narrowed(a.getName()) == null)
				|| supervisorScope.oversees(a.getName(), subtaskId));
	}

	private boolean mayHandleEmployee(org.springframework.security.core.Authentication a, Employee e) {
		if (a == null || e == null) return false;
		if (!ddd.wave.service.OfficeScope.within(officeScope.narrowed(a.getName()), e)) return false;
		if (seesEveryone(a) && officeScope.narrowed(a.getName()) == null) return true;
		var mine = supervisorScope.subtasksOf(a.getName()).stream().map(Subtask::getId)
				.collect(java.util.stream.Collectors.toSet());
		if (supervisorScope.projectPeople(a.getName()).contains(e.getId())) return true;
		return e.getSubtasks().stream().anyMatch(sub -> mine.contains(sub.getId()) && sub.getTasks().stream()
				.anyMatch(t -> !ddd.wave.config.CompanyActivity.isSharedDowntimeTask(t.getTaskName())));
	}

	private boolean mayHandleLog(org.springframework.security.core.Authentication a, Productivity log) {
		return mayHandleEmployee(a, log.getEmployee())
				|| (log.getSubtask() != null && mayHandleSubtask(a, log.getSubtask().getId()) && log.getSubtask().getTasks()
						.stream().anyMatch(t -> !ddd.wave.config.CompanyActivity.isSharedDowntimeTask(t.getTaskName())));
	}
}
