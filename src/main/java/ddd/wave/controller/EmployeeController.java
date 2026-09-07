package ddd.wave.controller;

import java.security.Principal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import ddd.wave.bind.ProductivityForm;
import ddd.wave.entity.Employee;
import ddd.wave.entity.Productivity;
import ddd.wave.entity.Project;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Task;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.ProductivityRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.util.ProjectDTO;
import ddd.wave.util.SubTaskStatus;
import ddd.wave.util.SubtaskDTO;
import ddd.wave.util.TaskDTO;
import jakarta.servlet.http.HttpServletResponse;

@Controller
public class EmployeeController {

	@Autowired
	private SubtaskRepository subtaskRepository;

	@Autowired
	EmployeeRepository employeeRepository;

	@Autowired
	ProductivityRepository productivityRepository;

	@Autowired
	ProjectRepository projectRepository;

	@Autowired
	TaskRepository taskRepository;

	@Value("#{'${wave.default.subtaskNames}'.split(',')}")
	private List<String> defaultSubtaskNames;

	@GetMapping("/employee/fill-productivity")
	public String employeeFillProductivity(Model model, Principal principal, HttpServletResponse response) {

		response.setHeader("Cache-Control", "no-cache, no-store, must-revalidate");
		response.setHeader("Pragma", "no-cache");
		response.setDateHeader("Expires", 0);

		String username = principal.getName();
		Employee employee = employeeRepository.findByUsername(username);

		ProductivityForm form = new ProductivityForm();
		form.setEmployeeId(employee.getId());
		form.setDate(LocalDate.now());
		
		// Ensure blank
		form.setSelectedProjectId(null);
		form.setBreakTime("00:00");

		model.addAttribute("subtasks", new ArrayList<String>());
		model.addAttribute("productivityForm", form);
		model.addAttribute("projects", projectRepository.findAll());
		model.addAttribute("defaultSubtaskNames", defaultSubtaskNames);
		
		return "employee-productivity-form";
	}

	@PostMapping("/employee/fill-productivity")
	public String submitProductivity(@ModelAttribute ProductivityForm productivityForm, Model model,
			@ModelAttribute("currentUser") String username) {

		Long projectId = productivityForm.getSelectedProjectId();

		Optional<Project> projectOp = projectRepository.findById(projectId);

		if (projectOp.isEmpty()) {
			model.addAttribute("message",
					"The project is closed you can't fill productivity for a subtask in a clossed project");
			return "error";
		}
		
		Project project=projectOp.get();

		if (productivityForm.getEndTime() == null || productivityForm.getStartTime() == null) {
			model.addAttribute("message", "Ensure you provide valid start time and end time");
			return "error";
		}

		// Check that end time is after start time
		if (productivityForm.getEndTime().isBefore(productivityForm.getStartTime())
				|| productivityForm.getEndTime().equals(productivityForm.getStartTime())) {

			model.addAttribute("message",
					"Your date entry is not right,ensure that the time you started working comes before time you finished working");
			return "error";
		}

		LocalTime breakTime = null;// = LocalTime.of(1, 0, 0, 0);

		try {

			if (productivityForm.getBreakTime() != null) {
				breakTime = LocalTime.parse(productivityForm.getBreakTime());
			}

		} catch (DateTimeParseException e) {
			model.addAttribute("message",
					"Invalid time format, please use HH:mm for Break Time for instance 00:00 means you didn't take break,01:00 means you took 1 hour break, 02:30 means you had 2 hours 30 minutes break time");
			return "error";
		}

		// Validate each field
		if (productivityForm.getDate() == null || productivityForm.getStartTime() == null
				|| productivityForm.getEndTime() == null || productivityForm.getBreakTime() == null
				|| productivityForm.getReasonLow() == null) {

			model.addAttribute("message", "fill all data before submiting");
			return "error";
		}

		// Get selected subtask
		Long subtaskId = productivityForm.getSelectedSubtaskId();

		if (subtaskId == null) {
			model.addAttribute("message", "You did not select a subtask");
			return "error";
		}

		Optional<Subtask> subtaskOpt = subtaskRepository.findById(subtaskId);

		if (subtaskOpt.isEmpty()) {
			model.addAttribute("error", "Invalid subtask selected.");
			return "employee/fill-productivity"; // return to form with error
		}

		Subtask subtask = subtaskOpt.get();

		List<Employee> subtasksEmployeeAssigned = subtask.getEmployees();

		boolean isEmployeeAssigned = false;

		for (Employee e : subtasksEmployeeAssigned) {
			if (e.getUsername().equals(username)) {

				isEmployeeAssigned = true;
				break;
			}
		}
		
		if (!isEmployeeAssigned) {
			model.addAttribute("message",
					"You cannot fill productivity in a subtask you are not assigned by your supervisor,select a subtask that you are assigned");
			return "error";
		}

		Duration breakDuration = Duration.between(LocalTime.MIN, breakTime);

		Duration total = Duration.between(productivityForm.getStartTime(), productivityForm.getEndTime());
		Duration adjusted = total.minus(breakDuration);

		double fractionalHours = adjusted.toMinutes() / 60.0;

		LocalTime realEndWorkingTime = productivityForm.getEndTime().minus(breakDuration);

		if (adjusted.isNegative()) {
			model.addAttribute("message",
					"Your break time is unrealistic,you can't take more break than the total hours.");
			return "error";
		}

		if (!defaultSubtaskNames.contains(subtask.getSubtaskName())
				&& ((productivityForm.getUnitsCompleted() / fractionalHours) < subtask.getTargetProductivity())
				&& (productivityForm.getReasonLow().isEmpty() || productivityForm.getReasonLow().isBlank()
						|| productivityForm.getReasonLow().isEmpty())
				&& productivityForm.getAffectedSubtaskId() > 0) {
			model.addAttribute("message",
					"You must provide reason for low productivity,because the units completed is below the target");
			return "error";
		}

		if (!defaultSubtaskNames.contains(subtask.getSubtaskName())
				&& (productivityForm.getUnitsCompleted() / fractionalHours > subtask.getUpperBoundProductivity())) {

			model.addAttribute("message",
					"Your target productivity looks unrealistic,try again or consult your manager");
			return "error";
		}

		Optional<Employee> employeeOp = employeeRepository.findById(productivityForm.getEmployeeId());
		Employee employee = null;

		if (employeeOp.isEmpty()) {
			model.addAttribute("message", "Employee not found");
			return "error";
		}

		employee = employeeOp.get();

		if (!defaultSubtaskNames.contains(subtask.getSubtaskName()) && breakTime != null) {

			// saving productivity
			Productivity entry = new Productivity();
			entry.setDate(productivityForm.getDate());

			entry.setEmployee(employee);
			entry.setNotes(productivityForm.getReasonLow());
			entry.setSubtask(subtask);

			entry.setStartTime(productivityForm.getStartTime());
			entry.setEndTime(realEndWorkingTime);
			entry.setUnitsCompleted(productivityForm.getUnitsCompleted());
			entry.setDuration(adjusted);
			entry.setAffectedSubtaskId(subtask.getId());
			entry.setAffectedTaskId(productivityForm.getSelectedTaskId());
			entry.setProjectId(project.getId());
			productivityRepository.save(entry);
			

			if (!breakTime.equals(LocalTime.MIDNIGHT)) {
				// saving break time

				List<Task> taskList = projectRepository.findTasksByProjectIdAndTaskName(project.getId(),
						"Project Down Time");

				if (!taskList.isEmpty()) {
					Task task = taskList.get(0);

					List<Subtask> subtasks = taskRepository.findSubtasksByTaskIdAndSubtaskName(task.getId(),
							"Break Time");

					if (!subtasks.isEmpty()) {

						Subtask sub = subtasks.get(0);

						Productivity prod = new Productivity();
						prod.setDate(productivityForm.getDate());

						prod.setEmployee(employee);
						prod.setSubtask(sub);

						prod.setStartTime(realEndWorkingTime);
						prod.setEndTime(realEndWorkingTime.plus(breakDuration));
						prod.setUnitsCompleted(0);
						prod.setDuration(breakDuration);
						prod.setAffectedSubtaskId(subtask.getId());
						prod.setAffectedTaskId(productivityForm.getSelectedTaskId());
						prod.setProjectId(project.getId());
						productivityRepository.save(prod);
					}
				}
			}
			
		} else {

			Long affectedTaskID = productivityForm.getAffectedTaskId();
			Long affectedSubtaskID = productivityForm.getAffectedSubtaskId();

			if (affectedTaskID == null || affectedSubtaskID == null) {
				model.addAttribute("message", "You did not select the affected task or subtask");
				return "error";
			}

			Optional<Task> affectedTaskOpt = taskRepository.findById(affectedTaskID);
			Optional<Subtask> affectedSubtaskOpt = subtaskRepository.findById(affectedSubtaskID);

			if (affectedTaskOpt.isEmpty() || affectedSubtaskOpt.isEmpty()) {
				model.addAttribute("message", "We could not process the affected subtask");
				return "error";
			}

			Subtask subtaskAffected = affectedSubtaskOpt.get();

			List<Employee> affectedSubtasksEmployeeAssigned = subtaskAffected.getEmployees();
			boolean isEmployeeAssignedToAffected = false;

			for (Employee e : affectedSubtasksEmployeeAssigned) {
				if (e.getUsername().equals(username)) {

					isEmployeeAssignedToAffected = true;
					break;
				}
			}

			if (!breakTime.equals(LocalTime.MIDNIGHT)) {

				model.addAttribute("message", "Break Time for subtasks under DownTime can only be 00:00");
				return "error";
			}

			if (!isEmployeeAssignedToAffected) {
				model.addAttribute("message", "You are not assigned to subtask you selected as affected");
				return "error";
			}

			// saving default subtasks productivity

			Productivity defTasks = new Productivity();
			defTasks.setDate(productivityForm.getDate());

			defTasks.setEmployee(employee);
			defTasks.setNotes(productivityForm.getReasonLow());
			defTasks.setSubtask(subtask);

			defTasks.setStartTime(productivityForm.getStartTime());
			defTasks.setEndTime(realEndWorkingTime);
			defTasks.setUnitsCompleted(productivityForm.getUnitsCompleted());
			defTasks.setDuration(adjusted);
			defTasks.setAffectedSubtaskId(affectedSubtaskID);
			defTasks.setAffectedTaskId(affectedTaskID);
			defTasks.setProjectId(project.getId());
			productivityRepository.save(defTasks);
		}

		return "redirect:/employee/view-productivity-logs";
	}

	@GetMapping("/employee/view-productivity-logs")
	public String employeeViewProductivityLogs(Model model, Principal principal,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "5") int size) {

		String username = principal.getName();
		Employee employee = employeeRepository.findByUsername(username);
		Pageable pageable = PageRequest.of(page, size, Sort.by("date").descending());
		Page<Productivity> logPage = productivityRepository.findByEmployee(employee, pageable);

		model.addAttribute("canDelete", false);
		model.addAttribute("logPage", logPage);
		model.addAttribute("currentPage", page);
		model.addAttribute("totalPages", logPage.getTotalPages());
		return "employee-productivity-logs";
	}

	@ResponseBody
	@GetMapping("/fetch-tasks/{projectId}")
	public List<TaskDTO> fetchTasks(@PathVariable Long projectId) {
		return taskRepository.findByProjectId(projectId).stream().map(t -> new TaskDTO(t.getId(), t.getTaskName()))
				.toList();
	}

	@ResponseBody
	@GetMapping("/fetch-subtasks/{taskId}")
	public List<SubtaskDTO> fetchSubtasks(@PathVariable Long taskId) {
		return subtaskRepository.findByTasks_Id(taskId).stream().map(
				s -> new SubtaskDTO(s.getId(), s.getSubtaskName(), s.getUnitType().name(), s.getTargetProductivity()))
				.toList();
	}

	@GetMapping("/fetch-projects")
	@ResponseBody
	public List<ProjectDTO> fetchProjects() {
		return projectRepository.findBySubTaskStatus(SubTaskStatus.OPEN).stream()
				.map(p -> new ProjectDTO(p.getId(), p.getProjectName())).toList();
	}
} 