package ddd.wave.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.entity.QaNote;
import ddd.wave.entity.Subtask;
import ddd.wave.repo.QaNoteRepository;
import ddd.wave.repo.SubtaskRepository;

/** Units per hour of each person on each subtask in a period, against the subtask average and target. */
@Service
public class QaService {

	/** Under this share of the target (percent) someone is "below target", here and on the dashboards. */
	public static final int BELOW = 90;

	private final JdbcTemplate jdbc;
	private final SubtaskRepository subtasks;
	private final QaNoteRepository notes;

	public QaService(JdbcTemplate jdbc, SubtaskRepository subtasks, QaNoteRepository notes) {
		this.jdbc = jdbc;
		this.subtasks = subtasks;
		this.notes = notes;
	}

	public record Row(Long employeeId, String staffId, String name, Long subtaskId, String subtask, String project,
			long minutes, long units, double perHour, double average, int target, int ofAverage, String ofTarget,
			boolean belowAverage, boolean belowTarget, long followUps, String lastAction, boolean open) {
		public String time() {
			return minutes / 60 + "h " + String.format("%02d", minutes % 60) + "m";
		}
	}

	@Transactional(readOnly = true)
	public List<Row> rows(Set<Long> ids, Map<Long, String> projectOf, LocalDate from, LocalDate to, int minMinutes) {
		if (ids.isEmpty()) return List.of();
		Map<Long, Subtask> subs = subtasks.findAllById(ids).stream()
				.filter(s -> s.getUnitType() != null && s.isMeasured(1)) // HOURS subtasks count when units were logged
				.collect(Collectors.toMap(Subtask::getId, s -> s));
		if (subs.isEmpty()) return List.of();
		String in = subs.keySet().stream().map(String::valueOf).collect(Collectors.joining(","));
		var data = jdbc.queryForList("select x.employee_id, x.subtask_id, coalesce(sum(x.duration),0) dur, coalesce(sum(x.units_completed),0) u, "
				+ "u.full_name, u.username from productivity x join user u on u.id = x.employee_id "
				+ "where x.date between ? and ? and x.subtask_id in (" + in + ") group by x.employee_id, x.subtask_id, u.full_name, u.username",
				from, to);
		// Subtask averages: all units over all time, people with enough time only.
		Map<Long, long[]> tot = new HashMap<>();
		for (var d : data) {
			long m = ((Number) d.get("dur")).longValue() / 60_000_000_000L;
			if (m < minMinutes || !subs.get(((Number) d.get("subtask_id")).longValue()).isMeasured(((Number) d.get("u")).longValue())) continue;
			long[] a = tot.computeIfAbsent(((Number) d.get("subtask_id")).longValue(), k -> new long[2]);
			a[0] += m;
			a[1] += ((Number) d.get("u")).longValue();
		}
		Map<String, List<QaNote>> history = notes.findBySubtaskIdInOrderByCreatedAtDesc(subs.keySet()).stream()
				.collect(Collectors.groupingBy(n -> n.getEmployeeId() + "/" + n.getSubtaskId()));
		List<Row> out = new ArrayList<>();
		for (var d : data) {
			long sid = ((Number) d.get("subtask_id")).longValue(), eid = ((Number) d.get("employee_id")).longValue();
			long m = ((Number) d.get("dur")).longValue() / 60_000_000_000L, u = ((Number) d.get("u")).longValue();
			long[] a = tot.get(sid);
			Subtask s = subs.get(sid);
			if (m < minMinutes || a == null || a[0] == 0 || !s.isMeasured(u)) continue;
			double ph = u * 60.0 / m, avg = a[1] * 60.0 / a[0];
			int target = s.getTargetProductivity();
			var h = history.getOrDefault(eid + "/" + sid, List.of());
			out.add(new Row(eid, String.valueOf(d.get("username")), String.valueOf(d.get("full_name")), sid, s.getSubtaskName().trim(),
					projectOf.getOrDefault(sid, ""), m, u, Math.round(ph * 10) / 10.0, Math.round(avg * 10) / 10.0, target,
					avg > 0 ? (int) Math.round(ph * 100 / avg) : 100, target > 0 ? Math.round(ph * 100 / target) + "%" : "-",
					ph < avg - 0.0001, target > 0 && ph < target * BELOW / 100.0, h.size(), h.isEmpty() ? null : h.get(0).getAction(),
					h.stream().anyMatch(n -> "OPEN".equals(n.getStatus()))));
		}
		out.sort(Comparator.comparingInt(Row::ofAverage));
		return out;
	}

	/** Someone assigned to the work who recorded nothing at all in the period (and was not on leave). */
	public record Idle(Long employeeId, String staffId, String name, Long subtaskId, String subtask, String project,
			int subtasks, LocalDate lastEntry, long followUps, String lastAction, boolean open) {
	}

	/**
	 * People assigned to these subtasks (leave and shared downtime left out) with no entries anywhere in the period and
	 * no leave overlapping it. One row per person, on the first of their subtasks; the latest entry they ever made is shown.
	 */
	@Transactional(readOnly = true)
	public List<Idle> idle(Set<Long> ids, Map<Long, String> projectOf, LocalDate from, LocalDate to) {
		if (ids.isEmpty()) return List.of();
		Map<Long, Subtask> subs = subtasks.findAllById(ids).stream()
				.filter(s -> s.isMeasured() || s.isMeasured(1))
				.collect(Collectors.toMap(Subtask::getId, s -> s));
		if (subs.isEmpty()) return List.of();
		String in = subs.keySet().stream().map(String::valueOf).collect(Collectors.joining(","));
		var assigned = jdbc.queryForList("select se.employee_id, se.subtask_id, u.full_name, u.username from subtask_employee se "
				+ "join user u on u.id = se.employee_id where se.subtask_id in (" + in + ") and u.is_active = 1 and u.archived = 0 "
				+ "and not exists (select 1 from productivity x where x.employee_id = se.employee_id and x.date between ? and ?) "
				+ "and not exists (select 1 from leave_period l where l.employee_id = se.employee_id and l.from_date <= ? and l.to_date >= ? "
				+ "and (l.returned_on is null or l.returned_on > ?)) order by u.full_name, se.subtask_id", from, to, to, from, from);
		Map<Long, LocalDate> last = new HashMap<>();
		if (!assigned.isEmpty()) {
			String people = assigned.stream().map(r -> String.valueOf(r.get("employee_id"))).distinct().collect(Collectors.joining(","));
			jdbc.query("select employee_id, max(date) d from productivity where employee_id in (" + people + ") group by employee_id",
					rs -> { last.put(rs.getLong(1), rs.getDate(2).toLocalDate()); });
		}
		Map<String, List<QaNote>> history = notes.findBySubtaskIdInOrderByCreatedAtDesc(subs.keySet()).stream()
				.collect(Collectors.groupingBy(n -> n.getEmployeeId() + "/" + n.getSubtaskId()));
		Map<Long, List<Map<String, Object>>> byPerson = assigned.stream().collect(Collectors.groupingBy(
				r -> ((Number) r.get("employee_id")).longValue(), java.util.LinkedHashMap::new, Collectors.toList()));
		List<Idle> out = new ArrayList<>();
		byPerson.forEach((eid, list) -> {
			var first = list.get(0);
			long sid = ((Number) first.get("subtask_id")).longValue();
			var h = history.getOrDefault(eid + "/" + sid, List.of());
			out.add(new Idle(eid, String.valueOf(first.get("username")), String.valueOf(first.get("full_name")), sid,
					subs.get(sid).getSubtaskName().trim(), projectOf.getOrDefault(sid, ""), list.size(), last.get(eid), h.size(),
					h.isEmpty() ? null : h.get(0).getAction(), h.stream().anyMatch(n -> "OPEN".equals(n.getStatus()))));
		});
		return out;
	}

}
