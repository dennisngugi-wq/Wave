package ddd.wave.controller;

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

	@GetMapping("/supervisor/panel")
	public String viewSupervisorPanel(Authentication authentication, Model model) {
		String username = authentication.getName();
		Supervisor supervisor = supervisorRepository.findByUsername(username);
		Set<Subtask> subtasks = supervisor.getSubtasks();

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
		return "supervisor-panel";
	}

	@GetMapping("/supervisor/add-employee")
	public String showAddEmployeeForm(Model model, Principal principal) {

		String username = principal.getName();

		List<Subtask> subtasks = subtaskRepository.findAllBySupervisorUsername(username);

		if (subtasks.isEmpty()) {
			model.addAttribute("message",
					"You must be assigned to atleast one subtask in the system before you can add employees");
			return "error";
		}

		model.addAttribute("employeeForm", new EmployeeForm());
		model.addAttribute("subtasks", subtasks);
		return "supervisor-add-employee";
	}

	@PostMapping("/supervisor/add-employee")
	public String handleAddOrUpdateEmployeeForm(@Valid @ModelAttribute("employeeForm") EmployeeForm employeeForm,
			BindingResult result, Model model) {

		if (result.hasErrors()) {
			return "supervisor-add-employee";
		}

		Employee employee;

		// Check if updating
		if (employeeForm.getId() != null) {
			Optional<Employee> employeeOp = employeeRepository.findById(employeeForm.getId());
			if (employeeOp.isEmpty()) {
				model.addAttribute("message", "Employee not found.");
				return "error";
			}
			employee = employeeOp.get();
		} else if (employeeForm.getId() == null
				&& (userRepository.findByUsername(employeeForm.getEmployeeId()).isPresent()
						|| userRepository.findByEmail(employeeForm.getEmail()).isPresent())) {

			model.addAttribute("message", "employee with the provided Employee ID or email already exists");
			return "error";

		} else {
			employee = new Employee();
			employee.setPassword(bCryptPasswordEncoder.encode(startPassword)); // Only for new employee
		}

		employee.setFullName(employeeForm.getFullName());
		employee.setEmail(employeeForm.getEmail());
		employee.setUsername(employeeForm.getEmployeeId());
		employee.setActive(true);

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

		// Fetch subtasks chosen from form
		List<Subtask> selectedSubtasks = subtaskRepository.findAllById(employeeForm.getSubtaskIds());

		if (selectedSubtasks.isEmpty()) {
			model.addAttribute("message", "You must choose at least one subtask while creating employee");
			return "error";
		}

		// Add default subtasks
		for (String subtaskName : defaultSubtaskNames) {
			Subtask subtask = subtaskRepository.findBySubtaskName(subtaskName);
			if (subtask != null && !selectedSubtasks.contains(subtask)) {
				selectedSubtasks.add(subtask);
			}
		}

		// Assign new subtasks to the employee
		employee.setSubtasks(selectedSubtasks);

		// Add the employee to each subtask's employee list
		for (Subtask subtask : selectedSubtasks) {
			if (!subtask.getEmployees().contains(employee)) {
				subtask.getEmployees().add(employee);
			}
		}

		// Save employee first
		employeeRepository.save(employee);

		// Save subtasks (updates join table)
		subtaskRepository.saveAll(selectedSubtasks);

		model.addAttribute("message", "Employee saved successfully");
		return "success";
	}

	@GetMapping("/supervisor/edit-employee/{employeeId}")
	public String showEditEmployeeForm(@PathVariable Long employeeId, Model model) {
		Optional<Employee> employeeOpt = employeeRepository.findById(employeeId);
		if (employeeOpt.isEmpty()) {
			model.addAttribute("message", "Could not find that employee");
			return "error";
		}

		Employee employee = employeeOpt.get();
		EmployeeForm employeeForm = new EmployeeForm();
		employeeForm.setId(employee.getId()); // Set ID for update reference
		employeeForm.setFullName(employee.getFullName());
		employeeForm.setEmail(employee.getEmail());
		employeeForm.setEmployeeId(employee.getUsername());
		employeeForm.setSubtaskIds(employee.getSubtasks().stream().map(Subtask::getId).collect(Collectors.toList()));

		List<Subtask> subtasks = subtaskRepository.findAllBySubtaskNameNotIn(defaultSubtaskNames);

		model.addAttribute("employeeForm", employeeForm);
		model.addAttribute("edit", true);
		model.addAttribute("subtasks", subtasks);
		return "supervisor-add-employee";
	}

	@GetMapping("/supervisor/view-employees/{subtaskId}")
	public String viewEmployees(@PathVariable Long subtaskId, @RequestParam(defaultValue = "0") int page, Model model) {

		// Fetch the subtask
		Subtask subtask = subtaskRepository.findById(subtaskId)
				.orElseThrow(() -> new IllegalArgumentException("Invalid subtask ID"));

		// Pagination setup: 10 employees per page
		Pageable pageable = PageRequest.of(page, 10);
		Page<Employee> employeePage = employeeRepository.findBySubtasksId(subtaskId, pageable);

		// Add required attributes
		model.addAttribute("canDelete", false);
		model.addAttribute("subtask", subtask);
		model.addAttribute("employees", employeePage.getContent()); // List of employees for display
		model.addAttribute("currentPage", page);
		model.addAttribute("totalPages", employeePage.getTotalPages());

		return "supervisor-view-employees";
	}

	@GetMapping("/supervisor/batch-employee-upload")
	public String batchEmployeeUpload() {

		return "supervisor-batch-employee-upload";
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
	public String handleBatchUpload(@RequestParam("batchFile") MultipartFile file, Model model) {
		if (file.isEmpty()) {
			model.addAttribute("message", "Please select a file to upload.");
			return "supervisor-batch-employee-upload";
		}

		try (InputStream is = file.getInputStream(); Workbook workbook = new XSSFWorkbook(is)) {
			Sheet sheet = workbook.getSheetAt(0);
			if (sheet == null) {
				model.addAttribute("message", "Excel file has no sheets.");
				return "error";
			}

			// 1) Validate header row (unchanged)
			Row header = sheet.getRow(0);
			if (header == null) {
				model.addAttribute("message", "Missing header row.");
				return "error";
			}
			Map<String, Integer> colIdx = new HashMap<>();
			for (Cell c : header) {
				c.setCellType(CellType.STRING);
				colIdx.put(c.getStringCellValue().trim(), c.getColumnIndex());
			}
			List<String> required = List.of("FullName", "EmployeeID", "Email", "SubtaskID", "SubtaskName");
			List<String> missing = required.stream().filter(r -> !colIdx.containsKey(r)).toList();
			if (!missing.isEmpty()) {
				model.addAttribute("message", "Missing required column(s): " + String.join(", ", missing));
				return "error";
			}

			// 2) Parse rows (unchanged)
			List<TempEmployeeRow> rows = new ArrayList<>();
			if (sheet.getLastRowNum() >= 101) {
				model.addAttribute("message", "You can only upload a max of 100 employees per batch");
				return "error";
			}
			for (int i = 1; i <= sheet.getLastRowNum(); i++) {
				Row row = sheet.getRow(i);
				if (row == null)
					continue;

				String fullName = ExcelFileHandler.getCellAsString(row.getCell(colIdx.get("FullName"))).trim();
				String employeeId = ExcelFileHandler.getCellAsString(row.getCell(colIdx.get("EmployeeID"))).trim();
				String email = ExcelFileHandler.getCellAsString(row.getCell(colIdx.get("Email"))).trim();
				String subtaskIdS = ExcelFileHandler.getCellAsString(row.getCell(colIdx.get("SubtaskID"))).trim();
				String subtaskName = ExcelFileHandler.getCellAsString(row.getCell(colIdx.get("SubtaskName"))).trim();

				if (fullName.isEmpty() && employeeId.isEmpty() && email.isEmpty() && subtaskIdS.isEmpty()
						&& subtaskName.isEmpty()) {
					break;
				}

				TempEmployeeRow ter = new TempEmployeeRow();
				ter.setFullName(fullName);
				ter.setEmployeeId(employeeId);
				ter.setEmail(email);
				ter.setSubtaskName(subtaskName);
				ter.setRowNum(i + 1);

				try {
					ter.setSubtaskId(Long.parseLong(subtaskIdS));
				} catch (NumberFormatException nfe) {
					model.addAttribute("message",
							"Row " + (i + 1) + ": SubtaskID must be a number (format the column as Text/General).");
					return "error";
				}

				rows.add(ter);
			}

			// 3) Your existing row-level validations (unchanged)
			String validationError = validateBatchRows(rows);
			if (validationError != null) {
				model.addAttribute("message", validationError);
				return "error";
			}

			// 4) Batch save via service (fast path)
			try {
				batchEmployeeService.saveBatch(rows);
			} catch (IllegalArgumentException iae) {
				model.addAttribute("message", iae.getMessage());
				return "error";
			}

			model.addAttribute("message", "Employees uploaded successfully.");
			return "success";

		} catch (IOException e) {
			model.addAttribute("message", "Failed to read file: " + e.getMessage());
			return "error";
		}
	}

	private String validateBatchRows(List<TempEmployeeRow> rows) {
		// Check duplicates within the file
		Set<String> usernames = new HashSet<>();
		Set<String> emails = new HashSet<>();
		for (TempEmployeeRow row : rows) {
			if (!usernames.add(row.getEmployeeId())) {
				return "Duplicate employee ID in file: " + row.getEmployeeId() + " at row " + row.getRowNum();
			}
			if (!emails.add(row.getEmail())) {
				return "Duplicate email in file: " + row.getEmail() + " at row " + row.getRowNum();
			}
		}

		// Check duplicates in DB
		for (TempEmployeeRow row : rows) {
			if (userRepository.findByUsername(row.getEmployeeId()).isPresent()) {
				return "Employee ID already exists in system: " + row.getEmployeeId() + " at row " + row.getRowNum();
			}
			if (userRepository.findByEmail(row.getEmail()).isPresent()) {
				return "Email already exists in system: " + row.getEmail() + " at row " + row.getRowNum();
			}
		}

		// Check that subtasks exist
		for (TempEmployeeRow row : rows) {
			Optional<Subtask> subtaskOp = subtaskRepository.findById(row.getSubtaskId());
			if (subtaskOp.isEmpty()) {

				return "Subtask with Id" + row.getSubtaskId() + " does not exist at row " + row.getRowNum();
			}
		}

		return null; // No errors
	}

	@PostMapping("/supervisor/request-subtaskreport/{subtaskId}")
	public ResponseEntity<Map<String, Object>> requestReport(@PathVariable Long subtaskId,
			@ModelAttribute("reportForm") ReportForm form) {

		Map<String, Object> response = new HashMap<>();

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

		reportGeneratorService.generateReportAsync(job.getId());

		response.put("jobId", job.getId());
		return ResponseEntity.ok(response);
	}

	@GetMapping("/supervisor/download-report/{jobId}")
	public ResponseEntity<Resource> downloadReport(@PathVariable Long jobId) throws IOException {
		ReportJob job = reportJobRepository.findById(jobId).orElseThrow();

		if (!"DONE".equals(job.getStatus())) {
			return ResponseEntity.badRequest().body(null);
		}

		File file = new File(job.getFilePath());
		if (!file.exists())
			return ResponseEntity.notFound().build();

		InputStreamResource resource = new InputStreamResource(new FileInputStream(file));

		return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + file.getName())
				.contentType(
						MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
				.contentLength(file.length()).body(resource);
	}

	@GetMapping("/supervisor/report-status/{jobId}")
	public ResponseEntity<ReportJob> getReportStatus(@PathVariable Long jobId) {
		return reportJobRepository.findById(jobId).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
	}

	@GetMapping("/supervisor/pull-subtaskreport/{subtaskId}")
	public String viewEmployeesReport(@PathVariable Long subtaskId, Model model) {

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
			@ModelAttribute("reportForm") ReportForm form) {

		Map<String, Object> response = new HashMap<>();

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

		rawReportGeneratorService.generateRawDataReportAsync(job.getId());

		response.put("jobId", job.getId());
		return ResponseEntity.ok(response);
	}

	@GetMapping("/supervisor/download-raw-report/{jobId}")
	public ResponseEntity<Resource> downloadRawReport(@PathVariable Long jobId) throws IOException {
		ReportJob job = reportJobRepository.findById(jobId).orElseThrow();

		if (!"DONE".equals(job.getStatus())) {
			return ResponseEntity.badRequest().body(null);
		}

		File file = new File(job.getFilePath());
		if (!file.exists())
			return ResponseEntity.notFound().build();

		InputStreamResource resource = new InputStreamResource(new FileInputStream(file));

		return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + file.getName())
				.contentType(
						MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
				.contentLength(file.length()).body(resource);
	}

	@GetMapping("/supervisor/pull-full-subtaskreport/{subtaskId}")
	public String viewEmployeesFullReport(@PathVariable Long subtaskId, Model model) {

		ReportForm reportForm = new ReportForm();
		// Optionally: set default values
		reportForm.setStartDate(LocalDate.now().minusWeeks(1));
		reportForm.setEndDate(LocalDate.now());

		model.addAttribute("reportForm", reportForm);
		model.addAttribute("subtaskId", subtaskId);

		return "supervisor-pull-full-subtask-report";
	}

	@GetMapping("/supervisor/view-productivity-logs/{employeeId}")
	public String employeeViewProductivityLogs(@PathVariable Long employeeId, Model model, Principal principal,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "5") int size) {

		Optional<Employee> employeeOp = employeeRepository.findById(employeeId);

		if (employeeOp.isEmpty()) {

			model.addAttribute("message", "employee with provided id not found");
			return "error";
		}
		Employee employee = employeeOp.get();
		Pageable pageable = PageRequest.of(page, size, Sort.by("date").descending());
		Page<Productivity> logPage = productivityRepository.findByEmployee(employee, pageable);

		model.addAttribute("logPage", logPage);
		model.addAttribute("currentPage", page);
		model.addAttribute("totalPages", logPage.getTotalPages());
		return "employee-productivity-logs";
	}

	@Transactional
	@GetMapping("/supervisor/delete-productivity-log/{logId}")
	public String deleteProductivityLog(@PathVariable Long logId, Model model) {
		var opt = productivityRepository.findById(logId);
		if (opt.isEmpty()) {
			model.addAttribute("message", "Productivity log not found");
			return "error";
		}
		Productivity log = opt.get();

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
			HttpServletResponse response) {
		// (cache headers omitted for brevity)

		Productivity log = productivityRepository.findById(logId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Log not found"));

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
		List<Project> allProjects = projectRepository.findBySubTaskStatus(SubTaskStatus.OPEN);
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
			Principal principal) {

		Optional<Productivity> opt = productivityRepository.findById(logId);
		if (opt.isEmpty()) {
			model.addAttribute("message", "Log not found");
			return "error";
		}
		Productivity log = opt.get();

		// re-run all your usual validations (times, break, reasonLow, etc.)
		// (you can extract that into a private validate(...) method)

		// apply changes
		log.setDate(productivityForm.getDate());
		log.setStartTime(productivityForm.getStartTime());
		log.setEndTime(productivityForm.getEndTime());
		// log.setBreakTime(LocalTime.parse(productivityForm.getBreakTime()));
		log.setUnitsCompleted(productivityForm.getUnitsCompleted());
		log.setNotes(productivityForm.getReasonLow());

		// recalc duration
		Duration total = Duration.between(log.getStartTime(), log.getEndTime());
		// Duration breakDur = Duration.between(LocalTime.MIN, log.getBreakTime());
		// log.setDuration(total.minus(breakDur));
		log.setDuration(total);

		productivityRepository.save(log);

		model.addAttribute("message", "Productivity edited successfully");
		return "success";
	}

	@GetMapping("/supervisor/view-subtask-dashboard/{subtaskId}")
	public String subtaskAnalytics(@PathVariable Long subtaskId, @ModelAttribute("reportForm") ReportForm form,
			Model model) {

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
		int hourlyTarget = subtask.getTargetProductivity();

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
					long mins = ChronoUnit.MINUTES.between(p.getStartTime(), p.getEndTime());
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
	public String enableDisableEmployee(Model model, @PathVariable Long employeeId) {

		Optional<Employee> emplyeeOpp = employeeRepository.findById(employeeId);
		String message = "Could not complete the operation";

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

		Optional<Employee> employeeOpp = employeeRepository.findById(employeeId);
		String message = "Could not complete the operation";

		if (employeeOpp.isPresent()) {

			Employee employee = employeeOpp.get();
			employee.setPassword(bCryptPasswordEncoder.encode(startPassword));
			userRepository.save(employee);

			message = "Operation completed successfully";
			model.addAttribute("message", message);
			return "success";
		}

		model.addAttribute("message", message);
		return "error";

	}
}