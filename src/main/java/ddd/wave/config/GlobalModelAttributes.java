package ddd.wave.config;

import java.security.Principal;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import ddd.wave.entity.User;
import ddd.wave.repo.UserRepository;

@ControllerAdvice
public class GlobalModelAttributes {

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private org.springframework.cache.CacheManager caches;

	/**
	 * The menu counts and the bell are asked for by every page, so each person's are kept for up to a minute (and
	 * forgotten as soon as anyone changes something). Display only: nothing is allowed or refused from these.
	 */
	private <T> T cached(String what, org.springframework.security.core.Authentication auth, java.util.function.Supplier<T> load) {
		if (auth == null || "anonymousUser".equals(auth.getName())) return load.get();
		return caches.getCache("badges").get(what + ":" + auth.getName() + ":" + isAdmin(auth), load::get);
	}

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

	@Autowired
	private ddd.wave.service.CachedLookups lookups;

	@ModelAttribute("archivedCount")
	public long archivedCount(Principal principal) {
		return principal == null ? 0 : lookups.archivedCount();
	}

	/** Path patterns switched off for this user, so the page can hide links the server would refuse. */
	@ModelAttribute("deniedPaths")
	public String deniedPaths(Principal principal) {
		return principal == null ? "" : lookups.header(principal.getName()).deniedPaths();
	}

	@ModelAttribute("currentUser")
	public String currentUser(Principal principal) {
		return (principal != null ? principal.getName() : "Guest");
	}

	@ModelAttribute("currentUserEmail")
	public String currentUserEmail(Principal principal) {
		return principal == null ? "" : lookups.header(principal.getName()).email();
	}

	@ModelAttribute("currentUserRole")
	public String currentUserRole(org.springframework.security.core.Authentication auth) {
		if (auth == null)
			return "";
		if (auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_SOLUTIONS"))) return "Solutions Manager";
		for (var a : auth.getAuthorities()) {
			switch (a.getAuthority()) {
			case "ROLE_SUPERADMIN": return "Super Admin";
			case "ROLE_ADMIN": return "Admin";
			case "ROLE_MANAGER": return "Project Manager";
			case "ROLE_SOLUTIONS": return "Solutions Manager";
			case "ROLE_SUPERVISOR": return "Supervisor";
			case "ROLE_EMPLOYEE": return "Associate";
			case "ROLE_DIRECTOR": return "Office Director";
			case "ROLE_HR": return "HR Team";
			case "ROLE_CLIENT": return "Client";
			default: break;
			}
		}
		return "";
	}

	/** Admins, Super Admins and Supervisors can issue new passwords to the people they look after. */
	/** May add and change Admin accounts. */
	@ModelAttribute("managesAdmins")
	public boolean managesAdmins(org.springframework.security.core.Authentication auth) {
		return auth != null && auth.getAuthorities().stream()
				.anyMatch(a -> a.getAuthority().equals("ROLE_SUPERADMIN") || a.getAuthority().equals("ROLE_SOLUTIONS"));
	}

	/** Has the target-setting pages of their own on top of an Admin's. */
	@ModelAttribute("isSolutions")
	public boolean isSolutions(org.springframework.security.core.Authentication auth) {
		return auth != null && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_SOLUTIONS"));
	}

	@ModelAttribute("canResetPasswords")
	public boolean canResetPasswords(org.springframework.security.core.Authentication auth) {
		if (auth == null)
			return false;
		return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_SUPERADMIN")
				|| a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_SUPERVISOR")
				|| a.getAuthority().equals("ROLE_MANAGER"));
	}

	/** Which menu the sidebar shows: superadmin, admin, supervisor, pm, solutions, employee (or empty). */
	@Autowired
	private ddd.wave.service.TeamEntryAccess teamEntryAccess;

	/** Not cached: a lent page must disappear as soon as it expires. */
	@ModelAttribute("mayTeamEntry")
	public boolean mayTeamEntry(org.springframework.security.core.Authentication auth) {
		return teamEntryAccess.may(auth);
	}

	@ModelAttribute("currentRoleKey")
	public String currentRoleKey(org.springframework.security.core.Authentication auth) {
		if (auth == null)
			return "";
		java.util.Set<String> r = new java.util.HashSet<>();
		auth.getAuthorities().forEach(a -> r.add(a.getAuthority()));
		if (r.contains("ROLE_SUPERADMIN")) return "superadmin";
		if (r.contains("ROLE_ADMIN")) return "admin";
		if (r.contains("ROLE_DIRECTOR")) return "director";
		if (r.contains("ROLE_SUPERVISOR")) return "supervisor";
		if (r.contains("ROLE_MANAGER")) return "pm";
		if (r.contains("ROLE_SOLUTIONS")) return "solutions";
		if (r.contains("ROLE_EMPLOYEE")) return "employee";
		if (r.contains("ROLE_HR")) return "hr";
		if (r.contains("ROLE_CLIENT")) return "client";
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
		return this.<Integer>cached("approvalCount", auth, () -> approvalCountNow(auth));
	}

	private Integer approvalCountNow(org.springframework.security.core.Authentication auth) {
		if (auth == null || "anonymousUser".equals(auth.getName())) return 0;
		try {
			return approvalService.pendingFor(auth.getName()).size();
		} catch (RuntimeException e) {
			return 0;
		}
	}

	/** The newest request that needs doing, for the reminder card (JSON, or empty). */
	@ModelAttribute("latestRequestJson")
	public String latestRequest(org.springframework.security.core.Authentication auth) {
		return this.<String>cached("latestRequest", auth, () -> latestRequestNow(auth));
	}

	private String latestRequestNow(org.springframework.security.core.Authentication auth) {
		if (auth == null || "anonymousUser".equals(auth.getName())) return "";
		try {
			var found = new java.util.ArrayList<Latest>();
			var fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm");
			for (var r : approvalService.pendingFor(auth.getName())) {
				found.add(new Latest(r.getRequestedAt(), "New " + r.getKindLabel().toLowerCase() + " needs your approval",
						r.getItemName(), "by " + r.getRequestedByName() + " · " + r.getRequestedAt().format(fmt), "/approvals?focus=" + r.getId(), "Review"));
				break; // newest first
			}
			var me = userRepository.findByUsername(auth.getName()).orElse(null);
			for (var r : backfillRequests.findByStatusOrderByRequestedAtAsc(ddd.wave.entity.BackfillRequest.PENDING)) {
				if (me != null && me.getId() == r.getEmployeeId()) continue;
				if (!backfillService.mayDecide(auth.getName(), isAdmin(auth), r)) continue;
				String who = userRepository.findById(r.getEmployeeId()).map(u -> u.getFullName()).orElse("an employee");
				found.add(new Latest(r.getRequestedAt(), (ddd.wave.entity.BackfillRequest.LEAVE.equals(r.getKind()) ? "Leave" : "Work")
						+ " backfill needs your decision", who + ", for " + r.getForDate().format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy")),
						"Sent " + r.getRequestedAt().format(fmt), "/backfill", "Review"));
			}
			// Nothing to decide: the person's own newest request that nobody has acted on.
			if (found.isEmpty()) {
				approvalService.recent().stream()
						.filter(r -> auth.getName().equals(r.getRequestedBy()) && ddd.wave.service.ApprovalService.PENDING.equals(r.getStatus()))
						.max(java.util.Comparator.comparing(ddd.wave.entity.ApprovalRequest::getRequestedAt))
						.ifPresent(r -> found.add(new Latest(r.getRequestedAt(), "Your " + r.getKindLabel().toLowerCase() + " is not approved yet",
								r.getItemName(), "Sent " + r.getRequestedAt().format(fmt), "/approvals?focus=" + r.getId(), "View")));
			}
			var newest = found.stream().max(java.util.Comparator.comparing(Latest::at)).orElse(null);
			if (newest == null) return "";
			return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(java.util.Map.of("at", newest.at().toString(),
					"own", newest.title().startsWith("Your ") ? "1" : "", "title", newest.title(), "item", String.valueOf(newest.item()), "meta", newest.meta(), "href", newest.href(), "action", newest.action()));
		} catch (Exception e) {
			return "";
		}
	}

	private record Latest(java.time.LocalDateTime at, String title, String item, String meta, String href, String action) {
	}

	@Autowired
	private ddd.wave.repo.BackfillRequestRepository backfillRequests;
	@Autowired
	private ddd.wave.service.BackfillService backfillService;

	/** Backfill requests waiting for this person's decision, for the menu badge. */
	@ModelAttribute("backfillCount")
	public long backfillCount(org.springframework.security.core.Authentication auth) {
		return this.<Long>cached("backfillCount", auth, () -> backfillCountNow(auth));
	}

	private long backfillCountNow(org.springframework.security.core.Authentication auth) {
		if (auth == null || "anonymousUser".equals(auth.getName())) return 0;
		try {
			var pending = backfillRequests.findByStatusOrderByRequestedAtAsc(ddd.wave.entity.BackfillRequest.PENDING);
			if (pending.isEmpty()) return 0;
			Long me = userRepository.findByUsername(auth.getName()).map(u -> u.getId()).orElse(null);
			return pending.stream().filter(r -> me == null || !me.equals(r.getEmployeeId()))
					.filter(r -> backfillService.mayDecide(auth.getName(), isAdmin(auth), r)).count();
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
		return this.<Long>cached("myPendingRequests", auth, () -> myPendingRequestsNow(auth));
	}

	private long myPendingRequestsNow(org.springframework.security.core.Authentication auth) {
		if (auth == null || "anonymousUser".equals(auth.getName())) return 0;
		try {
			return approvalService.waitingFrom(auth.getName());
		} catch (RuntimeException e) {
			return 0;
		}
	}

	@ModelAttribute("inboxUnread")
	public long inboxUnread(org.springframework.security.core.Authentication auth) {
		return this.<Long>cached("inboxUnread", auth, () -> inboxUnreadNow(auth));
	}

	private long inboxUnreadNow(org.springframework.security.core.Authentication auth) {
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
		return this.<String>cached("bellItems", auth, () -> bellItemsNow(auth));
	}

	private String bellItemsNow(org.springframework.security.core.Authentication auth) {
		if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) return "[]";
		try {
			var out = new java.util.ArrayList<java.util.Map<String, String>>();
			// Everyone: unread messages and QA scores from their supervisors.
			var me = userRepository.findByUsername(auth.getName()).orElse(null);
			Long meId = me == null ? null : me.getId();
			boolean admin = isAdmin(auth);
			if (me != null) {
				var fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm");
				for (var n : userNotices.findTop10ByUserIdAndReadAtIsNullOrderByCreatedAtDesc(me.getId())) {
					String t = n.getScore() == null ? "info" : n.getScore() >= 90 ? "success" : n.getScore() >= 75 ? "warning" : "error";
					out.add(java.util.Map.of("t", t, "href", "/inbox#c" + (n.getFromUserId() == null ? 0 : n.getFromUserId()), "m", n.getTitle(),
							"s", (n.getFromName() == null ? "" : "from " + n.getFromName() + " · ") + n.getCreatedAt().format(fmt)));
				}
			}
			// Backfill requests waiting for this person's decision.
			try {
				for (var r : backfillRequests.findByStatusOrderByRequestedAtAsc(ddd.wave.entity.BackfillRequest.PENDING)) {
					if (meId != null && meId.equals(r.getEmployeeId())) continue;
					if (backfillService.mayDecide(auth.getName(), admin, r)) {
						String kind = ddd.wave.entity.BackfillRequest.LEAVE.equals(r.getKind()) ? "leave" : "work";
						out.add(java.util.Map.of("t", "warning", "href", "/backfill", "m",
								"Backfill request to review (" + kind + ", " + r.getForDate() + ")",
								"s", "Needs your decision"));
					}
				}
			} catch (RuntimeException ignored) {
				// keep other bell items
			}
			// Decisions on one's own requests arrive as WAVE Messages (above).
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
		return principal == null ? "Guest" : lookups.header(principal.getName()).fullName();
	}
}
