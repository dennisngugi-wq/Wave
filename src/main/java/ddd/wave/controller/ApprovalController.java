package ddd.wave.controller;

import java.security.Principal;
import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.entity.ApprovalRequest;
import ddd.wave.entity.User;
import ddd.wave.repo.UserRepository;
import ddd.wave.service.ApprovalService;
import ddd.wave.util.Office;

/** Approving new projects, tasks and subtasks: in WAVE, or straight from the email. And placing location admins. */
@Controller
public class ApprovalController {

	private final ApprovalService approvals;
	private final UserRepository users;

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.repo.ApprovalRightRepository rights;

	public ApprovalController(ApprovalService approvals, UserRepository users) {
		this.approvals = approvals;
		this.users = users;
	}

	@GetMapping("/approvals")
	public String page(Principal principal, @RequestParam(required = false) String show, @RequestParam(required = false) Long focus,
			Model model) {
		String me = principal.getName();
		List<ApprovalRequest> all = approvals.recent();
		var pending = approvals.pendingFor(me);
		model.addAttribute("pending", pending);
		model.addAttribute("decidable", pending.stream().map(ApprovalRequest::getId).toList());
		// Everything this person may see: what they created, and everything of the offices they approve for.
		var visible = all.stream().filter(r -> r.getRequestedBy().equals(me) || approvals.mayApprove(me, r)).limit(1000).toList();
		var ids = new java.util.HashSet<>(pending.stream().map(ApprovalRequest::getId).toList());
		// The cards above the table pick what it shows; by default what waits for this person, if anything does.
		String pick = show != null ? show.toUpperCase(java.util.Locale.ROOT) : ids.isEmpty() ? "ALL" : "MINE";
		// From a message or email: show the request asked about, wherever it is now.
		if (focus != null && show == null) pick = ids.contains(focus) ? "MINE" : "ALL";
		model.addAttribute("focus", focus);
		final String picked = pick;
		model.addAttribute("show", picked);
		model.addAttribute("all", visible);
		model.addAttribute("rows", visible.stream().filter(r -> switch (picked) {
			case "MINE" -> ids.contains(r.getId());
			case "PENDING", "APPROVED", "DECLINED", "WITHDRAWN" -> picked.equals(r.getStatus());
			default -> true;
		}).toList());
		model.addAttribute("meName", me);
		model.addAttribute("restorable", visible.stream().filter(r -> ("WITHDRAWN".equals(r.getStatus()) || "DECLINED".equals(r.getStatus()))
				&& approvals.mayApprove(me, r)).map(ApprovalRequest::getId).toList());
		approvals.markSeen(me);
		return "approvals";
	}

	@PostMapping("/approvals/mine/{id}/withdraw")
	public String withdraw(@PathVariable Long id, Principal principal, RedirectAttributes ra) {
		String msg = approvals.find(id).map(r -> approvals.withdraw(r, principal.getName())).orElse("That request no longer exists.");
		ra.addFlashAttribute("approvalNotice", msg);
		return "redirect:/approvals?show=withdrawn";
	}

	@PostMapping("/approvals/{id}/delete")
	public String deleteForGood(@PathVariable Long id, Principal principal, RedirectAttributes ra) {
		ApprovalRequest r = approvals.find(id).orElse(null);
		User me = users.findByUsername(principal.getName()).orElse(null);
		if (r == null || me == null || !approvals.mayApprove(me.getUsername(), r)) {
			ra.addFlashAttribute("approvalError", "You cannot delete this request.");
			return "redirect:/approvals?show=all";
		}
		String msg = approvals.deleteForGood(r, me);
		ra.addFlashAttribute(msg.endsWith("deleted permanently.") ? "approvalNotice" : "approvalError", msg);
		return "redirect:/approvals?show=" + r.getStatus().toLowerCase();
	}

	@PostMapping("/approvals/{id}/restore")
	public String restore(@PathVariable Long id, Principal principal, RedirectAttributes ra) {
		ApprovalRequest r = approvals.find(id).orElse(null);
		User me = users.findByUsername(principal.getName()).orElse(null);
		if (r == null || me == null || !approvals.mayApprove(me.getUsername(), r)) {
			ra.addFlashAttribute("approvalError", "You cannot restore this request.");
			return "redirect:/approvals?show=all";
		}
		ra.addFlashAttribute("approvalNotice", approvals.restore(r, me));
		return "redirect:/approvals?show=mine";
	}

	@PostMapping("/approvals/{id}/{decision}")
	public String decideHere(@PathVariable Long id, @PathVariable String decision,
			@RequestParam(required = false) String reason, Principal principal, RedirectAttributes ra) {
		ApprovalRequest r = approvals.find(id).orElse(null);
		User me = users.findByUsername(principal.getName()).orElse(null);
		if (r == null || me == null || !approvals.mayApprove(me.getUsername(), r)) {
			ra.addFlashAttribute("approvalError", "You cannot approve items of that office.");
			return "redirect:/approvals";
		}
		ra.addFlashAttribute("approvalNotice", approvals.decide(r, "approve".equals(decision), reason, me));
		return "redirect:/approvals";
	}

	// ---- From the email, no sign-in: the link itself says who is deciding ----

	@GetMapping("/approvals/act/{token}")
	public String fromEmail(@PathVariable String token, @RequestParam(defaultValue = "approve") String d, Model model) {
		var link = approvals.byLink(token).orElse(null);
		model.addAttribute("link", link);
		model.addAttribute("token", token);
		model.addAttribute("approve", !"decline".equals(d));
		model.addAttribute("problem", link == null ? "This link is not valid."
				: link.expired() ? "This link has expired. Sign in to WAVE and open Approvals."
				: !approvals.mayApprove(link.approver().getUsername(), link.request()) ? "You can no longer approve items of this office."
				: null);
		return "approval-email";
	}

	@PostMapping("/approvals/act/{token}")
	public String fromEmailDecide(@PathVariable String token, @RequestParam String d,
			@RequestParam(required = false) String reason, Model model) {
		var link = approvals.byLink(token).orElse(null);
		if (link == null || link.expired() || !approvals.mayApprove(link.approver().getUsername(), link.request())) {
			return "redirect:/approvals/act/" + token;
		}
		model.addAttribute("link", link);
		model.addAttribute("done", approvals.decide(link.request(), "approve".equals(d), reason, link.approver()));
		return "approval-email";
	}

	// ---- Location admins ----

	public record AdminRow(long id, String username, String name, String email, Office office, boolean active) {
	}

	@GetMapping("/admin/location-admins")
	public String locationAdmins(Model model, Principal principal) {
		model.addAttribute("admins", users.findAll().stream().filter(u -> u instanceof ddd.wave.entity.Admin && !u.isArchived())
				.map(u -> new AdminRow(u.getId(), u.getUsername(), u.getFullName(), u.getEmail(), u.getOffice(), u.isActive()))
				.sorted((a, b) -> String.valueOf(a.name()).compareToIgnoreCase(String.valueOf(b.name()))).toList());
		model.addAttribute("offices", List.of(Office.NBO, Office.PNH, Office.VTE, Office.OTHER));
		model.addAttribute("crowded", officeAdmins.crowded());
		model.addAttribute("canChange", canPlace(principal));
		User me = users.findByUsername(principal.getName()).orElse(null);
		var all = users.findAll();
		var byId = all.stream().collect(java.util.stream.Collectors.toMap(u -> (long) u.getId(), u -> u));
		model.addAttribute("grants", rights.findAll().stream().filter(g -> byId.containsKey(g.getUserId()))
				.map(g -> { User u = byId.get(g.getUserId()); return new Grant(g.getUserId(), u.getFullName(), kindOf(u), u.getOffice(), g.isWork(), g.isPeople(), mayGrant(me, u)); })
				.sorted((a, b) -> String.valueOf(a.name()).compareToIgnoreCase(String.valueOf(b.name()))).toList());
		model.addAttribute("candidates", all.stream().filter(u -> mayGrant(me, u))
				.map(u -> new Grant(u.getId(), u.getFullName(), kindOf(u), u.getOffice(), false, false, true))
				.sorted((a, b) -> String.valueOf(a.name()).compareToIgnoreCase(String.valueOf(b.name()))).toList());
		if (me instanceof ddd.wave.entity.SuperAdmin) {
			var now = java.time.Instant.now();
			model.addAttribute("entryGrants", entryRights.findAll().stream()
					.filter(g -> byId.containsKey(g.getUserId()) && g.getExpiresAt().isAfter(now))
					.map(g -> { User u = byId.get(g.getUserId()); return new EntryGrant(g.getUserId(), u.getFullName(), roleOf(u), g.getExpiresAt().toString()); })
					.sorted((a, b) -> String.valueOf(a.name()).compareToIgnoreCase(String.valueOf(b.name()))).toList());
			model.addAttribute("entryCandidates", all.stream().filter(TeamEntryAccessController::mayBorrow)
					.map(u -> new EntryGrant(u.getId(), u.getFullName(), roleOf(u), ""))
					.sorted((a, b) -> String.valueOf(a.name()).compareToIgnoreCase(String.valueOf(b.name()))).toList());
		}
		return "admin-location-admins";
	}

	public record EntryGrant(long id, String name, String role, String expiresAt) {
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.repo.TeamEntryRightRepository entryRights;

	private static String roleOf(User u) {
		return u instanceof ddd.wave.entity.Supervisor ? "Supervisor" : "Admin";
	}

	public record Grant(long id, String name, String role, Office office, boolean work, boolean people, boolean editable) {
	}

	private static String kindOf(User u) {
		return u instanceof ddd.wave.entity.Supervisor ? "Supervisor"
				: u instanceof ddd.wave.entity.SolutionsManager ? "Solutions manager" : "Project manager";
	}

	/** An admin gives rights to managers and supervisors; an admin of one office only to the people of that office. */
	private static boolean mayGrant(User me, User to) {
		if (!(to instanceof ddd.wave.entity.Supervisor || to instanceof ddd.wave.entity.ProjectManager
				|| to instanceof ddd.wave.entity.SolutionsManager) || !to.isActive() || to.isArchived()
				|| to.getUsername().startsWith("DddDefault") || me == null || me.getId() == to.getId()) return false;
		return me instanceof ddd.wave.entity.SuperAdmin || me.getOffice() == null || me.getOffice() == to.getOffice();
	}

	@PostMapping("/admin/approval-rights")
	public String grant(@RequestParam(required = false) Long userId, @RequestParam(defaultValue = "false") boolean work,
			@RequestParam(defaultValue = "false") boolean people, Principal principal, RedirectAttributes ra) {
		User me = users.findByUsername(principal.getName()).orElse(null);
		User to = userId == null ? null : users.findById(userId).orElse(null);
		if (to == null || !mayGrant(me, to)) {
			ra.addFlashAttribute("locError", to == null ? "Choose a person first." : "You cannot change that person's approval rights.");
		} else if (!work && !people) {
			rights.deleteById(userId);
			ra.addFlashAttribute("locNotice", to.getFullName() + " can no longer approve.");
		} else {
			var g = rights.findById(userId).orElseGet(ddd.wave.entity.ApprovalRight::new);
			g.setUserId(userId);
			g.setWork(work);
			g.setPeople(people);
			g.setGrantedBy(principal.getName());
			g.setGrantedAt(java.time.LocalDateTime.now());
			rights.save(g);
			ra.addFlashAttribute("locNotice", to.getFullName() + " can now approve "
					+ (work && people ? "new work and people's requests" : work ? "new work" : "people's requests") + ".");
		}
		return "redirect:/admin/location-admins";
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.OfficeAdmins officeAdmins;

	/** The super admin and admins of every office (no office of their own) place location admins. */
	private boolean canPlace(Principal principal) {
		User me = users.findByUsername(principal.getName()).orElse(null);
		return me instanceof ddd.wave.entity.SuperAdmin || (me instanceof ddd.wave.entity.Admin && me.getOffice() == null)
				|| (me != null && me.getRoles().stream().anyMatch(r -> r.getName().equals("ROLE_SOLUTIONS")));
	}

	@PostMapping("/admin/location-admins/{id}")
	public String place(@PathVariable Long id, @RequestParam(required = false) Office office, Principal principal,
			RedirectAttributes ra) {
		if (!canPlace(principal)) {
			ra.addFlashAttribute("locError", "Only the super admin or an admin of every office can change this.");
			return "redirect:/admin/location-admins";
		}
		users.findById(id).filter(u -> u instanceof ddd.wave.entity.Admin).ifPresent(u -> {
			var taken = u.isActive() && !u.isArchived() ? officeAdmins.refusal(u, office) : java.util.Optional.<String>empty();
			if (taken.isPresent()) {
				ra.addFlashAttribute("locError", taken.get());
				return;
			}
			u.setOffice(office);
			users.save(u);
			ra.addFlashAttribute("locNotice", office == null ? u.getFullName() + " is an admin of every office again."
					: u.getFullName() + " is now the location admin for " + office + ". New projects, tasks and subtasks of "
							+ office + " made by others wait for their approval.");
		});
		return "redirect:/admin/location-admins";
	}
}
