package ddd.wave.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

import ddd.wave.entity.Employee;
import ddd.wave.entity.Productivity;
import ddd.wave.repo.ProductivityRepository;

/**
 * Filters, summarises and pages one employee's productivity logs. Shared by the employee's own
 * "My logs" page and the supervisor's view of an employee, so both look and behave the same.
 * Supervisors get extra filters (subtask, notes) because they review many people's work.
 */
@Component
public class ProductivityLogView {

	@Autowired
	private ProductivityRepository productivityRepository;

	public record Opt(String value, String label) {
	}

	public void fill(Model model, Employee employee, String baseUrl, boolean staff, LocalDate from, LocalDate to,
			Long project, Long subtask, String perf, boolean notesOnly, String q, String sort, int page, int size) {

		List<Productivity> every = productivityRepository.findByEmployee(employee, PageRequest.of(0, 5000,
				Sort.by("date").descending().and(Sort.by("startTime").descending()))).getContent();

		// Dropdown options come from what the person actually logged.
		Map<String, String> projects = new LinkedHashMap<>();
		Map<String, String> subtasks = new LinkedHashMap<>();
		for (Productivity p : every) {
			if (p.getProjectId() != null && p.getProjectName() != null)
				projects.putIfAbsent(String.valueOf(p.getProjectId()), p.getProjectName());
			if (p.getSubtask() != null)
				subtasks.putIfAbsent(String.valueOf(p.getSubtask().getId()), p.getSubtask().getSubtaskName());
		}

		String needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
		String perfKey = perf == null ? "" : perf;
		List<Productivity> hits = new ArrayList<>();
		for (Productivity p : every) {
			if (from != null && p.getDate().isBefore(from)) continue;
			if (to != null && p.getDate().isAfter(to)) continue;
			if (project != null && !project.equals(p.getProjectId())) continue;
			if (staff && subtask != null && (p.getSubtask() == null || !subtask.equals(p.getSubtask().getId()))) continue;
			if (staff && notesOnly && (p.getNotes() == null || p.getNotes().isBlank())) continue;
			if ("late".equals(perfKey) ? !p.isLate() : !perfKey.isEmpty() && !perfKey.equals(p.getResult().key())) continue;
			if (!needle.isEmpty()) {
				String hay = ((p.getProjectName() == null ? "" : p.getProjectName()) + " "
						+ (p.getSubtask() == null ? "" : p.getSubtask().getSubtaskName() + " "
								+ String.join(" ", p.getSubtask().getTaskNames()))
						+ " " + (p.getNotes() == null ? "" : p.getNotes()) + (p.isBackfill() ? " backfill" : "") + (p.isLate() ? " late " + p.getLateReason() : "")).toLowerCase(Locale.ROOT);
				if (!hay.contains(needle)) continue;
			}
			hits.add(p);
		}
		if ("oldest".equals(sort)) {
			java.util.Collections.reverse(hits);
		}

		long minutes = workedMinutes(hits);
		model.addAttribute("totalBreak", hm(breakMinutes(hits)));
		long units = hits.stream().mapToLong(Productivity::getUnitsCompleted).sum();
		long below = hits.stream().filter(p -> java.util.Set.of("below", "close").contains(p.getResult().key())).count();

		int safeSize = Math.min(Math.max(size, 5), 100);
		int pages = Math.max(1, (int) Math.ceil(hits.size() / (double) safeSize));
		int safePage = Math.min(Math.max(page, 0), pages - 1);
		int fromIdx = safePage * safeSize;
		List<Productivity> slice = hits.subList(Math.min(fromIdx, hits.size()), Math.min(fromIdx + safeSize, hits.size()));

		model.addAttribute("logPage", new PageImpl<>(slice, PageRequest.of(safePage, safeSize), hits.size()));
		model.addAttribute("currentPage", safePage);
		model.addAttribute("totalPages", pages);
		model.addAttribute("totalEntries", hits.size());
		model.addAttribute("allEntries", every.size());
		model.addAttribute("totalTime", hm(minutes));
		model.addAttribute("totalUnits", units);
		model.addAttribute("belowCount", below);
		model.addAttribute("staffView", staff);
		model.addAttribute("logsBase", baseUrl);
		model.addAttribute("projectOptions", toOpts(projects));
		model.addAttribute("subtaskOptions", toOpts(subtasks));
		model.addAttribute("fFrom", from == null ? "" : from.toString());
		model.addAttribute("fTo", to == null ? "" : to.toString());
		model.addAttribute("fProject", project == null ? "" : project.toString());
		model.addAttribute("fSubtask", subtask == null ? "" : subtask.toString());
		model.addAttribute("fPerf", perfKey);
		model.addAttribute("fNotes", notesOnly);
		model.addAttribute("fQ", q == null ? "" : q.trim());
		model.addAttribute("fSort", "oldest".equals(sort) ? "oldest" : "newest");
		model.addAttribute("filtersActive", from != null || to != null || project != null || subtask != null
				|| !perfKey.isEmpty() || notesOnly || !needle.isEmpty());

		// Query string that keeps the filters while paging.
		StringBuilder qs = new StringBuilder();
		add(qs, "from", from == null ? null : from.toString());
		add(qs, "to", to == null ? null : to.toString());
		add(qs, "project", project == null ? null : project.toString());
		add(qs, "subtask", subtask == null ? null : subtask.toString());
		add(qs, "perf", perfKey);
		add(qs, "notes", notesOnly ? "1" : null);
		add(qs, "q", q == null ? null : q.trim());
		add(qs, "sort", "oldest".equals(sort) ? "oldest" : null);
		add(qs, "size", String.valueOf(safeSize));
		model.addAttribute("pageHref", baseUrl + "?" + qs + "&page=");
	}

	private static boolean isBreakRow(Productivity p) {
		return p.getSubtask() != null && "Break Time".equals(p.getSubtask().getSubtaskName());
	}

	public static long workedMinutes(List<Productivity> rows) {
		return rows.stream().filter(p -> !isBreakRow(p)).mapToLong(Productivity::workedMinutes).sum();
	}

	/** Time between start and end that was not worked. */
	public static long breakMinutes(List<Productivity> rows) {
		return rows.stream().filter(p -> !isBreakRow(p)).mapToLong(p -> Math.max(0,
				Productivity.minutesBetween(p.getStartTime(), p.getEndTime()) - p.workedMinutes())).sum();
	}

	public static String hm(long minutes) {
		return (minutes / 60) + "h " + String.format("%02d", minutes % 60) + "m";
	}

	private static void add(StringBuilder qs, String k, String v) {
		if (v == null || v.isBlank()) return;
		if (qs.length() > 0) qs.append('&');
		qs.append(k).append('=').append(URLEncoder.encode(v, StandardCharsets.UTF_8));
	}

	private static List<Opt> toOpts(Map<String, String> m) {
		List<Opt> out = new ArrayList<>();
		m.forEach((k, v) -> out.add(new Opt(k, v)));
		out.sort((a, b) -> a.label().compareToIgnoreCase(b.label()));
		return out;
	}
}
