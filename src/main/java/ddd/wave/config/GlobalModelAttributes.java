package ddd.wave.config;

import java.security.Principal;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import ddd.wave.entity.User;
import ddd.wave.repo.UserRepository;

@ControllerAdvice
public class GlobalModelAttributes {

	@Autowired
	private UserRepository userRepository;

	/** A one-time message (for example "you are already signed in"), shown once and then forgotten. */
	@ModelAttribute("waveNotice")
	public String waveNotice(jakarta.servlet.http.HttpSession session, jakarta.servlet.http.HttpServletRequest request) {
		// /dashboard only forwards to the role's own page: keep the notice for the page that is shown.
		if (session == null || request.getRequestURI().endsWith("/dashboard") || request.getRequestURI().contains("/upload-progress")) return null;
		Object n = session.getAttribute("waveNotice");
		if (n != null) session.removeAttribute("waveNotice");
		return n == null ? null : n.toString();
	}

	@ModelAttribute("waveNoticeType")
	public String waveNoticeType(jakarta.servlet.http.HttpSession session, jakarta.servlet.http.HttpServletRequest request) {
		if (session == null || request.getRequestURI().endsWith("/dashboard") || request.getRequestURI().contains("/upload-progress")) return null;
		Object type = session.getAttribute("waveNoticeType");
		if (type != null) session.removeAttribute("waveNoticeType");
		return type == null ? null : type.toString();
	}

	@ModelAttribute("archivedCount")
	public long archivedCount(Principal principal) {
		return principal == null ? 0 : userRepository.findAll().stream().filter(User::isArchived).count();
	}

	@Autowired
	private ddd.wave.repo.UserRestrictionRepository restrictionRepository;

	/** Path patterns switched off for this user, so the page can hide links the server would refuse. */
	@ModelAttribute("deniedPaths")
	public String deniedPaths(Principal principal) {
		if (principal == null) return "";
		return userRepository.findByUsername(principal.getName())
				.map(u -> restrictionRepository.findByUserId(u.getId()).stream()
						.map(r -> Permission.valueOf(r.getCode()).getRegex())
						.collect(java.util.stream.Collectors.joining(" ")))
				.orElse("");
	}

	@ModelAttribute("currentUser")
	public String currentUser(Principal principal) {
		return (principal != null ? principal.getName() : "Guest");
	}

	@ModelAttribute("currentUserEmail")
	public String currentUserEmail(Principal principal) {
		if (principal == null)
			return "";
		return userRepository.findByUsername(principal.getName()).map(User::getEmail).orElse("");
	}

	@ModelAttribute("currentUserRole")
	public String currentUserRole(org.springframework.security.core.Authentication auth) {
		if (auth == null)
			return "";
		for (var a : auth.getAuthorities()) {
			switch (a.getAuthority()) {
			case "ROLE_SUPERADMIN": return "Super Admin";
			case "ROLE_ADMIN": return "Admin";
			case "ROLE_MANAGER": return "Project Manager";
			case "ROLE_SOLUTIONS": return "Solutions Manager";
			case "ROLE_SUPERVISOR": return "Supervisor";
			case "ROLE_EMPLOYEE": return "Employee";
			default: break;
			}
		}
		return "";
	}

	/** Admins, Super Admins and Supervisors can issue new passwords to the people they look after. */
	@ModelAttribute("canResetPasswords")
	public boolean canResetPasswords(org.springframework.security.core.Authentication auth) {
		if (auth == null)
			return false;
		return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_SUPERADMIN")
				|| a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_SUPERVISOR"));
	}

	/** Which menu the sidebar shows: superadmin, admin, supervisor, pm, solutions, employee (or empty). */
	@ModelAttribute("currentRoleKey")
	public String currentRoleKey(org.springframework.security.core.Authentication auth) {
		if (auth == null)
			return "";
		java.util.Set<String> r = new java.util.HashSet<>();
		auth.getAuthorities().forEach(a -> r.add(a.getAuthority()));
		if (r.contains("ROLE_SUPERADMIN")) return "superadmin";
		if (r.contains("ROLE_ADMIN")) return "admin";
		if (r.contains("ROLE_SUPERVISOR")) return "supervisor";
		if (r.contains("ROLE_MANAGER")) return "pm";
		if (r.contains("ROLE_SOLUTIONS")) return "solutions";
		if (r.contains("ROLE_EMPLOYEE")) return "employee";
		return "";
	}

	@Autowired
	private ddd.wave.repo.SupervisorRepository supervisorRepository;

	/** The leave types offered on the entry form when "Leave Days" is picked. */
	@ModelAttribute("leaveTypes")
	public java.util.List<String> leaveTypes() {
		return ddd.wave.config.CompanyActivity.LEAVE_TYPES;
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.ApprovalService approvalService;

	private static boolean isAdmin(org.springframework.security.core.Authentication auth) {
		return auth != null && auth.getAuthorities().stream()
				.anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_SUPERADMIN"));
	}

	/** How many new projects, tasks and subtasks wait for this admin's approval. */
	@ModelAttribute("approvalCount")
	public Integer approvalCount(org.springframework.security.core.Authentication auth) {
		if (!isAdmin(auth)) return 0;
		try {
			return approvalService.pendingFor(auth.getName()).size();
		} catch (RuntimeException e) {
			return 0;
		}
	}

	/** Bell items from the server: approvals to give, decisions on what this person created. */
	@Autowired
	private ddd.wave.repo.UserNoticeRepository userNotices;

	/** Unread messages and QA scores, for the sidebar badge. */
	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.WorkRights workRights;

	/** Admins, project managers and office supervisors: create work (with approval) and assign people. */
	@ModelAttribute("canOrganise")
	public boolean canOrganise(org.springframework.security.core.Authentication auth) {
		if (auth == null || "anonymousUser".equals(auth.getName())) return false;
		try {
			return workRights.mayOrganise(auth);
		} catch (RuntimeException e) {
			return false;
		}
	}

	@ModelAttribute("myPendingRequests")
	public long myPendingRequests(org.springframework.security.core.Authentication auth) {
		if (auth == null || "anonymousUser".equals(auth.getName())) return 0;
		try {
			return approvalService.waitingFrom(auth.getName());
		} catch (RuntimeException e) {
			return 0;
		}
	}

	@ModelAttribute("inboxUnread")
	public long inboxUnread(org.springframework.security.core.Authentication auth) {
		if (auth == null || "anonymousUser".equals(auth.getName())) return 0;
		try {
			return userRepository.findByUsername(auth.getName())
					.map(u -> {
						userNotices.markDelivered(u.getId()); // they have WAVE open: what was sent to them is delivered
						return userNotices.countByUserIdAndReadAtIsNull(u.getId());
					}).orElse(0L);
		} catch (RuntimeException e) {
			return 0;
		}
	}

	@ModelAttribute("bellItemsJson")
	public String bellItems(org.springframework.security.core.Authentication auth) {
		if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) return "[]";
		try {
			var out = new java.util.ArrayList<java.util.Map<String, String>>();
			// Everyone: unread messages and QA scores from their supervisors.
			var me = userRepository.findByUsername(auth.getName()).orElse(null);
			if (me != null) {
				var fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm");
				for (var n : userNotices.findTop10ByUserIdAndReadAtIsNullOrderByCreatedAtDesc(me.getId())) {
					String t = n.getScore() == null ? "info" : n.getScore() >= 90 ? "success" : n.getScore() >= 75 ? "warning" : "error";
					out.add(java.util.Map.of("t", t, "href", "/inbox#c" + (n.getFromUserId() == null ? 0 : n.getFromUserId()), "m", n.getTitle(),
							"s", (n.getFromName() == null ? "" : "from " + n.getFromName() + " · ") + n.getCreatedAt().format(fmt)));
				}
			}
			// Decisions on one's own requests arrive as WAVE Messages (above).
			if (!isAdmin(auth)) return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(out).replace("</", "<\\/");
			for (var r : approvalService.pendingFor(auth.getName())) {
				out.add(java.util.Map.of("t", "warning", "href", "/approvals", "m", "Approve new " + r.getKindLabel().toLowerCase()
						+ ": " + r.getItemName(), "s", "by " + r.getRequestedByName()));
			}
			// Safe inside <script type="application/json">: no "</" can end the element.
			return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(out).replace("</", "<\\/");
		} catch (Exception e) {
			return "[]";
		}
	}

	/** Office supervisors get "Project Supervisors" in the sidebar. */
	@ModelAttribute("isOfficeSupervisor")
	public boolean isOfficeSupervisor(org.springframework.security.core.Authentication auth) {
		if (auth == null || auth.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_SUPERVISOR")))
			return false;
		ddd.wave.entity.Supervisor sup = supervisorRepository.findByUsername(auth.getName());
		return sup != null && sup.isOfficeSupervisor();
	}

	@ModelAttribute("currentUserName")
	public String currentUserName(Principal principal) {
		if (principal != null) {
			String username = principal.getName();
			Optional<User> userOp = userRepository.findByUsername(username);

			if (userOp.isPresent())
				return userOp.get().getFullName();
			return "Guest";

		}
		return "Guest";
	}
}