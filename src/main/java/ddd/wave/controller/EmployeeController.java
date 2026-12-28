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
import org.springframework.validation.BindingResult;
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
	private ddd.wave.service.NoticeService noticeService;

	@Autowired
	private ddd.wave.repo.UserRepository waveUsers;


	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.SupervisorScope supervisorScope;


	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.repo.LiveSessionRepository liveSessions;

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

	@Autowired
	private ddd.wave.repo.LeavePeriodRepository leavePeriods;

	/** Longest single entry accepted; anything longer almost always means a forgotten timer. */
	private static final Duration MAX_ENTRY = Duration.ofHours(16);

	@org.springframework.beans.factory.annotation.Value("${wave.default.taskNames}")
	private String downtimeTaskName;

	@Value("#{'${wave.default.subtaskNames}'.split(',')}")
	private List<String> defaultSubtaskNames;

	@GetMapping("/employee/fill-productivity")
	public String employeeFillProductivity(Model model, Principal principal, HttpServletResponse response,
			@org.springframework.web.bind.annotation.CookieValue(value = "waveDay", required = false) String deviceDay) {

		response.setHeader("Cache-Control", "no-cache, no-store, must-revalidate");
		response.setHeader("Pragma", "no-cache");
		response.setDateHeader("Expires", 0);

		String username = principal.getName();
		Employee employee = employeeRepository.findByUsername(username);
		if (employee == null) return "redirect:/profile"; // an account that is not an employee record (e.g. a solutions manager)

		ProductivityForm form = new ProductivityForm();
		form.setEmployeeId(employee.getId());
		form.setDate(LocalDate.now());
		dayTotals(model, employee, today(deviceDay));
		// A timer still running on the server, used if this browser has lost its own copy.
		liveSessions.findById(employee.getId())
				.filter(s -> System.currentTimeMillis() - s.getStartedAt() < java.time.Duration.ofDays(7).toMillis())
				.ifPresent(s -> model.addAttribute("live", s));
		model.addAttribute("continueEntry", continuable(employee, today(deviceDay)));

		// Ensure blank
		form.setSelectedProjectId(null);
		form.setBreakTime("00:00");

		model.addAttribute("subtasks", new ArrayList<String>());
		model.addAttribute("productivityForm", form);
		model.addAttribute("projects", projectRepository.findAll());
		model.addAttribute("defaultSubtaskNames", defaultSubtaskNames);
		LocalDate now = today(deviceDay);
		leavePeriods.findByEmployee(employee).stream().filter(l -> l.covers(now)).findFirst()
				.ifPresent(l -> model.addAttribute("leaveNow", l));
		
		return "employee-productivity-form";
	}

	@PostMapping("/employee/fill-productivity")
	public String submitProductivity(@ModelAttribute("productivityForm") ProductivityForm productivityForm,
			BindingResult result, Model model, @ModelAttribute("currentUser") String username,
			org.springframework.web.servlet.mvc.support.RedirectAttributes redirect, jakarta.servlet.http.HttpServletRequest request) {
		return saveEntry(productivityForm, result, model, username, redirect, request.isUserInRole("ADMIN") || request.isUserInRole("SUPERADMIN"));
	}

	/** {@code manualAllowed}: admins, and supervisors entering time for their team, may type the times in. */
	private String saveEntry(ProductivityForm productivityForm, BindingResult result, Model model, String username,
			org.springframework.web.servlet.mvc.support.RedirectAttributes redirect, boolean manualAllowed) {

		// Binding problems (e.g. text in a number field) are reported on the field itself.
		if (result.hasErrors()) {
			return formWithErrors(model);
		}

		// ---- Stage 1: field checks that need no database ----
		if (productivityForm.getSelectedProjectId() == null) {
			result.rejectValue("selectedProjectId", "required", "Select a project.");
		}
		if (productivityForm.getSelectedTaskId() == null) {
			result.rejectValue("selectedTaskId", "required", "Select a task.");
		}
		if (productivityForm.getSelectedSubtaskId() == null) {
			result.rejectValue("selectedSubtaskId", "required", "Select a subtask.");
		}
		if (productivityForm.getStartTime() == null) {
			result.rejectValue("startTime", "required", "Start time is missing. Click Start Tracking.");
		}
		if (productivityForm.getEndTime() == null) {
			result.rejectValue("endTime", "required", "End time is missing. Click Stop Tracking.");
		}
		// An end time that is not after the start time means the entry ran past
		// midnight (e.g. 23:50 -> 01:00), so it is treated as ending the next day.
		if (productivityForm.getStartTime() != null && productivityForm.getEndTime() != null
				&& productivityForm.getEndTime().equals(productivityForm.getStartTime())) {
			result.rejectValue("endTime", "order", "Start and end time are the same, so there is no time to record.");
		}

		// Night-shift rules for typed entries.
		if ("MANUAL".equals(productivityForm.getEntryMode()) && productivityForm.getStartTime() != null
				&& productivityForm.getEndTime() != null
				&& !productivityForm.getEndTime().equals(productivityForm.getStartTime())) {
			boolean ranOver = productivityForm.getEndTime().isBefore(productivityForm.getStartTime());
			if (productivityForm.isNightShift() && productivityForm.isContinuesPrev()) {
				result.rejectValue("startTime", "night", "Tick only one of the two night-shift boxes.");
			} else if (productivityForm.isNightShift() && !ranOver) {
				result.rejectValue("endTime", "night",
						"Night shift: the end time must be earlier than the start time, because the shift ends the next day.");
			} else if (!productivityForm.isNightShift() && ranOver) {
				result.rejectValue("endTime", "order",
						"The end time must be after the start time. For a night shift tick \"Shift ends the next day\".");
			}
			if (productivityForm.isContinuesPrev() && productivityForm.getStartTime().getHour() >= 12) {
				result.rejectValue("startTime", "continues",
						"\"Continues last night's shift\" is only for the part after midnight: start before 12:00.");
			}
		}

		LocalTime breakTime = LocalTime.MIDNIGHT;
		try {
			if (productivityForm.getBreakTime() != null && !productivityForm.getBreakTime().isBlank()) {
				breakTime = LocalTime.parse(productivityForm.getBreakTime().trim());
			}
		} catch (DateTimeParseException e) {
			result.rejectValue("breakTime", "format",
					"Use HH:mm, e.g. 00:00 for no break, 01:00 for one hour, 02:30 for 2h 30m.");
		}

		boolean manual = "MANUAL".equals(productivityForm.getEntryMode());
		List<LocalTime[]> segments = new ArrayList<>();
		if (productivityForm.getBreaks() != null && !productivityForm.getBreaks().isBlank()) {
			try {
				for (String part : productivityForm.getBreaks().split(",")) {
					String[] ends = part.trim().split("-");
					LocalTime from = LocalTime.parse(ends[0]), to = LocalTime.parse(ends[1]);
					if (!from.equals(to)) segments.add(new LocalTime[] { from, to });
				}
			} catch (DateTimeParseException | ArrayIndexOutOfBoundsException e) {
				result.rejectValue("breakTime", "format", "A break time could not be read. Enter the breaks again.");
			}
		}
		if (segments.size() > 30) {
			result.rejectValue("breakTime", "many", "That is more breaks than one entry can hold.");
		}
		// Typed entries are checked against the breaks themselves; the timer's own total is trusted.
		if (manual && !result.hasErrors() && productivityForm.getStartTime() != null
				&& productivityForm.getEndTime() != null) {
			LocalTime start = productivityForm.getStartTime();
			long span = Productivity.minutesBetween(start, productivityForm.getEndTime()), used = 0, total = 0;
			segments.sort(java.util.Comparator.comparingLong(s -> Productivity.minutesBetween(start, s[0])));
			for (LocalTime[] s : segments) {
				long from = Productivity.minutesBetween(start, s[0]), length = Productivity.minutesBetween(s[0], s[1]);
				if (from < used || from + length > span) {
					result.rejectValue("breakTime", "outside",
							"Breaks must be inside the working hours and must not overlap.");
					break;
				}
				used = from + length;
				total += length;
			}
			if (!result.hasErrors() && !segments.isEmpty()) breakTime = LocalTime.MIN.plusMinutes(total);
			LocalDate day = productivityForm.getDate(), today = LocalDate.now();
			String pickedTask = productivityForm.getSelectedTaskId() == null ? ""
					: taskRepository.findById(productivityForm.getSelectedTaskId()).map(Task::getTaskName).orElse("");
			String pickedSub = productivityForm.getSelectedSubtaskId() == null ? ""
					: subtaskRepository.findById(productivityForm.getSelectedSubtaskId()).map(Subtask::getSubtaskName).orElse("");
			boolean leaveDaysPicked = ddd.wave.config.CompanyActivity.isLeave(pickedSub);
			boolean planned = ddd.wave.config.CompanyActivity.PLANNED.equalsIgnoreCase(pickedTask.trim())
					|| (ddd.wave.service.SharedDowntime.COMPANY_TASK.equalsIgnoreCase(pickedTask.trim()) && ddd.wave.config.CompanyActivity.isDayOff(pickedSub));
			// Planned leave is booked ahead (today to a year on); leave days may start a month back to a year on;
			// everything else is for the last 31 days. One day of slack, because the person's clock can differ from the server's.
			LocalDate from = planned && !leaveDaysPicked ? today.minusDays(1) : today.minusDays(31);
			LocalDate to = planned || leaveDaysPicked ? today.plusDays(366) : today.plusDays(1);
			if (day == null || day.isBefore(from) || day.isAfter(to)) {
				result.rejectValue("startTime", "date", planned ? "Planned leave is booked for today or a later date, up to a year ahead."
						: day != null && day.isAfter(to) ? "Work cannot be entered for a future date. Only planned leave can be booked ahead."
						: "Pick a date from the last 31 days.");
			}
		}

		int practice = 0;
		if (productivityForm.getTypingPractice() != null && !productivityForm.getTypingPractice().isBlank()) {
			try {
				LocalTime t = LocalTime.parse(productivityForm.getTypingPractice().trim());
				practice = t.getHour() * 60 + t.getMinute();
			} catch (DateTimeParseException e) {
				result.rejectValue("typingPractice", "format", "Typing practice must be hours and minutes, e.g. 00:30.");
			}
		}

		if (productivityForm.getUnitsCompleted() < 0) {
			result.rejectValue("unitsCompleted", "negative", "Units completed cannot be negative.");
		}
		if (productivityForm.getReasonLow() == null) {
			productivityForm.setReasonLow("");
		}
		if (result.hasErrors()) {
			return formWithErrors(model);
		}

		// ---- Stage 2: checks against the database ----
		Optional<Project> projectOp = projectRepository.findById(productivityForm.getSelectedProjectId());
		if (projectOp.isEmpty()) {
			result.rejectValue("selectedProjectId", "closed",
					"This project is closed or does not exist, so you cannot log productivity for it.");
			return formWithErrors(model);
		}
		Project project = projectOp.get();
		// The project list only offers open projects, but the server must hold the same line for hand-made requests.
		if (!ddd.wave.config.CompanyActivity.PROJECT.equals(project.getProjectName())
				&& (project.isArchived() || project.getSubTaskStatus() == SubTaskStatus.CLOSED)) {
			result.rejectValue("selectedProjectId", "closed",
					"This project is closed or archived, so you cannot log productivity for it.");
			return formWithErrors(model);
		}
		if (!project.isEnabled()) {
			result.rejectValue("selectedProjectId", "disabled",
					"This project is switched off by an admin, so you cannot log productivity for it.");
			return formWithErrors(model);
		}
		// A holiday or leave picked under the Company Downtime task.
		boolean dayOff = ddd.wave.service.SharedDowntime.COMPANY_TASK.equalsIgnoreCase(
				taskRepository.findById(productivityForm.getSelectedTaskId()).map(t -> t.getTaskName().trim()).orElse(""))
				&& ddd.wave.config.CompanyActivity.isDayOff(subtaskRepository.findById(productivityForm.getSelectedSubtaskId())
						.map(Subtask::getSubtaskName).orElse(""));
		if (!"MANUAL".equals(productivityForm.getEntryMode()) && dayOff) {
			result.rejectValue("selectedSubtaskId", "timer", "A holiday or leave is not timed.");
			return formWithErrors(model);
		}

		Optional<Subtask> subtaskOpt = subtaskRepository.findById(productivityForm.getSelectedSubtaskId());
		if (subtaskOpt.isEmpty()) {
			result.rejectValue("selectedSubtaskId", "invalid", "That subtask does not exist. Select another.");
			return formWithErrors(model);
		}
		Subtask subtask = subtaskOpt.get();

		// The three choices must belong together: subtask -> task -> project.
		if (taskRepository.findByProjectId(project.getId()).stream()
				.noneMatch(t -> t.getId().equals(productivityForm.getSelectedTaskId()))) {
			result.rejectValue("selectedTaskId", "mismatch", "That task is not part of the chosen project.");
			return formWithErrors(model);
		}
		if (subtaskRepository.findByTasks_Id(productivityForm.getSelectedTaskId()).stream()
				.noneMatch(x -> x.getId().equals(subtask.getId()))) {
			result.rejectValue("selectedSubtaskId", "mismatch", "That subtask is not part of the chosen task.");
			return formWithErrors(model);
		}

		if (!subtask.isEnabled() || taskRepository.findById(productivityForm.getSelectedTaskId()).map(t -> !t.isEnabled()).orElse(false)) {
			result.rejectValue("selectedSubtaskId", "disabled",
					"This task or subtask is switched off by an admin, so you cannot log productivity for it.");
			return formWithErrors(model);
		}

		boolean isEmployeeAssigned = subtask.getEmployees().stream().anyMatch(e -> e.getUsername().equals(username));
		// Assigned to the whole project: any open subtask of it is theirs to pick.
		boolean viaProject = !isEmployeeAssigned && productivityForm.getSelectedProjectId() != null
				&& employeeRepository.findByUsername(username) != null
				&& projectAssignments.existsByProjectIdAndEmployeeId(productivityForm.getSelectedProjectId(),
						employeeRepository.findByUsername(username).getId())
				&& subtasksOfAssignedProjects(employeeRepository.findByUsername(username).getId()).contains(subtask.getId());
		// Someone with no assigned work yet may enter time on any open subtask for the time being.
		boolean noAssignedWork = !isEmployeeAssigned && subtask.getSubTaskStatus() == SubTaskStatus.OPEN
				&& !subtask.isPendingOrDeclined() && hasNoAssignedWork(employeeRepository.findByUsername(username));
		if (!isEmployeeAssigned && !viaProject && !noAssignedWork && !openToAll().contains(subtask.getId())) {
			result.rejectValue("selectedSubtaskId", "unassigned",
					"You are not assigned to this subtask. Ask your supervisor to assign you, or pick another.");
			return formWithErrors(model);
		}

		Employee employee = employeeRepository.findByUsername(username);
		if (employee == null) {
			result.reject("employee.missing", "We could not find your employee record. Contact your Admin.");
			return formWithErrors(model);
		}

		Duration breakDuration = Duration.between(LocalTime.MIN, breakTime);
		Duration total = Duration.between(productivityForm.getStartTime(), productivityForm.getEndTime());
		if (total.isNegative()) {
			total = total.plusHours(24); // crossed midnight
		}
		Duration adjusted = total.minus(breakDuration);

		if (adjusted.isNegative() || adjusted.isZero()) {
			result.rejectValue("breakTime", "unrealistic",
					"Your break is as long as, or longer than, the time worked. Check the break time.");
			return formWithErrors(model);
		}

		if (adjusted.compareTo(MAX_ENTRY) > 0) {
			result.rejectValue("endTime", "toolong",
					"This entry is longer than " + MAX_ENTRY.toHours()
							+ " hours, so the timer was probably left running. Pause it for breaks and stop it when you finish.");
			return formWithErrors(model);
		}

		double fractionalHours = adjusted.toMinutes() / 60.0;
		LocalTime realEndWorkingTime = productivityForm.getEndTime().minus(breakDuration);
		// Downtime is recorded under a project's downtime task; the same names under the company project are not.
		boolean isDefaultSubtask = isDowntime(productivityForm.getSelectedTaskId());

		if (!isDefaultSubtask) {
			double perHour = productivityForm.getUnitsCompleted() / fractionalHours;
			if (subtask.getUpperBoundProductivity() > 0 && perHour > subtask.getUpperBoundProductivity()) {
				result.rejectValue("unitsCompleted", "unrealistic",
						"This looks unrealistically high for the time worked. Check the number or consult your manager.");
			}
			if (result.hasErrors()) {
				return formWithErrors(model);
			}
		}

		if (Duration.ofMinutes(practice).compareTo(adjusted) > 0) {
			result.rejectValue("typingPractice", "long", "Typing practice cannot be longer than the time worked.");
			return formWithErrors(model);
		}
		// A past day entered now is a late entry: it is marked in the logs and needs a reason.
		String lateReason = productivityForm.getLateReason() == null ? "" : productivityForm.getLateReason().trim();
		boolean late = manual && productivityForm.getDate() != null && productivityForm.getDate().isBefore(LocalDate.now())
				&& !ddd.wave.config.CompanyActivity.isLeave(subtask.getSubtaskName());
		if (late && lateReason.length() < 5) {
			result.rejectValue("lateReason", "required",
					"This day is in the past, so it is recorded as a late entry. Say briefly why it was not entered on the day.");
			return formWithErrors(model);
		}
		if (lateReason.length() > 300) lateReason = lateReason.substring(0, 300);
		final String lateNote = late ? lateReason : null;
		final java.time.LocalDateTime recordedAt = java.time.LocalDateTime.now();
		// A night shift is counted under the day it started.
		if (manual && (productivityForm.isNightShift() || productivityForm.isContinuesPrev())) {
			productivityForm.setDate(productivityForm.getDate().minusDays(1));
		}

		// Leave is the "Leave Days" subtask: it starts today and lasts the number of working days given.
		boolean leave = ddd.wave.config.CompanyActivity.isLeave(subtask.getSubtaskName());
		// Staff log their time with the automatic timer. Typing the times in by hand is for office admins and super admins
		// (booking leave is the one thing a person still does by date).
		// Holidays and leave under Company Downtime are also entered by date: today or ahead. Passed days are backfilled.
		boolean companyEntry = dayOff;
		if (manual && companyEntry && !manualAllowed && productivityForm.getDate().isBefore(LocalDate.now())) {
			result.rejectValue("startTime", "passed", "That day has passed. Send it from Backfill Requests for approval.");
			return formWithErrors(model);
		}
		if (manual && !leave && !companyEntry && !manualAllowed) {
			result.rejectValue("startTime", "manual", "Manual entry is only available to admins. Use the automatic timer, or ask your supervisor or an admin to enter the time.");
			return formWithErrors(model);
		}
		LocalDate today = LocalDate.now();
		String leaveType = productivityForm.getLeaveType() == null ? "" : productivityForm.getLeaveType().trim();
		int daysAway = leave && productivityForm.getLeaveDays() != null ? productivityForm.getLeaveDays() : 1;
		if (leave) {
			if (!manual) {
				result.rejectValue("startTime", "timer", "Leave is not timed. Choose Manual entry.");
				return formWithErrors(model);
			}
			if (!ddd.wave.config.CompanyActivity.LEAVE_TYPES.contains(leaveType)) {
				result.rejectValue("startTime", "type", "Pick the type of leave.");
				return formWithErrors(model);
			}
			if (daysAway < 1 || daysAway > 60) {
				result.rejectValue("startTime", "days", "Number of leave days must be between 1 and 60.");
				return formWithErrors(model);
			}
			productivityForm.setNightShift(false);
			productivityForm.setContinuesPrev(false);
		}
		// Leave starts on the date picked: up to a month back (a day more than two days old goes for approval) or a year ahead.
		final LocalDate leaveStart = leave && productivityForm.getDate() != null ? productivityForm.getDate() : today;
		if (leave && (leaveStart.isBefore(today.minusDays(31)) || leaveStart.isAfter(today.plusDays(366)))) {
			result.rejectValue("startTime", "date", "Leave can start from a month back to a year ahead.");
			return formWithErrors(model);
		}
		List<LocalDate> days = leave ? ddd.wave.config.CompanyActivity.leaveDays(leaveStart, daysAway, employee.getOffice())
				: List.of(productivityForm.getDate());
		if (leave) productivityForm.setDate(days.get(0));
		// Booked leave does not stop anyone from recording work on those days; only two leaves may not overlap.
		var clash = !leave ? java.util.Optional.<ddd.wave.entity.LeavePeriod>empty() : leavePeriods.findByEmployee(employee).stream()
				.filter(l -> days.stream().anyMatch(l::covers)).findFirst();
		if (clash.isPresent()) {
			var l = clash.get();
			result.rejectValue("startTime", "onleave", "This overlaps " + l.getLeaveType() + " from " + l.getFromDate() + " to " + l.getToDate() + ".");
			return formWithErrors(model);
		}

		// A running timer could never be saved once today is leave, so it has to be ended first.
		if (leave && days.contains(today) && liveSessions.findById(employee.getId())
				.filter(s -> System.currentTimeMillis() - s.getStartedAt() < Duration.ofHours(16).toMillis()).isPresent()) {
			result.rejectValue("startTime", "timer", "A timer is still running. Press End day first, then enter the leave.");
			return formWithErrors(model);
		}

		// "Night shift" ticked on the timer: time started after midnight counts under the day the shift began.
		// A timer started before noon is taken as after midnight; an evening start already has the right date.
		final boolean carried = !manual && !leave && productivityForm.isSameShift() && productivityForm.getDate() != null
				&& productivityForm.getStartTime() != null && productivityForm.getStartTime().getHour() < 12;
		if (carried) {
			productivityForm.setDate(productivityForm.getDate().minusDays(1));
		}

		// The same timed day must not be saved twice, e.g. from two computers.
		if (!manual && productivityRepository
				.findByEmployee(employee, org.springframework.data.domain.PageRequest.of(0, 100,
						org.springframework.data.domain.Sort.by("date").descending()))
				.getContent().stream().anyMatch(p -> p.getDate().equals(productivityForm.getDate())
						&& "AUTO".equals(p.getEntryMode()) && p.getStartTime().equals(productivityForm.getStartTime()))) {
			result.rejectValue("startTime", "saved", "This timed day is already saved. Check My Logs.");
			return formWithErrors(model);
		}

		// A typed-in entry must not cover time that is already logged that day (it would be counted twice).
		// Night shifts and leave are left out: their times cross midnight or are not real working hours.
		if (manual && !leave && !productivityForm.isNightShift() && !productivityForm.isContinuesPrev()
				&& productivityForm.getStartTime() != null && productivityForm.getEndTime() != null
				&& productivityForm.getEndTime().isAfter(productivityForm.getStartTime())) {
			java.time.LocalTime from = productivityForm.getStartTime(), to = productivityForm.getEndTime();
			var overlap = productivityRepository
					.findByEmployee(employee, org.springframework.data.domain.PageRequest.of(0, 300,
							org.springframework.data.domain.Sort.by("date").descending()))
					.getContent().stream()
					.filter(p -> productivityForm.getDate().equals(p.getDate()) && p.getStartTime() != null && p.getEndTime() != null
							&& p.getEndTime().isAfter(p.getStartTime()) && !p.isNightShift()
							&& (p.getSubtask() == null || !ddd.wave.config.CompanyActivity.isLeave(p.getSubtask().getSubtaskName()))
							&& p.getStartTime().isBefore(to) && from.isBefore(p.getEndTime()))
					.findFirst();
			if (overlap.isPresent()) {
				var p = overlap.get();
				java.time.format.DateTimeFormatter hm = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
				result.rejectValue("startTime", "overlap", "You already logged " + p.getStartTime().format(hm) + " to "
						+ p.getEndTime().format(hm) + " on this day" + (p.getSubtask() == null ? "" : " (" + p.getSubtask().getSubtaskName().trim() + ")")
						+ ". Change the times, or correct that entry in My Logs.");
				return formWithErrors(model);
			}
		}

		// More than two days past: not saved now. It is sent for approval, and only then reaches the logs.
		boolean backfillDay = manual && ddd.wave.service.BackfillService.needsApproval(leave ? leaveStart : productivityForm.getDate(), today);
		if (backfillDay && !isDefaultSubtask && breakTime != null) {
			if (lateReason.length() < 5) {
				result.rejectValue("lateReason", "required",
						"This day is more than 2 days ago, so it needs approval. Say briefly why it was not entered on the day.");
				return formWithErrors(model);
			}
			var req = new ddd.wave.entity.BackfillRequest();
			req.setKind(leave ? ddd.wave.entity.BackfillRequest.LEAVE : ddd.wave.entity.BackfillRequest.WORK);
			req.setForDate(leave ? leaveStart : productivityForm.getDate());
			req.setDays(leave ? daysAway : 1);
			req.setLeaveType(leave ? leaveType : null);
			req.setProjectId(project.getId());
			req.setTaskId(productivityForm.getSelectedTaskId());
			req.setSubtaskId(subtask.getId());
			req.setStartTime(productivityForm.getStartTime());
			req.setEndTime(productivityForm.getEndTime());
			req.setBreakMinutes((int) breakDuration.toMinutes());
			req.setUnitsCompleted(leave ? 0 : productivityForm.getUnitsCompleted());
			req.setNightShift(!leave && (productivityForm.isNightShift() || productivityForm.isContinuesPrev()));
			req.setNotes(productivityForm.getReasonLow());
			req.setReason(lateReason);
			backfills.submit(req, employee);
			redirect.addFlashAttribute("waveNotice", "Sent for approval. It is more than 2 days ago, so your supervisor (or project manager, or an admin) must approve it before it appears in your logs.");
			redirect.addFlashAttribute("waveNoticeType", "success");
			return "redirect:/backfill";
		}

		if (!isDefaultSubtask && breakTime != null) {

			// saving productivity
			Productivity entry = new Productivity();
			entry.setDate(productivityForm.getDate());

			entry.setEmployee(employee);
			entry.setNotes(productivityForm.getReasonLow());
			entry.setSubtask(subtask);

			entry.setStartTime(productivityForm.getStartTime());
			entry.setEndTime(productivityForm.getEndTime());
			entry.setBreaks(breakText(segments));
			entry.setNightShift(carried || manual && (productivityForm.isNightShift() || productivityForm.isContinuesPrev()) ? true : null);
			entry.setTypingPracticeMinutes(practice == 0 ? null : practice);
			entry.setEntryMode(manual ? "MANUAL" : "AUTO");
			entry.setUnitsCompleted(productivityForm.getUnitsCompleted());
			entry.setDuration(adjusted);
			entry.setAffectedSubtaskId(subtask.getId());
			entry.setAffectedTaskId(productivityForm.getSelectedTaskId());
			entry.setProjectId(project.getId());
			entry.setRecordedAt(recordedAt);
			entry.setLateReason(lateNote);
			productivityRepository.save(entry);
			if (leave) {
				// one entry for each further day, so reports show the whole leave
				for (LocalDate day : days.subList(1, days.size())) {
					Productivity next = new Productivity();
					next.setDate(day);
					next.setEmployee(employee);
					next.setNotes(entry.getNotes());
					next.setSubtask(subtask);
					next.setStartTime(entry.getStartTime());
					next.setEndTime(entry.getEndTime());
					next.setEntryMode("MANUAL");
					next.setUnitsCompleted(0);
					next.setDuration(adjusted);
					next.setAffectedSubtaskId(subtask.getId());
					next.setAffectedTaskId(productivityForm.getSelectedTaskId());
					next.setProjectId(project.getId());
					next.setRecordedAt(recordedAt);
					productivityRepository.save(next);
				}
				leavePeriods.save(new ddd.wave.entity.LeavePeriod(employee, subtask.getId(), leaveType, days.get(0),
						days.get(days.size() - 1)));
				noticeService.leaveStarted(employee.getId(), leaveType, days.get(0), days.get(days.size() - 1), days.size(), null);
			}
			// Reports list the people on a subtask, so the first leave of a type links the person to it.
			if (!isEmployeeAssigned) {
				subtask.getEmployees().add(employee);
				subtaskRepository.save(subtask);
			}
			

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

						LocalTime breakFrom = segments.isEmpty() ? realEndWorkingTime : segments.get(0)[0];
						prod.setStartTime(breakFrom);
						prod.setEndTime(breakFrom.plus(breakDuration));
						prod.setUnitsCompleted(0);
						prod.setDuration(breakDuration);
						prod.setAffectedSubtaskId(subtask.getId());
						prod.setAffectedTaskId(productivityForm.getSelectedTaskId());
						prod.setProjectId(project.getId());
						prod.setRecordedAt(recordedAt);
						productivityRepository.save(prod);
					}
				}
			}
			
		} else {

			Long affectedTaskID = productivityForm.getAffectedTaskId();
			Long affectedSubtaskID = productivityForm.getAffectedSubtaskId();

			if (affectedTaskID == null || affectedTaskID < 0) {
				result.rejectValue("affectedTaskId", "required", "Select the affected task.");
			}
			if (affectedSubtaskID == null || affectedSubtaskID < 0) {
				result.rejectValue("affectedSubtaskId", "required", "Select the affected subtask.");
			}
			if (result.hasErrors()) {
				return formWithErrors(model);
			}

			Optional<Task> affectedTaskOpt = taskRepository.findById(affectedTaskID);
			Optional<Subtask> affectedSubtaskOpt = subtaskRepository.findById(affectedSubtaskID);

			if (affectedTaskOpt.isEmpty() || affectedSubtaskOpt.isEmpty()) {
				result.rejectValue("affectedSubtaskId", "invalid", "We could not find the affected task or subtask.");
				return formWithErrors(model);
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

			// The affected work must be real work on the same project.
			if (isDowntime(affectedTaskID)
					|| taskRepository.findByProjectId(project.getId()).stream().noneMatch(t -> t.getId().equals(affectedTaskID))
					|| subtaskRepository.findByTasks_Id(affectedTaskID).stream()
							.noneMatch(x -> x.getId().equals(affectedSubtaskID))) {
				result.rejectValue("affectedSubtaskId", "mismatch", "Pick the work on this project that the downtime held up.");
				return formWithErrors(model);
			}

			if (!breakTime.equals(LocalTime.MIDNIGHT)) {

				result.rejectValue("breakTime", "downtime", "Break time for down-time subtasks can only be 00:00.");
				return formWithErrors(model);
			}

			if (!isEmployeeAssignedToAffected) {
				result.rejectValue("affectedSubtaskId", "unassigned", "You are not assigned to the affected subtask you selected.");
				return formWithErrors(model);
			}

			// saving default subtasks productivity

			Productivity defTasks = new Productivity();
			defTasks.setDate(productivityForm.getDate());

			defTasks.setEmployee(employee);
			defTasks.setNotes(productivityForm.getReasonLow());
			defTasks.setSubtask(subtask);

			defTasks.setStartTime(productivityForm.getStartTime());
			defTasks.setEndTime(productivityForm.getEndTime());
			defTasks.setEntryMode(manual ? "MANUAL" : "AUTO");
			defTasks.setNightShift(carried || manual && (productivityForm.isNightShift() || productivityForm.isContinuesPrev()) ? true : null);
			defTasks.setTypingPracticeMinutes(practice == 0 ? null : practice);
			defTasks.setUnitsCompleted(productivityForm.getUnitsCompleted());
			defTasks.setDuration(adjusted);
			defTasks.setAffectedSubtaskId(affectedSubtaskID);
			defTasks.setAffectedTaskId(affectedTaskID);
			defTasks.setProjectId(project.getId());
			defTasks.setRecordedAt(recordedAt);
			defTasks.setLateReason(lateNote);
			productivityRepository.save(defTasks);
		}

		try {
			if (!manual && liveSessions.existsById(employee.getId())) liveSessions.deleteById(employee.getId());
		} catch (org.springframework.dao.OptimisticLockingFailureException e) {
			// a timer ping got there first; the entry is already saved
		}
		redirect.addFlashAttribute("entrySaved", true);
		// The logs open on today, so for an earlier day show that day, or the entry looks lost.
		if (productivityForm.getDate() != null && productivityForm.getDate().isBefore(LocalDate.now())) {
			redirect.addAttribute("from", productivityForm.getDate().toString());
			redirect.addAttribute("to", productivityForm.getDate().toString());
		}
		return "redirect:/employee/view-productivity-logs";
	}

	private static String breakText(List<LocalTime[]> segments) {
		return segments.isEmpty() ? null
				: segments.stream().map(s -> s[0] + "-" + s[1]).collect(java.util.stream.Collectors.joining(", "));
	}

	/** The date on the person's own device, accepted when it is within a day of the server's. */
	private static LocalDate today(String deviceDay) {
		LocalDate server = LocalDate.now();
		try {
			LocalDate device = LocalDate.parse(deviceDay);
			if (!device.isBefore(server.minusDays(1)) && !device.isAfter(server.plusDays(1))) return device;
		} catch (RuntimeException e) {
			// no cookie yet, or not a date
		}
		return server;
	}

	/** What is already saved for today, so the timer can show the whole day. */
	private void dayTotals(Model model, Employee employee, LocalDate day) {
		List<Productivity> rows = productivityRepository
				.findByEmployee(employee, org.springframework.data.domain.PageRequest.of(0, 100,
						org.springframework.data.domain.Sort.by("date").descending()))
				.getContent().stream().filter(p -> day.equals(p.getDate())).toList();
		model.addAttribute("dayWorked", ddd.wave.service.ProductivityLogView.workedMinutes(rows));
		model.addAttribute("dayBreak", ddd.wave.service.ProductivityLogView.breakMinutes(rows));
		model.addAttribute("dayStart", rows.stream().map(Productivity::getStartTime)
				.min(java.util.Comparator.naturalOrder()).map(LocalTime::toString).orElse(""));
	}

	/** Re-render the entry form (values kept, messages shown next to the fields). */
	private String formWithErrors(Model model) {
		model.addAttribute("subtasks", new ArrayList<String>());
		model.addAttribute("projects", projectRepository.findAll());
		model.addAttribute("defaultSubtaskNames", defaultSubtaskNames);
		return "employee-productivity-form";
	}

	private static String hm(long minutes) {
		return (minutes / 60) + "h " + String.format("%02d", minutes % 60) + "m";
	}

	/** The employee's own dashboard: today, this week, last 7 days and the latest entries. */
	@GetMapping("/employee/panel")
	public String employeePanel(Model model, Principal principal) {
		Employee employee = employeeRepository.findByUsername(principal.getName());
		// An account with the employee role that is not an employee record (e.g. an admin given the role too).
		if (employee == null) return "redirect:/profile";
		List<Productivity> all = productivityRepository
				.findByEmployee(employee, PageRequest.of(0, 2000, Sort.by("date").descending().and(Sort.by("startTime").descending())))
				.getContent();
		LocalDate today = LocalDate.now();
		LocalDate weekStart = today.minusDays(today.getDayOfWeek().getValue() - 1L);
		long todayMin = 0, weekMin = 0, todayUnits = 0, todayCount = 0;
		// This week, Monday to Friday. Saturday and Sunday only appear if work was logged on them.
		java.util.Map<LocalDate, Long> perDay = new java.util.LinkedHashMap<>();
		int lastDay = 5;
		for (Productivity p : all) {
			if (!p.getDate().isBefore(weekStart) && p.getDate().getDayOfWeek().getValue() > 5) {
				lastDay = Math.max(lastDay, p.getDate().getDayOfWeek().getValue() + 0);
			}
		}
		for (int i = 0; i < lastDay; i++) perDay.put(weekStart.plusDays(i), 0L);
		for (Productivity p : all) {
			long m = p.getDuration() == null ? 0 : p.getDuration().toMinutes();
			if (p.getDate().equals(today)) { todayMin += m; todayUnits += p.getUnitsCompleted(); todayCount++; }
			if (!p.getDate().isBefore(weekStart)) weekMin += m;
			if (perDay.containsKey(p.getDate())) perDay.merge(p.getDate(), m, Long::sum);
		}
		final long goalMin = 8 * 60;
		long max = Math.max(goalMin, perDay.values().stream().mapToLong(Long::longValue).max().orElse(goalMin));
		List<java.util.Map<String, Object>> bars = new ArrayList<>();
		perDay.forEach((d, m) -> {
			String state = d.isAfter(today) ? "future" : d.equals(today) ? "today" : (m == 0 ? "empty" : "past");
			java.util.Map<String, Object> bar = new java.util.HashMap<>();
			bar.put("label", d.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH));
			bar.put("date", d.getDayOfMonth());
			bar.put("time", state.equals("future") ? "\u2013" : hm(m));
			bar.put("pct", state.equals("future") ? 0 : (int) Math.round(m * 100.0 / max));
			bar.put("state", state);
			bar.put("goal", m >= goalMin);
			bars.add(bar);
		});
		model.addAttribute("goalPct", (int) Math.round(goalMin * 100.0 / max));
		model.addAttribute("weekGoalMet", perDay.entrySet().stream().filter(e -> !e.getKey().isAfter(today) && e.getValue() >= goalMin).count());
		model.addAttribute("weekLabel", weekStart.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)) + " \u2013 " + weekStart.plusDays(lastDay - 1).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)));
		model.addAttribute("todayTime", hm(todayMin));
		model.addAttribute("todayUnits", todayUnits);
		model.addAttribute("todayCount", todayCount);
		model.addAttribute("weekTime", hm(weekMin));
		java.util.Set<Long> everyones = openToAll(); // downtime and leave are not "assigned work"
		// Real work only: open, approved, not downtime or leave, in a live project.
		model.addAttribute("assignedCount", employee.getSubtasks().stream()
				.filter(s -> s.getSubTaskStatus() == SubTaskStatus.OPEN && !s.isPendingOrDeclined() && !"WITHDRAWN".equals(s.getApproval()))
				.filter(s -> !everyones.contains(s.getId()))
				.filter(s -> s.getTasks().stream().noneMatch(this::isShared))
				.filter(s -> s.getTasks().stream().anyMatch(t -> t.getProjects().stream()
						.anyMatch(pr -> !pr.isArchived() && !ddd.wave.config.CompanyActivity.PROJECT.equals(pr.getProjectName()))))
				.count());
		model.addAttribute("bars", bars);
		model.addAttribute("recent", all.stream().limit(6).toList());
		return "employee-dashboard";
	}

	@Autowired
	private ddd.wave.service.ProductivityLogView logView;

	@GetMapping("/employee/view-productivity-logs")
	public String employeeViewProductivityLogs(Model model, Principal principal,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size,
			@RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) Long project, @RequestParam(required = false) String perf,
			@RequestParam(required = false) String q, @RequestParam(required = false) String sort,
			@RequestParam(required = false) String range,
			@org.springframework.web.bind.annotation.CookieValue(value = "waveDay", required = false) String deviceDay) {

		// The page opens on this week; the buttons change it to a month, everything or chosen dates.
		LocalDate today = today(deviceDay);
		LocalDate monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
		LocalDate monthStart = today.withDayOfMonth(1);
		if (from == null && to == null && !"all".equals(range)) {
			boolean last = "lastmonth".equals(range);
			from = last ? monthStart.minusMonths(1) : "month".equals(range) ? monthStart : monday;
			to = last ? monthStart.minusDays(1) : today;
		}

		Employee employee = employeeRepository.findByUsername(principal.getName());
		if (employee == null) return "redirect:/profile"; // an account that is not an employee record
		if (from != null && to != null && from.isAfter(to)) {
			LocalDate t = from; from = to; to = t;
		}
		logView.fill(model, employee, "/employee/view-productivity-logs", false, from, to, project, null, perf, false,
				q, sort, page, size);
		String period = from == null && to == null ? "all"
				: today.equals(to) && monday.equals(from) ? "week"
						: today.equals(to) && monthStart.equals(from) ? "month"
								: monthStart.minusMonths(1).equals(from) && monthStart.minusDays(1).equals(to) ? "lastmonth"
										: "custom";
		model.addAttribute("period", period);
		model.addAttribute("periodLabel", java.util.Map.of("all", "all time", "week", "this week", "month",
				"this month", "lastmonth", "last month", "custom", "selected dates").get(period));
		model.addAttribute("filtersActive", !"week".equals(period) || project != null
				|| (perf != null && !perf.isBlank()) || (q != null && !q.isBlank()));
		if ("all".equals(period)) {
			model.addAttribute("pageHref", model.getAttribute("pageHref").toString().replace("?", "?range=all&"));
		}
		model.addAttribute("canDelete", false);
		model.addAttribute("continueEntry", continuable(employee, today));
		return "employee-productivity-logs";
	}

	/**
	 * The timed entry that was saved last, if it can still be reopened: it is the person's newest entry, it is
	 * from today (or a night shift that started yesterday), and no timer is running. Lets someone who pressed
	 * Save by mistake carry on with the same day.
	 */
	private Productivity continuable(Employee employee, LocalDate today) {
		if (employee == null || liveSessions.existsById(employee.getId())) return null;
		Productivity last = productivityRepository.findByEmployee(employee, PageRequest.of(0, 1, Sort.by("id").descending()))
				.getContent().stream().findFirst().orElse(null);
		// the break row saved with an entry comes right after it, so look one further back
		if (last != null && last.getEntryMode() == null && last.getSubtask() != null
				&& "Break Time".equalsIgnoreCase(last.getSubtask().getSubtaskName().trim())) {
			last = productivityRepository.findByEmployee(employee, PageRequest.of(1, 1, Sort.by("id").descending()))
					.getContent().stream().findFirst().orElse(null);
		}
		if (last == null || !"AUTO".equals(last.getEntryMode()) || last.getSubtask() == null
				|| !last.getSubtask().getId().equals(last.getAffectedSubtaskId())) return null; // downtime is not reopened
		boolean overnight = last.isNightShift();
		if (!last.getDate().equals(today) && !(overnight && last.getDate().equals(today.minusDays(1)))) return null;
		return last;
	}

	public record ContinueEntry(String date, String start, String end, String breaks, long minutes, int units,
			Long projectId, Long taskId, Long subtaskId, String notes) {
	}

	/** Reopens the last timed entry: it is removed and handed back to the browser, which restarts the timer. */
	@ResponseBody
	@PostMapping("/employee/continue-entry/{id}")
	public org.springframework.http.ResponseEntity<?> continueEntry(@PathVariable Long id, Principal principal,
			@org.springframework.web.bind.annotation.CookieValue(value = "waveDay", required = false) String deviceDay) {
		Employee employee = employeeRepository.findByUsername(principal.getName());
		if (employee == null) return org.springframework.http.ResponseEntity.status(403).body(java.util.Map.of("message", "Only employee accounts have a timer."));
		Productivity entry = continuable(employee, today(deviceDay));
		if (entry == null || !entry.getId().equals(id)) {
			return org.springframework.http.ResponseEntity.status(409)
					.body(java.util.Map.of("message", "This entry can no longer be continued. Start a new entry instead."));
		}
		// the break row saved together with it
		productivityRepository.findByEmployee(employee, PageRequest.of(0, 5, Sort.by("id").descending())).getContent()
				.stream()
				.filter(p -> p.getId() > entry.getId() && p.getEntryMode() == null && p.getDate().equals(entry.getDate())
						&& entry.getSubtask().getId().equals(p.getAffectedSubtaskId()) && p.getSubtask() != null
						&& "Break Time".equalsIgnoreCase(p.getSubtask().getSubtaskName().trim()))
				.forEach(productivityRepository::delete);
		productivityRepository.delete(entry);
		java.time.format.DateTimeFormatter hm = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
		return org.springframework.http.ResponseEntity.ok(new ContinueEntry(entry.getDate().toString(),
				entry.getStartTime().format(hm), entry.getEndTime().format(hm),
				entry.getBreaks() == null ? "" : entry.getBreaks(), entry.getDuration().toMinutes(),
				entry.getUnitsCompleted(), entry.getProjectId(), entry.getAffectedTaskId(), entry.getSubtask().getId(),
				entry.getNotes() == null ? "" : entry.getNotes()));
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.repo.ProjectAssignmentRepository projectAssignments;

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.BackfillService backfills;

	/** Open, approved, switched-on subtasks of every project this person is assigned to as a whole. */
	private java.util.Set<Long> subtasksOfAssignedProjects(Long employeeId) {
		java.util.Set<Long> out = new java.util.HashSet<>();
		if (employeeId == null) return out;
		for (var pa : projectAssignments.findByEmployeeId(employeeId)) {
			projectRepository.findById(pa.getProjectId()).ifPresent(p -> {
				if (p.isArchived() || !p.isEnabled() || p.getSubTaskStatus() != SubTaskStatus.OPEN) return;
				for (Task t : p.getTasks()) {
					if (!t.isEnabled() || t.isPendingOrDeclined()) continue;
					for (Subtask st : t.getSubtasks()) {
						if (st.isEnabled() && st.getSubTaskStatus() == SubTaskStatus.OPEN && !st.isPendingOrDeclined()) out.add(st.getId());
					}
				}
			});
		}
		return out;
	}

	@Autowired
	private ddd.wave.service.SharedDowntime sharedDowntime;

	@ResponseBody
	@GetMapping("/fetch-tasks/{projectId}")
	public List<TaskDTO> fetchTasks(@PathVariable Long projectId,
			@RequestParam(name = "for", required = false) Long forEmployee, Principal principal) {
		java.util.Set<Long> mine = assignedSubtasks(forEmployee, principal);
		// The project's own tasks first, then the downtime every project shares.
		sharedDowntime.link(projectId);
		return taskRepository.findByProjectId(projectId).stream().filter(t -> mine == null || (t.isEnabled() && hasAny(t.getId(), mine)))
				.sorted(java.util.Comparator.comparing((Task t) -> isShared(t)).thenComparing(Task::getTaskName,
						String.CASE_INSENSITIVE_ORDER))
				.map(t -> new TaskDTO(t.getId(), t.getTaskName())).toList();
	}

	@ResponseBody
	@GetMapping("/fetch-subtasks/{taskId}")
	public List<SubtaskDTO> fetchSubtasks(@PathVariable Long taskId,
			@RequestParam(name = "for", required = false) Long forEmployee, Principal principal) {
		java.util.Set<Long> mine = assignedSubtasks(forEmployee, principal);
		return subtaskRepository.findByTasks_Id(taskId).stream().filter(s -> mine == null || (s.isEnabled() && mine.contains(s.getId()))).map(
				s -> new SubtaskDTO(s.getId(), s.getSubtaskName(), s.getUnitType().name(), s.getTargetProductivity()))
				.toList();
	}

	@GetMapping("/fetch-projects")
	@ResponseBody
	public List<ProjectDTO> fetchProjects(@RequestParam(name = "for", required = false) Long forEmployee,
			Principal principal, jakarta.servlet.http.HttpServletRequest request) {
		// Admins see every project, closed ones too. Everyone else is offered open projects only.
		boolean admin = request.isUserInRole("ADMIN") || request.isUserInRole("SUPERADMIN");
		java.util.Set<Long> mine = assignedSubtasks(forEmployee, principal);
		// Downtime and leave are everyone's, so they alone do not make a project yours.
		java.util.Set<Long> shared = openToAll();
		java.util.Set<Long> counted = mine == null ? null
				: mine.stream().filter(i -> !shared.contains(i)).collect(java.util.stream.Collectors.toSet());
		boolean everything = admin && counted == null;
		boolean showAll = counted != null && hasNoAssignedWork(targetEmployee(forEmployee, principal));
		// Assigned to projects: those projects only (plus company downtime). Not assigned to any: as before.
		Employee who = targetEmployee(forEmployee, principal);
		java.util.Set<Long> assignedProjects = who == null || counted == null ? java.util.Set.of()
				: projectAssignments.findByEmployeeId(who.getId()).stream().map(ddd.wave.entity.ProjectAssignment::getProjectId)
						.collect(java.util.stream.Collectors.toSet());
		return (everything ? projectRepository.findAll() : projectRepository.findBySubTaskStatus(SubTaskStatus.OPEN)).stream()
				.filter(p -> !p.isArchived())
				// company downtime is a task under every project, not a project to pick
				.filter(p -> !ddd.wave.config.CompanyActivity.PROJECT.equals(p.getProjectName()))
				.filter(p -> everything || p.isEnabled())
				.filter(p -> assignedProjects.isEmpty() || assignedProjects.contains(p.getId())
						|| ddd.wave.config.CompanyActivity.PROJECT.equals(p.getProjectName()))
				.filter(p -> counted == null || showAll || ddd.wave.config.CompanyActivity.PROJECT.equals(p.getProjectName())
						|| (!assignedProjects.isEmpty() && (who == null || limitedTo(who.getId()).isEmpty()))
						|| taskRepository.findByProjectId(p.getId()).stream().anyMatch(t -> hasAny(t.getId(), counted)))
				// As in PRS: the project code, then the name ("101806 Bovitz - CS"), in code order.
				.sorted(java.util.Comparator.comparing(p -> String.valueOf(p.getProjectCode()), String.CASE_INSENSITIVE_ORDER))
				.map(p -> new ProjectDTO(p.getId(), ddd.wave.config.CompanyActivity.projectLabel(p)
						+ (!p.isEnabled() ? " - disabled" : p.getSubTaskStatus() == SubTaskStatus.CLOSED ? " - closed" : "")))
				.toList();
	}

	/** Subtasks to limit the dropdowns to; null means no limit (setup screens that list everything). */
	private java.util.Set<Long> assignedSubtasks(Long forEmployee, Principal principal) {
		Employee self = principal == null ? null : employeeRepository.findByUsername(principal.getName());
		// An employee is always limited to their own work, whatever the address asks for.
		if (forEmployee == null && self == null) return null;
		Long id = self != null ? self.getId() : forEmployee;
		// Limited by an admin to particular subtasks: those only. Otherwise every subtask of the projects they are on.
		java.util.Set<Long> ids = limitedTo(id);
		boolean limited = !ids.isEmpty();
		ids.addAll(openToAll());
		if (!limited) {
			ids.addAll(subtasksOfAssignedProjects(id));
			// No assigned work yet: every open subtask is offered so time can be entered by hand meanwhile.
			if (hasNoAssignedWork(targetEmployee(forEmployee, principal)))
				subtaskRepository.findAll().stream().filter(x -> x.getSubTaskStatus() == SubTaskStatus.OPEN)
						.forEach(x -> ids.add(x.getId()));
		}
		// A task still waiting for approval (or declined) is not offered yet; nor is anything an admin switched off.
		subtaskRepository.findAllById(ids).forEach(st -> {
			if (!st.isEnabled() || (!st.getTasks().isEmpty() && st.getTasks().stream().noneMatch(Task::isEnabled))) {
				ids.remove(st.getId());
				return;
			}
			if (!st.getTasks().isEmpty() && st.getTasks().stream().allMatch(Task::isPendingOrDeclined)) ids.remove(st.getId());
		});
		return ids;
	}

	/** The subtasks this person was given by name (downtime and leave aside). Any at all means: these only. */
	private java.util.Set<Long> limitedTo(Long employeeId) {
		if (employeeId == null) return new java.util.HashSet<>();
		java.util.Set<Long> everyones = openToAll();
		return subtaskRepository.findByEmployees_IdAndSubTaskStatus(employeeId, SubTaskStatus.OPEN).stream()
				.filter(x -> !everyones.contains(x.getId()) && !x.isPendingOrDeclined()).map(Subtask::getId)
				.collect(java.util.stream.Collectors.toCollection(java.util.HashSet::new));
	}

	private Employee targetEmployee(Long forEmployee, Principal principal) {
		Employee self = principal == null ? null : employeeRepository.findByUsername(principal.getName());
		return self != null ? self : forEmployee == null ? null : employeeRepository.findById(forEmployee).orElse(null);
	}

	/** True for an employee with no open, approved subtask of their own (downtime and leave do not count). */
	private boolean hasNoAssignedWork(Employee e) {
		if (e == null) return false;
		java.util.Set<Long> everyones = openToAll();
		if (!subtasksOfAssignedProjects(e.getId()).isEmpty()) return false;
		return subtaskRepository.findByEmployees_IdAndSubTaskStatus(e.getId(), SubTaskStatus.OPEN).stream()
				.noneMatch(x -> !everyones.contains(x.getId()) && !x.isPendingOrDeclined());
	}

	/** Live's downtime tasks never make a project someone's work: a project is offered for its real tasks only. */
	private boolean isShared(Task t) {
		return ddd.wave.config.CompanyActivity.isSharedDowntimeTask(t.getTaskName());
	}

	/** Downtime and the company project need no assignment: whatever is listed there, everyone can pick. */
	private java.util.Set<Long> openToAll() {
		java.util.Set<Long> ids = leaveSubtasks();
		taskRepository.findAll().stream().filter(t -> isShared(t) || isDowntime(t.getId()))
				.flatMap(t -> subtaskRepository.findByTasks_Id(t.getId()).stream())
				.filter(s -> s.getSubTaskStatus() == SubTaskStatus.OPEN).forEach(s -> ids.add(s.getId()));
		return ids;
	}

	private boolean isDowntime(Long taskId) {
		return taskId != null && taskRepository.findById(taskId)
				.map(t -> downtimeTaskName.equalsIgnoreCase(t.getTaskName())).orElse(false);
	}

	private java.util.Set<Long> leaveSubtasks() {
		return projectRepository.findBySubTaskStatus(SubTaskStatus.OPEN).stream()
				.filter(p -> ddd.wave.config.CompanyActivity.PROJECT.equals(p.getProjectName()))
				.flatMap(p -> taskRepository.findByProjectId(p.getId()).stream())
				.flatMap(t -> subtaskRepository.findByTasks_Id(t.getId()).stream())
				.filter(s -> s.getSubTaskStatus() == SubTaskStatus.OPEN).map(Subtask::getId)
				.collect(java.util.stream.Collectors.toSet());
	}

	private boolean hasAny(Long taskId, java.util.Set<Long> subtaskIds) {
		return subtaskRepository.findByTasks_Id(taskId).stream().anyMatch(s -> subtaskIds.contains(s.getId()));
	}

	// ---- Supervisors, managers and admins entering time for a team member ----

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.OfficeScope officeScope;

	private List<Employee> teamOf(Principal principal, jakarta.servlet.http.HttpServletRequest request) {
		var own = officeScope.narrowed(principal.getName());
		boolean all = request.isUserInRole("ADMIN") || request.isUserInRole("SUPERADMIN")
				|| (request.isUserInRole("MANAGER") && own == null);
		List<Employee> team = all ? employeeRepository.findAll()
				: java.util.stream.Stream.concat(
						supervisorScope.subtasksOf(principal.getName()).stream().flatMap(s -> s.getEmployees().stream()),
						employeeRepository.findAllById(supervisorScope.projectPeople(principal.getName())).stream())
						.distinct().toList();
		return team.stream().filter(e -> !e.isArchived() && ddd.wave.service.OfficeScope.within(own, e))
				.sorted(java.util.Comparator.comparing(Employee::getFullName, String.CASE_INSENSITIVE_ORDER)).toList();
	}

	@GetMapping("/supervisor/leave")
	public String onLeave(Principal principal, jakarta.servlet.http.HttpServletRequest request, Model model) {
		java.util.Set<Long> team = teamOf(principal, request).stream().map(e -> e.getId()).collect(java.util.stream.Collectors.toSet());
		LocalDate now = LocalDate.now();
		// Leave that ended recently stays listed, so a day entered after the fact can be checked.
		model.addAttribute("leaves", leavePeriods.findAll(org.springframework.data.domain.Sort.by("fromDate")).stream()
				.filter(l -> team.contains(l.getEmployee().getId()) && !l.getToDate().isBefore(l.getFromDate())
						&& !l.getToDate().isBefore(now.minusDays(LEAVE_DAYS_BACK))).toList());
		model.addAttribute("earliest", now.minusDays(LEAVE_DAYS_BACK));
		model.addAttribute("latest", now.plusDays(LEAVE_DAYS_AHEAD));
		model.addAttribute("today", LocalDate.now());
		model.addAttribute("team", teamOf(principal, request));
		return "supervisor-leave";
	}

	private static final int LEAVE_DAYS_BACK = 31, LEAVE_DAYS_AHEAD = 90;

	/** A supervisor or admin puts one or several team members on leave: from a chosen day, for a number of working days. */
	@org.springframework.transaction.annotation.Transactional
	@PostMapping("/supervisor/leave/add")
	public String addLeave(@RequestParam(name = "employeeId", required = false) List<Long> employeeIds,
			@RequestParam(required = false) String leaveType, @RequestParam(required = false) Integer days,
			@RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) LocalDate from,
			Principal principal,
			jakarta.servlet.http.HttpServletRequest request,
			org.springframework.web.servlet.mvc.support.RedirectAttributes redirect) {
		java.util.Set<Long> wanted = employeeIds == null ? java.util.Set.of() : new java.util.HashSet<>(employeeIds);
		List<Employee> members = teamOf(principal, request).stream().filter(e -> wanted.contains(e.getId())).toList();
		String problem = members.isEmpty() ? "Pick who to put on leave."
				: leaveType == null || !ddd.wave.config.CompanyActivity.LEAVE_TYPES.contains(leaveType) ? "Pick the type of leave."
				: from == null ? "Choose the leave date."
				: from.isBefore(LocalDate.now().minusDays(LEAVE_DAYS_BACK)) || from.isAfter(LocalDate.now().plusDays(LEAVE_DAYS_AHEAD))
						? "The leave date can be up to " + LEAVE_DAYS_BACK + " days back or " + LEAVE_DAYS_AHEAD + " days ahead."
				: days == null || days < 1 || days > 60 ? "Number of leave days must be between 1 and 60." : null;
		if (problem != null) {
			redirect.addFlashAttribute("leaveError", problem);
			return "redirect:/supervisor/leave";
		}
		Subtask leaveSubtask = subtaskRepository.findAll().stream()
				.filter(x -> ddd.wave.config.CompanyActivity.isLeave(x.getSubtaskName())).findFirst().orElse(null);
		List<String> done = new java.util.ArrayList<>(), refused = new java.util.ArrayList<>();
		for (Employee member : members) {
			String why = putOnLeave(member, leaveSubtask, leaveType, from, days, principal, done);
			if (why != null) refused.add(why);
		}
		if (!done.isEmpty()) redirect.addFlashAttribute("leaveNotice", done.size() == 1 ? done.get(0)
				: done.size() + " people are now on " + leaveType + ".");
		if (!refused.isEmpty()) redirect.addFlashAttribute("leaveError", (done.isEmpty() ? "" : "Not added: ") + String.join(" ", refused));
		return "redirect:/supervisor/leave";
	}

	/** One person's leave. Answers why it was refused, or null after adding a line to done. */
	private String putOnLeave(Employee member, Subtask leaveSubtask, String leaveType, LocalDate start, int days,
			Principal principal, List<String> done) {
		LocalDate today = LocalDate.now();
		List<LocalDate> away = ddd.wave.config.CompanyActivity.leaveDays(start, days, member.getOffice());
		if (!away.get(0).equals(start)) return start + " is not a working day for " + member.getFullName() + ".";
		var clash = leavePeriods.findByEmployee(member).stream()
				.filter(l -> away.stream().anyMatch(l::covers)).findFirst();
		if (clash.isPresent()) return member.getFullName() + " is already on " + clash.get().getLeaveType() + " from "
				+ clash.get().getFromDate() + " to " + clash.get().getToDate() + ".";
		var worked = productivityRepository.findByEmployee_IdAndDateBetweenOrderByDateAscStartTimeAsc(member.getId(), start,
				away.get(away.size() - 1)).stream().filter(x -> away.contains(x.getDate())).findFirst();
		if (worked.isPresent()) return member.getFullName() + " already has time entered on " + worked.get().getDate()
				+ ". Remove it before adding leave for that day.";
		if (away.contains(today) && liveSessions.findById(member.getId())
				.filter(x -> System.currentTimeMillis() - x.getStartedAt() < Duration.ofHours(16).toMillis()).isPresent()) {
			return member.getFullName() + " has a timer running. Ask them to press End day first, so today's work is saved.";
		}
		// The entries go under the person's own project, so reports show the leave where they work.
		Task task = leaveSubtask == null ? null : leaveSubtask.getTasks().stream().findFirst().orElse(null);
		java.util.Set<Long> theirs = subtaskRepository.findByEmployees_IdAndSubTaskStatus(member.getId(), SubTaskStatus.OPEN)
				.stream().flatMap(x -> x.getTasks().stream()).filter(t -> !isShared(t))
				.flatMap(t -> t.getProjects().stream()).map(Project::getId).collect(java.util.stream.Collectors.toSet());
		Project project = task == null ? null : task.getProjects().stream().filter(p -> theirs.contains(p.getId())).findFirst()
				.orElse(task.getProjects().stream().findFirst().orElse(null));
		// Without a "Leave Days" subtask the days away are still recorded; there is just no log row to put hours on.
		for (LocalDate day : leaveSubtask == null ? List.<LocalDate>of() : away) {
			Productivity entry = new Productivity();
			entry.setDate(day);
			entry.setEmployee(member);
			entry.setSubtask(leaveSubtask);
			entry.setNotes(leaveType + ", entered by " + principal.getName());
			entry.setStartTime(LocalTime.of(8, 0));
			entry.setEndTime(LocalTime.of(17, 0));
			entry.setEntryMode("MANUAL");
			entry.setUnitsCompleted(0);
			entry.setDuration(Duration.ofHours(9));
			entry.setAffectedSubtaskId(leaveSubtask.getId());
			entry.setAffectedTaskId(task == null ? null : task.getId());
			entry.setProjectId(project == null ? null : project.getId());
			productivityRepository.save(entry);
		}
		LocalDate last = away.get(away.size() - 1);
		leavePeriods.save(new ddd.wave.entity.LeavePeriod(member, leaveSubtask == null ? null : leaveSubtask.getId(), leaveType, start, last));
		noticeService.leaveStarted(member.getId(), leaveType, start, last, away.size(),
				waveUsers.findByUsername(principal.getName()).map(ddd.wave.entity.User::getFullName).orElse(principal.getName()));
		done.add(member.getFullName() + ": " + leaveType + " from " + start + " to " + last
				+ ". Back at work on " + ddd.wave.config.CompanyActivity.nextWorkingDay(last, member.getOffice()) + ".");
		return null;
	}

	@org.springframework.transaction.annotation.Transactional
	@PostMapping("/supervisor/leave/{id}/return")
	public String markReturned(@PathVariable Long id, Principal principal, jakarta.servlet.http.HttpServletRequest request,
			@org.springframework.web.bind.annotation.CookieValue(value = "waveDay", required = false) String deviceDay,
			org.springframework.web.servlet.mvc.support.RedirectAttributes redirect) {
		var leave = leavePeriods.findById(id).orElse(null);
		if (leave == null || teamOf(principal, request).stream().noneMatch(e -> e.getId() == leave.getEmployee().getId())) {
			redirect.addFlashAttribute("leaveNotice", "That leave is not in your team.");
			return "redirect:/supervisor/leave";
		}
		LocalDate back = today(deviceDay);
		LocalDate from = back.isAfter(leave.getFromDate()) ? back : leave.getFromDate();
		if (!from.isAfter(leave.getToDate()) && leave.getSubtaskId() != null) {
			// the days not taken are removed, so reports do not show them as leave
			productivityRepository.deleteAll(productivityRepository.findByEmployeeIdAndAffectedSubtaskIdAndDateBetween(
					leave.getEmployee().getId(), leave.getSubtaskId(), from, leave.getToDate()));
		}
		leave.markReturned(from, principal.getName());
		leavePeriods.save(leave);
		noticeService.resumed(leave.getEmployee().getId(), leave.getLeaveType(), from,
				waveUsers.findByUsername(principal.getName()).map(ddd.wave.entity.User::getFullName).orElse(principal.getName()));
		redirect.addFlashAttribute("leaveNotice", leave.getEmployee().getFullName() + " is back at work and can enter work again.");
		return "redirect:/supervisor/leave";
	}

	/** What the signed-in person may give a team member: a supervisor their own subtasks, managers and admins any. */
	private List<Subtask> assignable(Principal principal, jakarta.servlet.http.HttpServletRequest request) {
		boolean all = request.isUserInRole("ADMIN") || request.isUserInRole("SUPERADMIN")
				|| (request.isUserInRole("MANAGER") && officeScope.narrowed(principal.getName()) == null);
		return (all ? subtaskRepository.findAll() : supervisorScope.subtasksOf(principal.getName()))
				.stream().filter(s -> s.getSubTaskStatus() == SubTaskStatus.OPEN).toList();
	}

	public record Work(Long id, String project, String task, String subtask, boolean assigned) {
	}

	@ResponseBody
	@GetMapping("/supervisor/team-entry/work")
	public List<Work> assignableWork(@RequestParam Long employeeId, Principal principal,
			jakarta.servlet.http.HttpServletRequest request) {
		if (teamOf(principal, request).stream().noneMatch(e -> Long.valueOf(e.getId()).equals(employeeId))) return List.of();
		List<Work> out = new ArrayList<>();
		for (Subtask s : assignable(principal, request)) {
			boolean has = s.getEmployees().stream().anyMatch(e -> Long.valueOf(e.getId()).equals(employeeId));
			// Downtime and leave need no assignment, so only real work is listed.
			s.getTasks().stream().filter(t -> !downtimeTaskName.equalsIgnoreCase(t.getTaskName()) && !isShared(t))
					.forEach(t -> t.getProjects().stream()
							.filter(p -> !p.isArchived() && p.getSubTaskStatus() == SubTaskStatus.OPEN
									&& !ddd.wave.config.CompanyActivity.PROJECT.equals(p.getProjectName()))
							.forEach(p -> out.add(new Work(s.getId(), p.getProjectName(), t.getTaskName(),
									s.getSubtaskName(), has))));
		}
		out.sort(java.util.Comparator.comparing(Work::subtask, String.CASE_INSENSITIVE_ORDER)
				.thenComparing(Work::project, String.CASE_INSENSITIVE_ORDER));
		return out;
	}

	@Autowired
	private ddd.wave.service.WorkRights rights;

	@Autowired
	private ddd.wave.service.Inbox inbox;

	@org.springframework.transaction.annotation.Transactional
	@ResponseBody
	@PostMapping("/supervisor/team-entry/assign")
	public org.springframework.http.ResponseEntity<Void> assignWork(@RequestParam Long employeeId,
			@RequestParam Long subtaskId, Principal principal, jakarta.servlet.http.HttpServletRequest request) {
		if (!request.isUserInRole("ADMIN") && !request.isUserInRole("SUPERADMIN")) return org.springframework.http.ResponseEntity.status(403).build();
		Employee member = teamOf(principal, request).stream()
				.filter(e -> Long.valueOf(e.getId()).equals(employeeId)).findFirst().orElse(null);
		Subtask subtask = assignable(principal, request).stream().filter(s -> s.getId().equals(subtaskId)).findFirst()
				.orElse(null);
		if (member == null || subtask == null) return org.springframework.http.ResponseEntity.status(403).build();
		if (subtask.getEmployees().stream().noneMatch(e -> e.getId() == member.getId())) {
			subtask.getEmployees().add(member);
			subtaskRepository.save(subtask);
			inbox.assigned(member.getId(), subtask.getId());
		}
		return org.springframework.http.ResponseEntity.noContent().build();
	}

	@GetMapping("/supervisor/team-entry")
	public String teamEntry(@RequestParam(required = false) Long employeeId, Principal principal,
			jakarta.servlet.http.HttpServletRequest request, Model model) {
		List<Employee> team = teamOf(principal, request);
		ProductivityForm form = new ProductivityForm();
		form.setEntryMode("MANUAL");
		form.setBreakTime("00:00");
		form.setEmployeeId(team.stream().map(Employee::getId).filter(id -> id.equals(employeeId)).findFirst().orElse(null));
		model.addAttribute("productivityForm", form);
		model.addAttribute("teamMode", true);
		model.addAttribute("team", team);
		return formWithErrors(model);
	}

	@PostMapping("/supervisor/team-entry")
	public String submitTeamEntry(@ModelAttribute("productivityForm") ProductivityForm form, BindingResult result,
			Principal principal, jakarta.servlet.http.HttpServletRequest request, Model model,
			org.springframework.web.servlet.mvc.support.RedirectAttributes redirect) {
		List<Employee> team = teamOf(principal, request);
		model.addAttribute("teamMode", true);
		model.addAttribute("team", team);
		Employee member = team.stream().filter(e -> Long.valueOf(e.getId()).equals(form.getEmployeeId())).findFirst().orElse(null);
		if (member == null) {
			result.rejectValue("employeeId", "required", "Select the team member this entry is for.");
			return formWithErrors(model);
		}
		form.setEntryMode("MANUAL");
		String view = saveEntry(form, result, model, member.getUsername(), redirect, true);
		return view.startsWith("redirect:") ? "redirect:/supervisor/view-productivity-logs/" + member.getId() : view;
	}
} 