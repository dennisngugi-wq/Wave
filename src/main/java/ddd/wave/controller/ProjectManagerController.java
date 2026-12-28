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

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.SubtaskTeam subtaskTeam;

	@Autowired
	private ddd.wave.service.SubtaskSupervisors subtaskSupervisors;

	@Autowired
	private TaskRepository taskRepository;
	
	@Autowired
	private SubtaskRepository subtaskRepository;
	
	@Autowired
	private EmployeeRepository employeeRepository;

	@Autowired
	private ddd.wave.repo.ProjectRepository projectRepository;

	/** project code -> office (NBO, PNH, VTE, OTHER), so reports can be picked office by office. */
	private Map<String, String> officeByProjectCode() {
		Map<String, String> m = new java.util.HashMap<>();
		for (ddd.wave.entity.Project p : projectRepository.findAll()) {
			m.put(p.getProjectCode(), p.getOffice() == null ? "OTHER" : p.getOffice().name());
		}
		return m;
	}
	
	@Autowired
	private ddd.wave.service.ReportScope reportScope;

	@Autowired
	private AllSubtasksFullReportGeneratorService allSubtasksFullReportGeneratorService;

	@Autowired
	private AllSubtasksSummaryReportGeneratorService allSubtasksSummaryReportGeneratorService;

	@Autowired
	private ddd.wave.service.TeamDashboard teamDashboard;

	@GetMapping("/project-manager/panel")
	public String projectManagerPanel(org.springframework.security.core.Authentication auth,
			@org.springframework.web.bind.annotation.ModelAttribute("dashFilter") ddd.wave.service.TeamDashboard.Filter filter, org.springframework.ui.Model model) {
		model.addAttribute("team", teamDashboard.build(auth, filter));

		return "project-manager-panel";
	}

	@Autowired
	private ddd.wave.service.SupervisorScope supervisorScope;
	@Autowired
	private ddd.wave.service.OfficeScope officeScope;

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
		java.util.Set<Long> atOffice = supervisorScope.officeProjects(username);
		if (atOffice != null) {
			var own = officeScope.narrowed(username);
			List<Task> mine = taskRepository.findAllByProjectManagerUsername(username, Pageable.unpaged()).stream()
					.filter(t -> t.getProjects().stream().anyMatch(p -> atOffice.contains(p.getId()) && t.officeOr(p) == own))
					.toList();
			tasks = new org.springframework.data.domain.PageImpl<>(mine.stream().skip(pageable.getOffset()).limit(size).toList(),
					pageable, mine.size());
		}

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
	public String viewSubtaskEmployees(@PathVariable Long subtaskId) {
		// The team page needs the team view model that the supervisor controller builds; reuse it (as the admin menu does).
		return "redirect:/supervisor/view-employees/" + subtaskId;
	}

	@GetMapping("/project-manager/view-subtask-supervisors/{subtaskId}")
	public String viewSubtaskSupervisors(@PathVariable Long subtaskId, Model model, @RequestParam(name = "range", required = false) String teamRange) { 

		Optional<Subtask> subTaskOp = subtaskRepository.findById(subtaskId);

		if (subTaskOp.isEmpty()) {

			model.addAttribute("message", "Could not get specified subtask");
			return "error";
		}

		Subtask subtask = subTaskOp.get();
		Set<Supervisor> supervisors = subtask.getSupervisors();

		model.addAttribute("subtask", subtask);
		model.addAttribute("supervisors", supervisors);
		subtaskSupervisors.fill(model, subtaskId, org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication());

		subtaskTeam.fill(model, subtask, teamRange);
		return "project-manager-view-subtask-supervisors"; 
	}
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	
	@GetMapping("/project-manager/pull-full-reports")
	public String projectManagerPullFullReports(Model model, org.springframework.security.core.Authentication auth) {
		var layout = reportScope.layoutFor(auth);
		model.addAttribute("projectTaskMap", layout.tree());
		model.addAttribute("officeByCode", layout.officeByCode());
		model.addAttribute("reportScope", layout.scopeLabel());
		return "project-manager-subtasks-full-report";
	}


	@PostMapping("/project-manager/request-full-reports")
	@ResponseBody
	public ResponseEntity<?> requestBulkReport(@RequestParam("subtaskIds") List<Long> subtaskIds,
			@RequestParam("startDate") LocalDate startDate, @RequestParam("endDate") LocalDate endDate, org.springframework.security.core.Authentication auth) {
		subtaskIds = reportScope.allowedOnly(auth, subtaskIds); // only what this person may report on

		if (subtaskIds == null || subtaskIds.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("error", "Please select at least one subtask."));
		}
		if (endDate.isBefore(startDate)) {
			return ResponseEntity.badRequest().body(Map.of("error", "End date cannot be before start date."));
		}

		// Kick off your background job (service should accept many IDs now)
		// Example: String jobId = reportService.startBulkSubtaskReport(subtaskIds,
		// startDate, endDate);
		String jobId = allSubtasksFullReportGeneratorService.startBulkSubtaskReport(subtaskIds, startDate, endDate, reportScope.projectLimit(auth));

		return ResponseEntity.ok(Map.of("jobId", jobId));
	}

	@GetMapping("/project-manager/full-reports-status/{jobId}")
	@ResponseBody
	public Map<String, Object> bulkReportStatus(@PathVariable String jobId) {
		return allSubtasksFullReportGeneratorService.getStatus(jobId); // -> {status: PENDING|DONE|FAILED,
																		// errorMessage?:...}
	}

	@GetMapping("/project-manager/download-full-report/{jobId}")
	public void downloadBulkReport(@PathVariable String jobId, @RequestParam(defaultValue = "xlsx") String format,
			HttpServletResponse response) throws java.io.IOException {
		allSubtasksFullReportGeneratorService.streamResult(jobId, format, response); // Set headers + stream file (xlsx/csv/zip)
	}

	@GetMapping("/project-manager/pull-summary-reports")
	public String projectManagerPullSummaryReports(Model model, org.springframework.security.core.Authentication auth) {
		var layout = reportScope.layoutFor(auth);
		model.addAttribute("projectTaskMap", layout.tree());
		model.addAttribute("officeByCode", layout.officeByCode());
		model.addAttribute("reportScope", layout.scopeLabel());
		return "project-manager-subtasks-summary-report";
	}


	@PostMapping("/project-manager/request-summary-reports")
	@ResponseBody
	public ResponseEntity<?> requestBulkSummary(@RequestParam("subtaskIds") List<Long> subtaskIds,
			@RequestParam("startDate") LocalDate startDate, @RequestParam("endDate") LocalDate endDate, org.springframework.security.core.Authentication auth) {
		subtaskIds = reportScope.allowedOnly(auth, subtaskIds); // only what this person may report on

		if (subtaskIds == null || subtaskIds.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("error", "Please select at least one subtask."));
		}
		if (endDate.isBefore(startDate)) {
			return ResponseEntity.badRequest().body(Map.of("error", "End date cannot be before start date."));
		}

		String jobId = allSubtasksSummaryReportGeneratorService.startBulkSummaryReport(subtaskIds, startDate, endDate, reportScope.projectLimit(auth));
		return ResponseEntity.ok(Map.of("jobId", jobId));
	}

	@GetMapping("/project-manager/summary-reports-status/{jobId}")
	@ResponseBody
	public Map<String, Object> bulkSummaryStatus(@PathVariable String jobId) {
		return allSubtasksSummaryReportGeneratorService.getStatus(jobId);
	}

	@GetMapping("/project-manager/download-summary-report/{jobId}")
	public void downloadBulkSummary(@PathVariable String jobId, @RequestParam(defaultValue = "xlsx") String format,
			HttpServletResponse response) throws IOException {
		allSubtasksSummaryReportGeneratorService.streamResult(jobId, format, response);
	}
}
