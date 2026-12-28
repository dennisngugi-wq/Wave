package ddd.wave.controller;

import java.security.Principal;
import java.util.Comparator;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.config.CompanyActivity;
import ddd.wave.entity.ProjectLead;
import ddd.wave.repo.ProjectRepository;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Who supervises and who manages each project. Admins change both, on any project; a manager changes the supervisors of
 * the projects they manage.
 */
@Controller
public class LeadsController {

	public record Lead(Long id, Long projectId, String project, String kind, Long userId, String name, String staffId,
			String office, boolean mayChange) {
	}

	/** "offices": for a project, where it runs; for a person, their own office, or empty when they have none. */
	public record Option(Long id, String label, String offices) {
	}

	private static final List<String> OFFICES = List.of("NBO", "PNH", "VTE");

	private final JdbcTemplate jdbc;
	private final ProjectRepository projects;

	public LeadsController(JdbcTemplate jdbc, ProjectRepository projects) {
		this.jdbc = jdbc;
		this.projects = projects;
	}

	private static boolean admin(HttpServletRequest r) {
		return r.isUserInRole("ADMIN") || r.isUserInRole("SUPERADMIN");
	}

	private static void gate(HttpServletRequest r) {
		if (!admin(r) && !r.isUserInRole("MANAGER")) throw new AccessDeniedException("For admins and managers");
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.SupervisorScope supervisorScope;

	/** The projects this person may change: all for an admin, otherwise those they manage. */
	private List<Option> mine(HttpServletRequest rq, Principal who) {
		java.util.Set<Long> own = admin(rq) ? null : new java.util.HashSet<>(jdbc.queryForList(
				"select l.project_id from project_lead l join `user` u on u.id = l.user_id where u.username = ? and l.kind = 'MANAGER' "
						+ "union select tp.project_id from project_manager_task pm join task_project tp on tp.task_id = pm.task_id "
						+ "join task t on t.id = tp.task_id join `user` u on u.id = pm.project_manager_id where u.username = ?",
				Long.class, who.getName(), who.getName()));
		java.util.Set<Long> atOffice = admin(rq) ? null : supervisorScope.officeProjects(who.getName());
		return projects.findAll().stream().filter(p -> !p.isArchived() && (own == null || own.contains(p.getId()))
				&& (atOffice == null || atOffice.contains(p.getId())))
				.map(p -> new Option(p.getId(), CompanyActivity.projectLabel(p), String.join(" ", officesOf(p))))
				.sorted(Comparator.comparing(Option::label, String.CASE_INSENSITIVE_ORDER)).toList();
	}

	/** The offices a project runs in; one with none set may be led from any. */
	private static List<String> officesOf(ddd.wave.entity.Project p) {
		List<String> found = p.getTasks().stream().map(t -> t.officeOr(p)).filter(java.util.Objects::nonNull)
				.map(Enum::name).filter(OFFICES::contains).distinct().sorted().toList();
		return found.isEmpty() ? OFFICES : found;
	}

	private List<Option> people(String role) {
		return jdbc.query("select distinct u.id, u.full_name, u.username, u.office from `user` u join user_roles ur on ur.user_id = u.id "
				+ "join role r on r.id = ur.role_id where r.name = ? and u.is_active = 1 and u.archived = 0 "
				+ "and u.username not like 'DddDefault%' order by u.full_name",
				(rs, i) -> new Option(rs.getLong(1), rs.getString(2) + " (" + rs.getString(3) + ")"
						+ (rs.getString(4) == null ? " - no office set" : ""), rs.getString(4) == null ? "" : rs.getString(4)), role);
	}

	@GetMapping("/leads")
	@Transactional(readOnly = true)
	public String page(Model model, HttpServletRequest rq, Principal who) {
		gate(rq);
		boolean admin = admin(rq);
		List<Option> options = mine(rq, who);
		java.util.Map<Long, String> names = new java.util.HashMap<>();
		options.forEach(o -> names.put(o.id(), o.label()));
		List<Lead> leads = jdbc.query("select l.id, l.project_id, l.kind, u.id, u.full_name, u.username, u.office from project_lead l "
				+ "join `user` u on u.id = l.user_id order by u.full_name",
				(rs, i) -> new Lead(rs.getLong(1), rs.getLong(2), names.get(rs.getLong(2)), rs.getString(3), rs.getLong(4),
						rs.getString(5), rs.getString(6), rs.getString(7),
						admin || ProjectLead.SUPERVISOR.equals(rs.getString(3))))
				.stream().filter(l -> l.project() != null)
				.sorted(Comparator.comparing(Lead::project, String.CASE_INSENSITIVE_ORDER).thenComparing(Lead::kind)).toList();
		model.addAttribute("leads", leads);
		model.addAttribute("projectOptions", options);
		model.addAttribute("supervisorOptions", people("ROLE_SUPERVISOR"));
		model.addAttribute("managerOptions", admin ? people("ROLE_MANAGER") : List.of());
		model.addAttribute("isAdmin", admin);
		return "leads";
	}

	@PostMapping("/leads")
	@Transactional
	public String save(@RequestParam Long projectId, @RequestParam String kind, @RequestParam Long userId,
			@RequestParam(required = false) String location, @RequestParam(required = false) Long replace, HttpServletRequest rq, Principal who, RedirectAttributes ra) {
		gate(rq);
		String k = ProjectLead.MANAGER.equals(kind) ? ProjectLead.MANAGER : ProjectLead.SUPERVISOR;
		if (!admin(rq) && ProjectLead.MANAGER.equals(k)) throw new AccessDeniedException("Admins assign managers");
		Option project = mine(rq, who).stream().filter(o -> o.id().equals(projectId)).findFirst()
				.orElseThrow(() -> new AccessDeniedException("Not your project"));
		Option person = people("ROLE_" + k).stream().filter(o -> o.id().equals(userId)).findFirst().orElse(null);
		if (person == null) return done(ra, "Choose a " + k.toLowerCase() + ".", false);
		if (location == null || !List.of(project.offices().split(" ")).contains(location)) {
			return done(ra, "Choose one of the project's locations.", false);
		}
		if (!person.offices().isEmpty() && !person.offices().equals(location)) {
			return done(ra, "That person is not at " + location + ". Change the location or the person.", false);
		}
		if (replace != null) delete(replace, rq, who);
		int n = jdbc.update("insert into project_lead (project_id, user_id, kind) select ?, ?, ? from dual where not exists "
				+ "(select 1 from project_lead x where x.project_id = ? and x.user_id = ? and x.kind = ?)",
				projectId, userId, k, projectId, userId, k);
		return done(ra, n > 0 || replace != null ? "Saved." : "They are already on that project.", n > 0 || replace != null);
	}

	private boolean delete(Long id, HttpServletRequest rq, Principal who) {
		var row = jdbc.queryForList("select project_id, kind from project_lead where id = ?", id);
		if (row.isEmpty()) return false;
		long project = ((Number) row.get(0).get("project_id")).longValue();
		if (!admin(rq) && (ProjectLead.MANAGER.equals(row.get(0).get("kind"))
				|| mine(rq, who).stream().noneMatch(o -> o.id() == project))) {
			throw new AccessDeniedException("Not yours to remove");
		}
		return jdbc.update("delete from project_lead where id = ?", id) > 0;
	}

	@PostMapping("/leads/{id}/remove")
	@Transactional
	public String remove(@PathVariable Long id, HttpServletRequest rq, Principal who, RedirectAttributes ra) {
		gate(rq);
		return done(ra, delete(id, rq, who) ? "Removed." : "That line no longer exists.", true);
	}

	private static String done(RedirectAttributes ra, String msg, boolean ok) {
		ra.addFlashAttribute("waveNotice", msg);
		ra.addFlashAttribute("waveNoticeType", ok ? "success" : "error");
		return "redirect:/leads";
	}
}
