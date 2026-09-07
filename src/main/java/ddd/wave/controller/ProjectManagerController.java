package ddd.wave.controller;

import java.io.IOException;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import ddd.wave.backgroundtasks.AllSubtasksFullReportGeneratorService;
import ddd.wave.backgroundtasks.AllSubtasksSummaryReportGeneratorService;
import ddd.wave.entity.Employee;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Supervisor;
import ddd.wave.entity.Task;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.util.SubTaskStatus;
import jakarta.servlet.http.HttpServletResponse;

@Controller
public class ProjectManagerController {

	@Autowired
	private TaskRepository taskRepository;
	
	@Autowired
	private SubtaskRepository subtaskRepository;
	
	@Autowired
	private EmployeeRepository employeeRepository;
	
	@Autowired
	private AllSubtasksFullReportGeneratorService allSubtasksFullReportGeneratorService;

	@Autowired
	private AllSubtasksSummaryReportGeneratorService allSubtasksSummaryReportGeneratorService;

	@GetMapping("/project-manager/panel")
	public String projectManagerPanel() {

		return "project-manager-panel";
	}

	@GetMapping("/project-manager/view-tasks")
	public String viewAllTaks(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, // override
			Model model, Principal principal) {

		String username = null;
		if (principal != null) {
			username = principal.getName();
		} else {
			model.addAttribute("message", "Could not process the request"); 
			return "error";
		}

		Pageable pageable = PageRequest.of(page, size);
		Page<Task> tasks = taskRepository.findAllByProjectManagerUsername(username, pageable);

		model.addAttribute("tasks", tasks);

		return "project-manager-view-tasks"; 
	}
	
	@GetMapping("/project-manager/view-subtasks/{taskId}") 
	public String viewSubtasks(@PathVariable Long taskId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Model model) {

		Task task = taskRepository.findById(taskId).orElseThrow(() -> new IllegalArgumentException("Invalid task ID"));

		Pageable pageable = PageRequest.of(page, size);
		Page<Subtask> subtasks = subtaskRepository.findByTasks_Id(taskId, pageable);

		model.addAttribute("subtasks", subtasks);
		model.addAttribute("task", task);
		model.addAttribute("currentPage", page);
		model.addAttribute("totalPages", subtasks.getTotalPages());

		return "project-manager-view-subtasks";     
	}
	
	@GetMapping("/project-manager/view-subtask-employees/{subtaskId}")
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
		model.addAttribute("subtask", subtask);
		model.addAttribute("employees", employeePage.getContent()); // Current page employees
		model.addAttribute("currentPage", page);
		model.addAttribute("totalPages", employeePage.getTotalPages());

		return "supervisor-view-employees"; // Shared UI
	}
	
	@GetMapping("/project-manager/view-subtask-supervisors/{subtaskId}")
	public String viewSubtaskSupervisors(@PathVariable Long subtaskId, Model model) { 

		Optional<Subtask> subTaskOp = subtaskRepository.findById(subtaskId);

		if (subTaskOp.isEmpty()) {

			model.addAttribute("message", "Could not get specified subtask");
			return "error";
		}

		Subtask subtask = subTaskOp.get();
		Set<Supervisor> supervisors = subtask.getSupervisors();

		model.addAttribute("subtask", subtask);
		model.addAttribute("supervisors", supervisors);

		return "project-manager-view-subtask-supervisors"; 
	}
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	@GetMapping("/project-manager/pull-full-reports")
	public String projectManagerPullFullReports(Model model) {

		List<Subtask> subtasks = subtaskRepository.findBySubTaskStatus(SubTaskStatus.OPEN);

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
		return "project-manager-subtasks-full-report";
	}

	@PostMapping("/project-manager/request-full-reports")
	@ResponseBody
	public ResponseEntity<?> requestBulkReport(@RequestParam("subtaskIds") List<Long> subtaskIds,
			@RequestParam("startDate") LocalDate startDate, @RequestParam("endDate") LocalDate endDate) {

		if (subtaskIds == null || subtaskIds.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("error", "Please select at least one subtask."));
		}
		if (endDate.isBefore(startDate)) {
			return ResponseEntity.badRequest().body(Map.of("error", "End date cannot be before start date."));
		}

		// Kick off your background job (service should accept many IDs now)
		// Example: String jobId = reportService.startBulkSubtaskReport(subtaskIds,
		// startDate, endDate);
		String jobId = allSubtasksFullReportGeneratorService.startBulkSubtaskReport(subtaskIds, startDate, endDate);

		return ResponseEntity.ok(Map.of("jobId", jobId));
	}

	@GetMapping("/project-manager/full-reports-status/{jobId}")
	@ResponseBody
	public Map<String, Object> bulkReportStatus(@PathVariable String jobId) {
		return allSubtasksFullReportGeneratorService.getStatus(jobId); // -> {status: PENDING|DONE|FAILED,
																		// errorMessage?:...}
	}

	@GetMapping("/project-manager/download-full-report/{jobId}")
	public void downloadBulkReport(@PathVariable String jobId, HttpServletResponse response)
			throws java.io.IOException {
		allSubtasksFullReportGeneratorService.streamResult(jobId, response); // Set headers + stream file (xlsx/csv/zip)
	}

	@GetMapping("/project-manager/pull-summary-reports")
	public String projectManagerPullSummaryReports(Model model) {

		List<Subtask> subtasks = subtaskRepository.findBySubTaskStatus(SubTaskStatus.OPEN);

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
		return "project-manager-subtasks-summary-report"; // Thymeleaf page below
	}

	@PostMapping("/project-manager/request-summary-reports")
	@ResponseBody
	public ResponseEntity<?> requestBulkSummary(@RequestParam("subtaskIds") List<Long> subtaskIds,
			@RequestParam("startDate") LocalDate startDate, @RequestParam("endDate") LocalDate endDate) {

		if (subtaskIds == null || subtaskIds.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("error", "Please select at least one subtask."));
		}
		if (endDate.isBefore(startDate)) {
			return ResponseEntity.badRequest().body(Map.of("error", "End date cannot be before start date."));
		}

		String jobId = allSubtasksSummaryReportGeneratorService.startBulkSummaryReport(subtaskIds, startDate, endDate);
		return ResponseEntity.ok(Map.of("jobId", jobId));
	}

	@GetMapping("/project-manager/summary-reports-status/{jobId}")
	@ResponseBody
	public Map<String, Object> bulkSummaryStatus(@PathVariable String jobId) {
		return allSubtasksSummaryReportGeneratorService.getStatus(jobId);
	}

	@GetMapping("/project-manager/download-summary-report/{jobId}")
	public void downloadBulkSummary(@PathVariable String jobId, HttpServletResponse response) throws IOException {
		allSubtasksSummaryReportGeneratorService.streamResult(jobId, response);
	}
}
