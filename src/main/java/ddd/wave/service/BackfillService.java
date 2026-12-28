package ddd.wave.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.config.CompanyActivity;
import ddd.wave.entity.BackfillRequest;
import ddd.wave.entity.Employee;
import ddd.wave.entity.LeavePeriod;
import ddd.wave.entity.Productivity;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Supervisor;
import ddd.wave.entity.Task;
import ddd.wave.repo.BackfillRequestRepository;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.LeavePeriodRepository;
import ddd.wave.repo.ProductivityRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.TaskRepository;

/**
 * Entries for a day more than {@link #GRACE_DAYS} days past are not saved straight away. They wait here for approval:
 * by the subtask's supervisor if it has one, otherwise by its project manager or an office supervisor, and always by an
 * admin. Nothing reaches the logs until it is approved.
 */
@Service
public class BackfillService {

	/** Today, yesterday and the day before can still be entered by the person (with a late reason). */
	public static final int GRACE_DAYS = 2;

	private final BackfillRequestRepository requests;
	private final EmployeeRepository employees;
	private final SubtaskRepository subtasks;
	private final TaskRepository tasks;
	private final ProductivityRepository productivity;
	private final LeavePeriodRepository leavePeriods;
	private final NoticeService notices;
	private final Inbox inbox;
	private final JdbcTemplate jdbc;

	public BackfillService(BackfillRequestRepository requests, EmployeeRepository employees, SubtaskRepository subtasks,
			TaskRepository tasks, ProductivityRepository productivity, LeavePeriodRepository leavePeriods,
			NoticeService notices, Inbox inbox, JdbcTemplate jdbc) {
		this.requests = requests;
		this.employees = employees;
		this.subtasks = subtasks;
		this.tasks = tasks;
		this.productivity = productivity;
		this.leavePeriods = leavePeriods;
		this.notices = notices;
		this.inbox = inbox;
		this.jdbc = jdbc;
	}

	public static boolean needsApproval(LocalDate day, LocalDate today) {
		return day != null && day.isBefore(today.minusDays(GRACE_DAYS));
	}

	// ---- who decides ----

	private static boolean real(String username) {
		return username != null && !username.startsWith("DddDefault");
	}

	/** Supervisors named on the subtask itself. */
	private List<Supervisor> namedSupervisors(Subtask s) {
		return s == null ? List.of() : s.getSupervisors().stream().filter(x -> !x.isArchived() && x.isActive() && real(x.getUsername())).toList();
	}

	private List<Long> adminIds() {
		return jdbc.queryForList("select distinct u.id from `user` u join user_roles ur on ur.user_id = u.id join role r on r.id = ur.role_id "
				+ "where r.name in ('ROLE_ADMIN','ROLE_SUPERADMIN') and u.is_active = 1 and u.archived = 0", Long.class);
	}

	/**
	 * Everyone over this request: the supervisors and managers of its project and of the person's projects, of its
	 * subtask and task, and over the person; failing those the office's main supervisors, failing those the admins.
	 * They are all told, all see it, and any one of them may decide.
	 */
	public List<Long> deciderIds(BackfillRequest r) {
		boolean leave = BackfillRequest.LEAVE.equals(r.getKind());
		Set<Long> out = new LinkedHashSet<>(jdbc.queryForList("select distinct l.user_id from project_lead l join `user` u on u.id = l.user_id "
				+ "where u.is_active = 1 and u.archived = 0 and (l.project_id = ? or l.project_id in "
				+ "(select project_id from project_assignment where employee_id = ?))", Long.class,
				r.getProjectId(), r.getEmployeeId()));
		// leave is decided by the people over the person, not by whoever looks after the downtime list
		if (!leave) {
			namedSupervisors(r.getSubtaskId() == null ? null : subtasks.findById(r.getSubtaskId()).orElse(null)).forEach(x -> out.add(x.getId()));
			if (r.getTaskId() != null) {
				tasks.findById(r.getTaskId()).filter(t -> !CompanyActivity.isSharedDowntimeTask(t.getTaskName()))
						.ifPresent(t -> t.getManagers().stream().filter(m -> !m.isArchived() && m.isActive() && real(m.getUsername()))
								.forEach(m -> out.add(m.getId())));
			}
		}
		out.addAll(peopleOver(r.getEmployeeId()));
		if (out.isEmpty()) {
			out.addAll(jdbc.queryForList("select s.id from `user` s join `user` e on e.id = ? where s.office_supervisor = 1 "
					+ "and s.is_active = 1 and s.archived = 0 and (s.office is null or s.office = e.office)", Long.class, r.getEmployeeId()));
		}
		if (out.isEmpty()) out.addAll(adminIds());
		// Plus whoever an admin has let decide people's requests, for their office (no office: every office).
		out.addAll(jdbc.queryForList("select d.id from approval_right g join `user` d on d.id = g.user_id join `user` e on e.id = ? "
				+ "where g.people = 1 and d.is_active = 1 and d.archived = 0 and (d.office is null or d.office = e.office)",
				Long.class, r.getEmployeeId()));
		out.remove(r.getEmployeeId());
		return new ArrayList<>(out);
	}

	/**
	 * An admin covers their own office; a super admin, or an admin with no office, covers all. People with no office set
	 * are visible to every admin so that their requests are never lost.
	 */
	public boolean adminCovers(String username, Long employeeId) {
		return jdbc.queryForObject("select count(*) from `user` a, `user` e where a.username = ? and e.id = ? and (a.office is null "
				+ "or e.office is null or a.office = e.office or exists (select 1 from user_roles ur join role r on r.id = ur.role_id "
				+ "where ur.user_id = a.id and r.name in ('ROLE_SUPERADMIN','ROLE_SOLUTIONS')))", Long.class, username, employeeId) > 0;
	}

	/** Admins may for the offices they cover; so may anyone in {@link #deciderIds}. */
	@Transactional(readOnly = true)
	public boolean mayDecide(String username, boolean admin, BackfillRequest r) {
		return (admin && adminCovers(username, r.getEmployeeId())) || jdbc.queryForList("select id from `user` where username = ?", Long.class, username).stream()
				.anyMatch(deciderIds(r)::contains);
	}

	/** The supervisors of the person's subtasks and the managers of the work on their projects. */
	private Set<Long> peopleOver(Long employeeId) {
		Set<Long> out = new LinkedHashSet<>(jdbc.queryForList("select distinct ss.supervisor_id from supervisor_subtask ss "
				+ "join subtask_employee se on se.subtask_id = ss.subtask_id join `user` u on u.id = ss.supervisor_id "
				+ "where se.employee_id = ? and u.is_active = 1 and u.username not like 'DddDefault%'", Long.class, employeeId));
		out.addAll(jdbc.queryForList("select distinct pm.project_manager_id from project_manager_task pm "
				+ "join task_project tp on tp.task_id = pm.task_id join project_assignment pa on pa.project_id = tp.project_id "
				+ "join `user` u on u.id = pm.project_manager_id where pa.employee_id = ? and u.is_active = 1 and u.username not like 'DddDefault%'",
				Long.class, employeeId));
		return out;
	}

	/** Records leave: the days away, plus log rows when the system has a "Leave Days" subtask to put them on. */
	@Transactional
	public String recordLeave(Employee e, LocalDate from, int count, String type, Subtask leaveSubtask, BackfillRequest source, String by) {
		// a public holiday is itself the day asked for, so it is not skipped as a holiday
		List<LocalDate> days = "Public Holiday".equals(type) ? CompanyActivity.leaveDays(from, Math.max(1, count), null)
				.stream().toList() : CompanyActivity.leaveDays(from, Math.max(1, count), e.getOffice());
		var clash = leavePeriods.findByEmployee(e).stream().filter(l -> days.stream().anyMatch(l::covers)).findFirst();
		if (clash.isPresent()) return "This overlaps " + clash.get().getLeaveType() + " from " + clash.get().getFromDate() + " to "
				+ clash.get().getToDate() + " that is already recorded.";
		if (leaveSubtask != null && source != null) {
			for (LocalDate d : days) {
				Productivity p = base(source, e, leaveSubtask, d, by);
				p.setUnitsCompleted(0);
				productivity.save(p);
			}
		}
		leavePeriods.save(new LeavePeriod(e, leaveSubtask == null ? null : leaveSubtask.getId(), type, days.get(0), days.get(days.size() - 1)));
		return null;
	}

	// ---- submit and decide ----

	@Transactional
	public BackfillRequest submit(BackfillRequest r, Employee who) {
		r.setEmployeeId(who.getId());
		r.setStatus(BackfillRequest.PENDING);
		r.setRequestedAt(LocalDateTime.now());
		BackfillRequest saved = requests.save(r);
		String what = BackfillRequest.LEAVE.equals(r.getKind())
				? r.getLeaveType() + " from " + r.getForDate() + " for " + r.getDays() + " working day(s)"
				: "work on " + r.getForDate();
		inbox.system(deciderIds(saved), who.getId(), "Backfill request from " + who.getFullName(),
				who.getFullName() + " asks you to approve " + what + ", which is more than " + GRACE_DAYS
						+ " days ago. Reason: " + (r.getReason() == null ? "-" : r.getReason()), "/backfill");
		return saved;
	}

	/** Approves and records the entry. Returns an error text instead if it can no longer be recorded. */
	@Transactional
	public String approve(Long id, String by, String note) {
		BackfillRequest r = requests.findById(id).orElse(null);
		if (r == null || !BackfillRequest.PENDING.equals(r.getStatus())) return "That request has already been decided.";
		Employee e = employees.findById(r.getEmployeeId()).orElse(null);
		Subtask st = r.getSubtaskId() == null ? null : subtasks.findById(r.getSubtaskId()).orElse(null);
		boolean isLeave = BackfillRequest.LEAVE.equals(r.getKind());
		if (e == null || (!isLeave && st == null)) return "The person or subtask no longer exists.";
		if (isLeave && r.getStartTime() == null) {
			r.setStartTime(java.time.LocalTime.of(8, 0));
			r.setEndTime(java.time.LocalTime.of(17, 0));
		}
		String problem = isLeave ? recordLeave(e, r.getForDate(), r.getDays(), r.getLeaveType(), st, r, by) : applyWork(r, e, st, by);
		if (problem != null) return problem;
		r.setStatus(BackfillRequest.APPROVED);
		r.setDecidedBy(by);
		r.setDecidedAt(LocalDateTime.now());
		r.setDecisionNote(clean(note));
		requests.save(r);
		tell(r, true, by);
		return null;
	}

	@Transactional
	public String decline(Long id, String by, String note) {
		BackfillRequest r = requests.findById(id).orElse(null);
		if (r == null || !BackfillRequest.PENDING.equals(r.getStatus())) return "That request has already been decided.";
		if (clean(note).length() < 3) return "Say briefly why you are declining, so the person knows.";
		r.setStatus(BackfillRequest.DECLINED);
		r.setDecidedBy(by);
		r.setDecidedAt(LocalDateTime.now());
		r.setDecisionNote(clean(note));
		requests.save(r);
		tell(r, false, by);
		return null;
	}

	/** The WAVE update (bell, Messages and email) that tells the person what was decided, by whom and why. */
	private void tell(BackfillRequest r, boolean approved, String by) {
		String who = jdbc.queryForList("select full_name from `user` where username = ?", String.class, by).stream()
				.findFirst().map(String::trim).orElse(by);
		String note = r.getDecisionNote() == null ? "" : r.getDecisionNote();
		String body = approved
				? who + " approved your backfill request for " + r.getForDate() + ". It is now in your logs, marked Backfill."
				: who + " declined your backfill request for " + r.getForDate() + ", so nothing was added to your logs.\n\nReason: " + note;
		inbox.system(r.getEmployeeId(), "Backfill " + (approved ? "approved" : "declined") + ": " + r.getForDate(),
				approved && !note.isEmpty() ? body + "\n\nReason: " + note : body, "/backfill");
	}

	private static String clean(String s) {
		String t = s == null ? "" : s.trim().replaceAll("\\s+", " ");
		return t.length() > 300 ? t.substring(0, 300) : t;
	}

	private static Duration worked(BackfillRequest r) {
		Duration total = Duration.between(r.getStartTime(), r.getEndTime());
		if (total.isNegative()) total = total.plusHours(24);
		return total.minusMinutes(r.getBreakMinutes());
	}

	private Productivity base(BackfillRequest r, Employee e, Subtask st, LocalDate day, String by) {
		Productivity p = new Productivity();
		p.setDate(day);
		p.setEmployee(e);
		p.setNotes(r.getNotes() == null ? "" : r.getNotes());
		p.setSubtask(st);
		p.setStartTime(r.getStartTime());
		p.setEndTime(r.getEndTime());
		p.setEntryMode("MANUAL");
		p.setBackfill(true);
		p.setDuration(worked(r));
		p.setAffectedSubtaskId(st.getId());
		p.setAffectedTaskId(r.getTaskId());
		p.setProjectId(r.getProjectId());
		p.setRecordedAt(r.getRequestedAt());
		p.setLateReason(clean((r.getReason() == null ? "" : r.getReason()) + " (backfill approved by " + by + ")"));
		return p;
	}

	private String applyWork(BackfillRequest r, Employee e, Subtask st, String by) {
		if (r.getStartTime() == null || r.getEndTime() == null || worked(r).isNegative() || worked(r).isZero()) {
			return "The times on this request are not valid.";
		}
		boolean clash = productivity.findByEmployee_IdAndDateBetweenOrderByDateAscStartTimeAsc(e.getId(), r.getForDate(), r.getForDate())
				.stream().anyMatch(p -> p.getStartTime() != null && p.getEndTime() != null && !p.isNightShift() && !r.isNightShift()
						&& p.getEndTime().isAfter(p.getStartTime()) && r.getEndTime().isAfter(r.getStartTime())
						&& p.getStartTime().isBefore(r.getEndTime()) && r.getStartTime().isBefore(p.getEndTime()));
		if (clash) return "The person already has time logged that overlaps these hours on " + r.getForDate() + ".";
		Productivity p = base(r, e, st, r.getForDate(), by);
		p.setUnitsCompleted(r.getUnitsCompleted());
		p.setNightShift(r.isNightShift() ? true : null);
		productivity.save(p);
		return null;
	}
}
