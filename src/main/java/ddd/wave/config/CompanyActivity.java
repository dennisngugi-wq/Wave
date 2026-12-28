package ddd.wave.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The company-wide project of the old PRS: leave, meetings and training. Every employee can pick anything under it,
 * so tasks and subtasks added to this project in the admin screens appear for everyone.
 */
public final class CompanyActivity {

	public static final String PROJECT = "Company Downtime";
	/** Entries under this task are dated today or later. */
	public static final String PLANNED = "Annual_Planned";

	public static final Map<String, List<String>> LEAVE = new LinkedHashMap<>();
	static {
		LEAVE.put(PLANNED, List.of("Annual Leave", "Public Holiday", "Sick Leave", "Compassionate Leave", "Maternity Leave",
				"Paternity Leave", "Study Leave", "Unpaid Leave", "Project downtime"));
		LEAVE.put("Annual_Unplanned", List.of("Personal Leave", "Sick Leave", "Project downtime"));
		LEAVE.put("Company Downtime", List.of("Meeting", "Team Engagement"));
		LEAVE.put("Training (Operator)", List.of("Training (Operator)"));
	}

	/** Leave is entered on the "Leave Days" downtime subtask (live data writes it " Leave Days" in places). */
	public static final String LEAVE_SUBTASK = "Leave Days";

	/** What the person picks when entering leave; shown to supervisors and in reports. */
	public static final List<String> LEAVE_TYPES = List.of("Annual Leave", "Sick Leave", "Personal Leave",
			"Compassionate Leave", "Maternity Leave", "Paternity Leave", "Study Leave", "Unpaid Leave");

	/** A holiday or leave: a whole day booked by date, never timed. */
	public static boolean isDayOff(String subtaskName) {
		return subtaskName != null && ("Public Holiday".equalsIgnoreCase(subtaskName.trim())
				|| LEAVE_TYPES.stream().anyMatch(subtaskName.trim()::equalsIgnoreCase));
	}

	/** Live's downtime tasks: every project has them and every employee is on them. */
	public static boolean isSharedDowntimeTask(String taskName) {
		if (taskName == null) return false;
		String n = taskName.trim().toLowerCase();
		return n.equals("company downtime") || n.equals("project downtime") || n.equals("project down time");
	}

	/** How a project is shown, as in PRS: "101806 Bovitz - CS" (code, then name). */
	public static String projectLabel(ddd.wave.entity.Project p) {
		return p.getProjectName();
	}

	/**
	 * Leave, downtime (meetings, training, breaks, tool issues...) and hours-only subtasks have no output to measure, so
	 * they are never judged against a target or counted as "below target". {@code s} is the SQL alias of the subtask.
	 */
	public static String measuredSql(String s) {
		return "(" + s + ".unit_type <> 'HOURS' and trim(" + s + ".subtask_name) <> '" + LEAVE_SUBTASK + "' and not exists (select 1 from task_subtask ts_m"
				+ " join task t_m on t_m.id = ts_m.task_id where ts_m.subtask_id = " + s + ".id and lower(trim(t_m.task_name)) in "
				+ "('company downtime', 'project downtime', 'project down time')))";
	}

	public static boolean isMeasured(ddd.wave.entity.Subtask s) {
		if (s == null || s.getUnitType() == ddd.wave.util.UnitType.HOURS || isLeave(s.getSubtaskName())) return false;
		return !isDowntime(s);
	}

	/**
	 * Is this work judged against the target? Most live subtasks carry the unit type HOURS even though people log units
	 * against a per-hour target (user decision 2026-12-11): such work counts as measured whenever units were logged.
	 * Hours-only entries (no units), leave and shared downtime are never measured. {@code units} is the units of the
	 * entry, or of the entries being judged together.
	 */
	public static boolean isMeasured(ddd.wave.entity.Subtask s, long units) {
		if (isMeasured(s)) return true;
		return s != null && s.getUnitType() == ddd.wave.util.UnitType.HOURS && units > 0 && s.getTargetProductivity() > 0
				&& !isLeave(s.getSubtaskName()) && !isDowntime(s);
	}

	private static boolean isDowntime(ddd.wave.entity.Subtask s) {
		return !s.getTasks().isEmpty() && s.getTasks().stream().allMatch(t -> isSharedDowntimeTask(t.getTaskName()));
	}

	public static boolean isLeave(String subtaskName) {
		return subtaskName != null && LEAVE_SUBTASK.equalsIgnoreCase(subtaskName.trim());
	}

	private static volatile java.util.Map<java.time.LocalDate, java.util.Set<ddd.wave.util.Office>> holidays = java.util.Map.of();
	private static final ddd.wave.util.Office EVERY_OFFICE = null;

	/** Replaces the public holidays leave skips (called when they change). */
	public static void setHolidays(java.util.Collection<ddd.wave.entity.PublicHoliday> all) {
		java.util.Map<java.time.LocalDate, java.util.Set<ddd.wave.util.Office>> m = new java.util.HashMap<>();
		for (ddd.wave.entity.PublicHoliday h : all) {
			java.util.Set<ddd.wave.util.Office> offices = m.computeIfAbsent(h.getDate(), k -> new java.util.HashSet<>());
			if (h.getOffice() == null) offices.add(null); else offices.add(h.getOffice());
		}
		holidays = m;
	}

	/** A public holiday in this office (every-office holidays count for all, and for an unknown office). */
	public static boolean isHoliday(java.time.LocalDate day, ddd.wave.util.Office office) {
		java.util.Set<ddd.wave.util.Office> o = holidays.get(day);
		return o != null && (o.contains(EVERY_OFFICE) || (office != null && o.contains(office)));
	}

	private static boolean working(java.time.LocalDate d, ddd.wave.util.Office office) {
		return d.getDayOfWeek().getValue() <= 5 && !isHoliday(d, office);
	}

	/** The working days (Monday to Friday, not public holidays) of a leave of {@code count} days starting on {@code first}. */
	public static List<java.time.LocalDate> leaveDays(java.time.LocalDate first, int count, ddd.wave.util.Office office) {
		List<java.time.LocalDate> days = new java.util.ArrayList<>();
		for (java.time.LocalDate d = first; days.size() < count; d = d.plusDays(1)) {
			if (working(d, office)) days.add(d);
		}
		return days;
	}

	public static List<java.time.LocalDate> leaveDays(java.time.LocalDate first, int count) {
		return leaveDays(first, count, null);
	}

	/** The first working day after {@code day}: when someone back from leave can enter work again. */
	public static java.time.LocalDate nextWorkingDay(java.time.LocalDate day, ddd.wave.util.Office office) {
		java.time.LocalDate d = day.plusDays(1);
		while (!working(d, office)) d = d.plusDays(1);
		return d;
	}

	public static java.time.LocalDate nextWorkingDay(java.time.LocalDate day) {
		return nextWorkingDay(day, null);
	}

	private CompanyActivity() {
	}
}
