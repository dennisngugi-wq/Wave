package ddd.wave.controller;

import java.security.Principal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.config.CompanyActivity;
import ddd.wave.entity.BackfillRequest;
import ddd.wave.entity.Employee;
import ddd.wave.repo.BackfillRequestRepository;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.ProjectAssignmentRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.service.BackfillService;
import ddd.wave.service.SharedDowntime;

/**
 * What a person asks for themselves on the Backfill page: time they could not log on the day (always approved by their
 * supervisor or manager first), whether it was work, a public holiday or leave. Days still to come are entered on the
 * entry page, under the Company Downtime task.
 */
@Controller
public class BackfillRequestForm {

	private final EmployeeRepository employees;
	private final SubtaskRepository subtasks;
	private final TaskRepository tasks;
	private final ProjectAssignmentRepository assignments;
	private final BackfillRequestRepository requests;
	private final BackfillService service;
	private final ProjectRepository projects;
	private final SharedDowntime shared;

	public BackfillRequestForm(EmployeeRepository employees, SubtaskRepository subtasks, TaskRepository tasks,
			ProjectAssignmentRepository assignments, BackfillRequestRepository requests, BackfillService service, ProjectRepository projects, SharedDowntime shared) {
		this.projects = projects;
		this.shared = shared;
		this.employees = employees;
		this.subtasks = subtasks;
		this.tasks = tasks;
		this.assignments = assignments;
		this.requests = requests;
		this.service = service;
	}

	private static String back(RedirectAttributes ra, String message, boolean ok) {
		ra.addFlashAttribute("waveNotice", message);
		ra.addFlashAttribute("waveNoticeType", ok ? "success" : "error");
		return "redirect:/backfill";
	}

	private static LocalDate date(String s) {
		try {
			return LocalDate.parse(s);
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static LocalTime time(String s) {
		try {
			return LocalTime.parse(s);
		} catch (RuntimeException e) {
			return null;
		}
	}

	@PostMapping("/backfill/request-work")
	public String work(@RequestParam String date, @RequestParam(required = false) Long projectId,
			@RequestParam(required = false) Long taskId, @RequestParam(required = false) Long subtaskId,
			@RequestParam String start, @RequestParam String end, @RequestParam(defaultValue = "0") int breakMinutes,
			@RequestParam(defaultValue = "0") int lunchMinutes,
			@RequestParam(defaultValue = "0") int units, @RequestParam(required = false) String reason,
			Principal who, RedirectAttributes ra) {
		Employee me = employees.findByUsername(who.getName());
		if (me == null) return back(ra, "Only staff records can request a backfill.", false);
		LocalDate day = date(date), today = LocalDate.now();
		if (day == null || !day.isBefore(today) || day.isBefore(today.minusDays(31))) {
			return back(ra, "Backfill is for a day already passed, up to 31 days back.", false);
		}
		if (projectId == null || taskId == null || subtaskId == null) return back(ra, "Choose the project, task and subtask.", false);
		if (breakMinutes < 0 || lunchMinutes < 0) return back(ra, "Break and lunch are minutes, 0 or more.", false);
		breakMinutes += lunchMinutes;
		var mine = assignments.findByEmployeeId(me.getId());
		if (!mine.isEmpty() && mine.stream().noneMatch(a -> a.getProjectId().equals(projectId))) {
			return back(ra, "You are not assigned to that project.", false);
		}
		shared.link(projectId);
		boolean fits = tasks.findByProjectId(projectId).stream().anyMatch(t -> t.getId().equals(taskId))
				&& subtasks.findByTasks_Id(taskId).stream().anyMatch(s -> s.getId().equals(subtaskId));
		if (!fits) return back(ra, "That subtask is not part of the project and task you chose.", false);
		LocalTime from = time(start), to = time(end);
		if (from == null || to == null || !to.isAfter(from)) return back(ra, "Enter a start time and a later end time.", false);
		if (breakMinutes < 0 || breakMinutes >= Duration.between(from, to).toMinutes()) return back(ra, "The break is longer than the work.", false);
		if (units < 0 || units > 100_000_000) return back(ra, "Enter the units as a positive number.", false);
		String why = reason == null ? "" : reason.trim();
		if (why.length() < 5 || why.length() > 300) return back(ra, "Say why it was not logged on the day (5 to 300 characters).", false);
		boolean repeat = requests.findByEmployeeIdOrderByRequestedAtDesc(me.getId()).stream()
				.anyMatch(r -> BackfillRequest.PENDING.equals(r.getStatus()) && BackfillRequest.WORK.equals(r.getKind())
						&& r.getForDate().equals(day) && r.getStartTime().isBefore(to) && from.isBefore(r.getEndTime()));
		if (repeat) return back(ra, "You already have a request waiting for those hours.", false);
		BackfillRequest r = new BackfillRequest();
		r.setKind(BackfillRequest.WORK);
		r.setForDate(day);
		r.setProjectId(projectId);
		r.setTaskId(taskId);
		r.setSubtaskId(subtaskId);
		r.setStartTime(from);
		r.setEndTime(to);
		r.setBreakMinutes(breakMinutes);
		r.setUnitsCompleted(units);
		r.setReason(why);
		service.submit(r, me);
		return back(ra, "Sent. Its status is below: waiting approval.", true);
	}

	@PostMapping("/backfill/request-leave")
	public String leave(@RequestParam String date, @RequestParam(defaultValue = "1") int days,
			@RequestParam String leaveType, @RequestParam(required = false) String reason,
			@RequestParam(required = false) Long projectId,
			@RequestParam(required = false) String start, @RequestParam(required = false) String end, Principal who, RedirectAttributes ra) {
		Employee me = employees.findByUsername(who.getName());
		if (me == null) return back(ra, "Only staff records can request a backfill.", false);
		LocalDate day = date(date), today = LocalDate.now();
		if (day == null || !day.isBefore(today) || day.isBefore(today.minusDays(31))) {
			return back(ra, "Backfill is for a day already passed, up to 31 days back.", false);
		}
		if (days < 1 || days > 31) return back(ra, "Enter 1 to 31 working days.", false);
		if (!CompanyActivity.LEAVE_TYPES.contains(leaveType) && !"Public Holiday".equals(leaveType)) return back(ra, "Choose the type.", false);
		var away = CompanyActivity.leaveDays(day, days, "Public Holiday".equals(leaveType) ? null : me.getOffice());
		if (!away.get(away.size() - 1).isBefore(today)) return back(ra, "Those working days run into today or later. Choose fewer days.", false);
		String why = reason == null ? "" : reason.trim();
		if (why.length() < 5 || why.length() > 300) return back(ra, "Say why it was not logged on the day (5 to 300 characters).", false);
		boolean repeat = requests.findByEmployeeIdOrderByRequestedAtDesc(me.getId()).stream()
				.anyMatch(r -> BackfillRequest.PENDING.equals(r.getStatus()) && BackfillRequest.LEAVE.equals(r.getKind())
						&& r.getForDate().equals(day));
		if (repeat) return back(ra, "You already have a request waiting for that day.", false);
		BackfillRequest r = new BackfillRequest();
		r.setKind(BackfillRequest.LEAVE);
		r.setForDate(day);
		r.setDays(days);
		r.setLeaveType(leaveType);
		// a whole day unless times were typed (half a day, say)
		LocalTime from = time(start), to = time(end);
		boolean typed = from != null && to != null && to.isAfter(from);
		r.setStartTime(typed ? from : LocalTime.of(8, 0));
		r.setEndTime(typed ? to : LocalTime.of(17, 0));
		r.setReason(why);
		// recorded on the project chosen, under its Company Downtime task, so it shows in the logs and reports
		if (projectId == null || projects.findById(projectId).isEmpty()) return back(ra, "Choose the project.", false);
		var mine = assignments.findByEmployeeId(me.getId());
		if (!mine.isEmpty() && mine.stream().noneMatch(a -> a.getProjectId().equals(projectId))) {
			return back(ra, "You are not assigned to that project.", false);
		}
		shared.link(projectId);
		tasks.findByProjectId(projectId).stream().filter(t -> SharedDowntime.COMPANY_TASK.equalsIgnoreCase(t.getTaskName().trim()))
				.findFirst().ifPresent(t -> subtasks.findByTasks_Id(t.getId()).stream()
						.filter(x -> leaveType.equalsIgnoreCase(x.getSubtaskName().trim())).findFirst().ifPresent(x -> {
							r.setProjectId(projectId);
							r.setTaskId(t.getId());
							r.setSubtaskId(x.getId());
						}));
		if (r.getSubtaskId() == null) return back(ra, leaveType + " is not set up under Company Downtime.", false);
		service.submit(r, me);
		return back(ra, "Sent. Its status is below: waiting approval.", true);
	}
}
