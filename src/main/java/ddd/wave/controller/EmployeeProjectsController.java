package ddd.wave.controller;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.config.CompanyActivity;
import ddd.wave.entity.Employee;
import ddd.wave.entity.Project;
import ddd.wave.entity.ProjectAssignment;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.ProjectAssignmentRepository;
import ddd.wave.repo.ProjectRepository;

/**
 * The projects a person is assigned to. They choose their own tasks and subtasks inside those projects. A person with
 * no project at all can pick from every project.
 */
@Controller
public class EmployeeProjectsController {

	private final EmployeeRepository employees;
	private final ProjectRepository projects;
	private final ProjectAssignmentRepository assignments;

	public EmployeeProjectsController(EmployeeRepository employees, ProjectRepository projects, ProjectAssignmentRepository assignments) {
		this.employees = employees;
		this.projects = projects;
		this.assignments = assignments;
	}

	private static String label(Project p) {
		return CompanyActivity.projectLabel(p);
	}

	@GetMapping("/admin/employee-projects/{id}")
	@Transactional(readOnly = true)
	public String page(@PathVariable Long id, @RequestParam(required = false) String q, Model model) {
		Employee e = employees.findById(id).orElse(null);
		if (e == null) {
			model.addAttribute("message", "Employee not found");
			return "error";
		}
		List<Long> mine = assignments.findByEmployeeId(id).stream().map(ProjectAssignment::getProjectId).toList();
		List<Project> assigned = projects.findAllById(mine).stream().filter(p -> !p.isArchived())
				.sorted(Comparator.comparing(p -> label(p), String.CASE_INSENSITIVE_ORDER)).toList();
		String needle = q == null ? "" : q.trim().toLowerCase();
		List<Project> found = new ArrayList<>();
		if (!needle.isEmpty()) {
			found = projects.findAll().stream()
					.filter(p -> !p.isArchived() && p.isEnabled() && !mine.contains(p.getId()))
					.filter(p -> !CompanyActivity.PROJECT.equals(p.getProjectName()))
					.filter(p -> (label(p)).toLowerCase().contains(needle))
					.sorted(Comparator.comparing(p -> label(p), String.CASE_INSENSITIVE_ORDER)).limit(30).toList();
		}
		model.addAttribute("employee", e);
		model.addAttribute("assigned", assigned.stream().map(p -> new Row(p.getId(), label(p), p.getOffice() == null ? "" : p.getOffice().name())).toList());
		model.addAttribute("found", found.stream().map(p -> new Row(p.getId(), label(p), p.getOffice() == null ? "" : p.getOffice().name())).toList());
		model.addAttribute("q", q == null ? "" : q.trim());
		return "admin-employee-projects";
	}

	public record Row(Long id, String name, String office) {
	}

	@PostMapping("/admin/employee-projects/{id}/add")
	@Transactional
	public String add(@PathVariable Long id, @RequestParam(required = false) List<Long> projectIds, Principal who, RedirectAttributes ra) {
		Employee e = employees.findById(id).orElse(null);
		int added = 0;
		if (e != null && projectIds != null) {
			for (Long pid : new java.util.LinkedHashSet<>(projectIds)) {
				Project p = projects.findById(pid).orElse(null);
				if (p == null || p.isArchived() || assignments.existsByProjectIdAndEmployeeId(pid, id)) continue;
				ProjectAssignment a = new ProjectAssignment();
				a.setProjectId(pid);
				a.setEmployeeId(id);
				a.setAssignedBy(who.getName());
				a.setAssignedAt(LocalDateTime.now());
				assignments.save(a);
				added++;
			}
		}
		ra.addFlashAttribute("waveNotice", added == 0 ? "Tick at least one project to assign." : added + (added == 1 ? " project" : " projects") + " assigned.");
		ra.addFlashAttribute("waveNoticeType", added == 0 ? "error" : "success");
		return "redirect:/admin/employee-projects/" + id;
	}

	@PostMapping("/admin/employee-projects/{id}/remove/{projectId}")
	@Transactional
	public String remove(@PathVariable Long id, @PathVariable Long projectId, RedirectAttributes ra) {
		assignments.deleteByProjectIdAndEmployeeId(projectId, id);
		ra.addFlashAttribute("waveNotice", "Removed from the project.");
		ra.addFlashAttribute("waveNoticeType", "success");
		return "redirect:/admin/employee-projects/" + id;
	}
}
