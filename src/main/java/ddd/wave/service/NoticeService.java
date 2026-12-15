package ddd.wave.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.config.CompanyActivity;
import ddd.wave.entity.Employee;
import ddd.wave.entity.Supervisor;
import ddd.wave.entity.Task;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.SupervisorRepository;

/** Emails about a person's leave: to them, and a short note to the people who supervise them. */
@Service
public class NoticeService {

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy");

	private final MailService mail;
	private final EmployeeRepository employees;
	private final SupervisorRepository supervisors;
	private final EmailTemplates templates;

	public NoticeService(MailService mail, EmployeeRepository employees, SupervisorRepository supervisors, EmailTemplates templates) {
		this.mail = mail;
		this.templates = templates;
		this.employees = employees;
		this.supervisors = supervisors;
	}

	/** Supervisors of the person's real work, and the main supervisor of those offices. */
	@Transactional(readOnly = true)
	public Map<Long, Supervisor> supervisorsOf(Long employeeId) {
		Map<Long, Supervisor> out = new LinkedHashMap<>();
		Employee e = employees.findById(employeeId).orElse(null);
		if (e == null) return out;
		var offices = new java.util.HashSet<ddd.wave.util.Office>();
		e.getSubtasks().forEach(s -> {
			boolean real = s.getTasks().stream().anyMatch(t -> !CompanyActivity.isSharedDowntimeTask(t.getTaskName()));
			if (!real) return;
			s.getSupervisors().stream().filter(x -> x.isActive() && !x.isArchived()).forEach(x -> out.putIfAbsent(x.getId(), x));
			for (Task t : s.getTasks()) {
				var o = t.officeOr(null);
				if (o != null) offices.add(o);
			}
		});
		supervisors.findAll().stream().filter(x -> x.isOfficeSupervisor() && x.isActive() && !x.isArchived()
				&& (x.isOverallSupervisor() || offices.contains(x.getOffice()))).forEach(x -> out.putIfAbsent(x.getId(), x));
		return out;
	}

	private static String day(LocalDate d) {
		return d == null ? "" : d.format(DAY);
	}

	private void send(String key, String toName, String toEmail, Map<String, String> vars, String data, String path) {
		var r = templates.render(key, toName, toEmail, vars, data, path == null ? null : mail.link(path), null, null);
		mail.send(MailService.Outgoing.of(toEmail, toName, r, key));
	}

	/** Leave entered (by the person, or for them by "byName"). */
	public void leaveStarted(Long employeeId, String leaveType, LocalDate from, LocalDate to, int days, String byName) {
		Employee e = employees.findById(employeeId).orElse(null);
		if (e == null) return;
		LocalDate back = CompanyActivity.nextWorkingDay(to, e.getOffice());
		Map<String, String> v = new LinkedHashMap<>();
		v.put("leaveType", leaveType);
		v.put("firstDay", day(from));
		v.put("lastDay", day(to));
		v.put("days", String.valueOf(days));
		v.put("backOn", day(back));
		v.put("recordedBy", byName == null ? EmailTemplates.displayName(e.getFullName(), e.getEmail()) : byName);
		v.put("person", EmailTemplates.displayName(e.getFullName(), e.getEmail()));
		String facts = MailService.facts(new String[][] { { "Type of leave", leaveType }, { "First day away", day(from) },
				{ "Last day away", day(to) }, { "Working days", String.valueOf(days) }, { "Back at work", day(back) } });
		send("leave-started", e.getFullName(), e.getEmail(), v, facts, "/employee/panel");
		for (Supervisor s : supervisorsOf(employeeId).values()) {
			String sf = MailService.facts(new String[][] { { "Person", v.get("person") + " (" + e.getUsername() + ")" },
					{ "Type of leave", leaveType }, { "Away", day(from) + " to " + day(to) }, { "Back at work", day(back) },
					{ "Recorded by", v.get("recordedBy") } });
			send("leave-started-supervisor", s.getFullName(), s.getEmail(), v, sf, "/supervisor/leave");
		}
	}

	/** Brought back early, or leave cancelled. */
	public void resumed(Long employeeId, String leaveType, LocalDate from, String byName) {
		Employee e = employees.findById(employeeId).orElse(null);
		if (e == null) return;
		Map<String, String> v = new LinkedHashMap<>();
		v.put("leaveType", leaveType);
		v.put("from", day(from));
		v.put("resumedBy", byName == null ? "Your supervisor" : byName);
		v.put("person", EmailTemplates.displayName(e.getFullName(), e.getEmail()));
		send("leave-resumed", e.getFullName(), e.getEmail(), v, null, "/employee/fill-productivity");
		for (Supervisor s : supervisorsOf(employeeId).values())
			send("leave-resumed-supervisor", s.getFullName(), s.getEmail(), v, null, "/supervisor/leave");
	}
}
