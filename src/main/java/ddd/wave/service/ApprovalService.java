package ddd.wave.service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.entity.ApprovalRequest;
import ddd.wave.entity.Project;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Task;
import ddd.wave.entity.User;
import ddd.wave.repo.ApprovalRequestRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.repo.UserRepository;
import ddd.wave.util.Office;
import ddd.wave.util.SubTaskStatus;

/**
 * New projects, tasks and subtasks wait for the location admin of their office before employees can use them.
 * Approvers of an office: the admins placed in it. When an office has none yet, the super admin. Items created by an
 * approver of their office (or by the super admin, or by any admin while the office has no location admin) go live at
 * once. While waiting, a project or subtask is closed and a task is hidden from employees.
 */
@Service
public class ApprovalService {

	public static final String PENDING = "PENDING", APPROVED = "APPROVED", DECLINED = "DECLINED", WITHDRAWN = "WITHDRAWN";

	@org.springframework.beans.factory.annotation.Autowired
	private org.springframework.jdbc.core.JdbcTemplate jdbc;

	@org.springframework.beans.factory.annotation.Autowired
	private org.springframework.transaction.support.TransactionTemplate tx;

	@org.springframework.beans.factory.annotation.Autowired
	private Inbox inbox;

	/** Tells the person who asked, in their WAVE Messages. */
	private void tellRequester(ApprovalRequest r, String title, String body) {
		users.findByUsername(r.getRequestedBy()).ifPresent(u -> inbox.system(u.getId(), title, body, "/approvals?show=all&focus=" + r.getId()));
	}

	/** As above, when the decision email has already gone out. */
	private void tellRequesterInWave(ApprovalRequest r, String title, String body) {
		users.findByUsername(r.getRequestedBy()).ifPresent(u -> inbox.systemNoEmail(u.getId(), title, body, "/approvals?show=all&focus=" + r.getId()));
	}

	private final ApprovalRequestRepository requests;
	private final UserRepository users;
	private final ProjectRepository projects;
	private final TaskRepository tasks;
	private final SubtaskRepository subtasks;
	private final MailService mail;
	private final ddd.wave.repo.ApprovalLinkRepository links;
	private final EmailTemplates templates;
	private final SecureRandom random = new SecureRandom();
	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.repo.ClientRepository clients;

	public ApprovalService(ApprovalRequestRepository requests, UserRepository users, ProjectRepository projects,
			TaskRepository tasks, SubtaskRepository subtasks, MailService mail, ddd.wave.repo.ApprovalLinkRepository links,
			EmailTemplates templates) {
		this.templates = templates;
		this.links = links;
		this.requests = requests;
		this.users = users;
		this.projects = projects;
		this.tasks = tasks;
		this.subtasks = subtasks;
		this.mail = mail;
	}

	private static String type(User u) {
		var d = u.getClass().getAnnotation(jakarta.persistence.DiscriminatorValue.class);
		return d != null ? d.value() : u.getClass().getSimpleName();
	}

	private static boolean live(User u) {
		return u.isActive() && !u.isArchived();
	}

	/** Admins placed in this office. */
	public List<User> locationAdmins(Office office) {
		if (office == null) return List.of();
		return users.findAll().stream().filter(u -> type(u).equals("Admin") && live(u) && u.getOffice() == office).toList();
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.repo.ApprovalRightRepository rights;

	/** Managers and supervisors an admin has let approve work of this office (one with no office covers them all). */
	public List<User> delegates(Office office) {
		var ids = rights.findAll().stream().filter(ddd.wave.entity.ApprovalRight::isWork).map(ddd.wave.entity.ApprovalRight::getUserId)
				.collect(java.util.stream.Collectors.toSet());
		return ids.isEmpty() ? List.of() : users.findAllById(ids).stream()
				.filter(u -> live(u) && (u.getOffice() == null || u.getOffice() == office)).toList();
	}

	/** Everyone asked about an item of this office: its admins and the people they delegated to. */
	private List<User> askable(List<User> admins, Office office) {
		var all = new java.util.LinkedHashMap<Long, User>();
		admins.forEach(u -> all.put((long) u.getId(), u));
		delegates(office).forEach(u -> all.put((long) u.getId(), u));
		return List.copyOf(all.values());
	}

	/** Who approves for this office: its location admins, else the super admin. */
	public List<User> approvers(Office office) {
		List<User> l = locationAdmins(office);
		if (!l.isEmpty()) return l;
		return users.findAll().stream().filter(u -> type(u).equals("SuperAdmin") && live(u)).toList();
	}

	/** May this person approve items of this office? */
	public boolean mayApprove(String username, Office office) {
		User u = users.findByUsername(username).orElse(null);
		if (u == null || !live(u)) return false;
		if (type(u).equals("SuperAdmin")) return true;
		if (delegates(office).stream().anyMatch(a -> a.getId() == u.getId())) return true;
		return type(u).equals("Admin") && approvers(office).stream().anyMatch(a -> a.getId() == u.getId());
	}

	/** Everyone who can be asked to approve: admins, managers and the people above them. */
	public List<User> eligibleApprovers() {
		var granted = rights.findAll().stream().filter(ddd.wave.entity.ApprovalRight::isWork).map(ddd.wave.entity.ApprovalRight::getUserId)
				.collect(java.util.stream.Collectors.toSet());
		return users.findAll().stream().filter(u -> (java.util.Set.of("Admin", "SuperAdmin", "ProjectManager", "SolutionsManager").contains(type(u))
				|| granted.contains((long) u.getId())) && live(u) && !u.getUsername().startsWith("DddDefault"))
				.sorted(java.util.Comparator.comparing(User::getFullName, String.CASE_INSENSITIVE_ORDER)).toList();
	}

	/** The person the creator chose, if they really can approve (and are not the creator). */
	private User chosen(Long approverId, User creator) {
		if (approverId == null || creator == null || approverId == creator.getId()) return null;
		return eligibleApprovers().stream().filter(u -> u.getId() == approverId).findFirst().orElse(null);
	}

	/** May this person decide this request? The person it was sent to, the super admin, else the office rule. */
	public boolean mayApprove(String username, ApprovalRequest r) {
		User u = users.findByUsername(username).orElse(null);
		if (u == null || !live(u)) return false;
		if (type(u).equals("SuperAdmin")) return true;
		if (r.getApproverId() != null) return r.getApproverId() == u.getId();
		if (!type(u).equals("Admin") && username.equals(r.getRequestedBy())) return false;
		return mayApprove(username, r.getOffice());
	}

	/** Goes live straight away when created by this person. */
	private boolean selfApproved(User creator, Office office) {
		String t = type(creator);
		if (t.equals("SuperAdmin")) return true;
		if (delegates(office).stream().anyMatch(d -> d.getId() == creator.getId())) return true;
		if (!t.equals("Admin")) return false;
		if (locationAdmins(office).isEmpty()) return true; // no location admin for this office yet: as before
		return creator.getOffice() == office;
	}

	public record Result(boolean pending, String message) {
	}

	public Result submitProject(Project p, String username) {
		return submitProject(p, username, null);
	}

	/** approverId: the admin the creator asked to approve it (null = the office's location admin). */
	public Result submitProject(Project p, String username, Long approverId) {
		return submit("PROJECT", p.getId(), p.getProjectName(), "Project " + label(p), p.getOffice(), username, approverId);
	}

	public Result submitTask(Task t, Project p, String username) {
		return submit("TASK", t.getId(), t.getTaskName(), "Task in project " + label(p), t.officeOr(p), username);
	}

	public Result submitSubtask(Subtask s, Task t, String username) {
		Project p = t.getProjects().stream().findFirst().orElse(null);
		return submit("SUBTASK", s.getId(), s.getSubtaskName(),
				"Subtask of task " + t.getTaskName() + (p == null ? "" : " in project " + label(p)),
				s.getOffice() != null ? s.getOffice() : t.officeOr(p), username);
	}

	public Result submitClient(ddd.wave.entity.Client c, Office office, String username) {
		return submit("CLIENT", c.getId(), c.getClientName(), "Client " + c.getClientCode(), office, username);
	}

	private static String label(Project p) {
		return p == null ? "" : ddd.wave.config.CompanyActivity.projectLabel(p);
	}

	@Transactional
	public Result submit(String kind, Long itemId, String name, String context, Office office, String username) {
		return submit(kind, itemId, name, context, office, username, null);
	}

	@Transactional
	public Result submit(String kind, Long itemId, String name, String context, Office officeIn, String username, Long approverId) {
		User creator = users.findByUsername(username).orElse(null);
		User pick = chosen(approverId, creator);
		// Nobody picked: it goes to the creator's own assigned office (admins keep the project's office).
		final Office office = creator != null && pick == null && !type(creator).equals("Admin") && !type(creator).equals("SuperAdmin")
				&& creator.getOffice() != null ? creator.getOffice() : officeIn;
		// Asking a named person always sends it to them, unless the creator is the super admin.
		if (creator == null || (pick == null ? selfApproved(creator, office) : type(creator).equals("SuperAdmin"))) {
			setState(kind, itemId, APPROVED);
			return new Result(false, null);
		}
		if (requests.findFirstByKindAndItemIdAndStatus(kind, itemId, PENDING).isPresent()) {
			return new Result(true, "It is still waiting for approval.");
		}
		ApprovalRequest r = new ApprovalRequest();
		r.setKind(kind);
		r.setItemId(itemId);
		r.setItemName(name == null ? "" : name.trim());
		r.setContext(context);
		r.setOffice(office);
		if (pick != null) r.setApproverId(pick.getId());
		r.setRequestedBy(creator.getUsername());
		r.setRequestedByName(creator.getFullName());
		r.setRequestedAt(LocalDateTime.now());
		r.setToken(HexFormat.of().formatHex(bytes()));
		requests.save(r);
		setState(kind, itemId, PENDING);

		List<User> to = pick != null ? List.of(pick) : askable(approvers(office), office);
		for (User a : to) {
			String tok = HexFormat.of().formatHex(bytes());
			links.save(new ddd.wave.entity.ApprovalLink(r.getId(), a.getId(), tok, LocalDateTime.now().plusDays(14)));
			java.util.Map<String, String> v = new java.util.LinkedHashMap<>();
			v.put("itemType", r.getKindLabel().toLowerCase());
			v.put("itemName", r.getItemName());
			v.put("requestedBy", creator.getFullName());
			v.put("where", context == null ? "" : context);
			v.put("office", office == null ? "" : office.name());
			String facts = MailService.facts(new String[][] { { "Type", r.getKindLabel() }, { "Name", r.getItemName() },
					{ "Where", context == null ? "-" : context }, { "Office", office == null ? "-" : office.name() },
					{ "Created by", creator.getFullName() } });
			var rendered = templates.render("approval-request", a.getFullName(), a.getEmail(), v, facts,
					mail.link("/approvals/act/" + tok + "?d=approve"),
					MailService.outlineButton(mail.link("/approvals/act/" + tok + "?d=decline"), "Decline", "#b91c1c")
							+ MailService.outlineButton(mail.link(reviewLink(r)), "Review in WAVE", "#304675"), null);
			mail.send(MailService.Outgoing.of(a.getEmail(), a.getFullName(), rendered, "approval-request"));
			askToReview(a, r, false);
		}
		// The person who asked sees where it went.
		String towho = to.isEmpty() ? "the admins" : to.stream().map(User::getFullName).reduce((x, y) -> x + ", " + y).orElse("");
		users.findByUsername(r.getRequestedBy()).ifPresent(u -> {
			var n = inbox.post(u.getId(), ddd.wave.entity.UserNotice.UPDATE, r.getKindLabel() + " " + r.getItemName() + " was sent for approval",
					"Your " + r.getKindLabel().toLowerCase() + " was sent to " + towho + " for approval. You will get a message here as soon as it is approved or declined.",
					null, null, null, false);
			n.setLink("/approvals?show=all&focus=" + r.getId());
			inbox.details(n, "Type", r.getKindLabel(), "Name", r.getItemName(), "Where", r.getContext(),
					"Office", office == null ? null : office.name(), "Waiting for", towho);
		});
		String who = to.isEmpty() ? "the location admin" : to.stream().map(User::getFullName).reduce((x, y) -> x + ", " + y).orElse("");
		return new Result(true, r.getKindLabel() + " " + r.getItemName() + " was created and is waiting for approval by "
				+ who + ". Employees will see it once it is approved.");
	}

	/** Where the approver lands to decide: the approvals table, at this request (after signing in if needed). */
	public static String reviewLink(ApprovalRequest r) {
		return "/approvals?focus=" + r.getId();
	}

	static final int ESCALATE_AFTER_HOURS = 24;

	/** A message in the approver's WAVE Messages with the facts and a button to the request. */
	private void askToReview(User a, ApprovalRequest r, boolean escalated) {
		askToReview(a, r, escalated, true);
	}

	/** emailed: the caller already sent this person an email about it. */
	private void askToReview(User a, ApprovalRequest r, boolean escalated, boolean emailed) {
		String waited = escalated ? " It has been waiting for more than " + ESCALATE_AFTER_HOURS + " hours." : "";
		var n = inbox.post(a.getId(), ddd.wave.entity.UserNotice.UPDATE,
				(escalated ? "Still waiting: " : "Approval needed: ") + r.getKindLabel().toLowerCase() + " " + r.getItemName(),
				r.getRequestedByName() + " created " + ("a".equals(r.getKindLabel().substring(0, 1).toLowerCase()) ? "an " : "a ")
						+ r.getKindLabel().toLowerCase() + " that needs your approval before employees can use it." + waited
						+ " Review it, then approve or decline.",
				null, null, null, emailed);
		n.setLink(reviewLink(r));
		inbox.details(n, "Type", r.getKindLabel(), "Name", r.getItemName(), "Where", r.getContext(),
				"Office", r.getOffice() == null ? null : r.getOffice().name(), "Requested by", r.getRequestedByName(),
				"Requested", r.getRequestedAt().format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")));
	}

	/**
	 * Up the chain: a request the office admins have not decided within a day goes to the super admin too (message and
	 * email), and the office admins get a reminder. Checked every hour.
	 */
	@org.springframework.scheduling.annotation.Scheduled(cron = "0 5 * * * *")
	public void escalate() {
		LocalDateTime cutoff = LocalDateTime.now().minusHours(ESCALATE_AFTER_HOURS);
		for (ApprovalRequest r : requests.findAll()) {
			if (!PENDING.equals(r.getStatus()) || r.getEscalatedAt() != null || r.getRequestedAt().isAfter(cutoff)) continue;
			List<User> office = r.getApproverId() != null ? users.findById(r.getApproverId()).filter(ApprovalService::live).map(List::of).orElse(List.of())
					: askable(locationAdmins(r.getOffice()), r.getOffice());
			List<User> supers = users.findAll().stream().filter(u -> type(u).equals("SuperAdmin") && live(u)
					&& office.stream().noneMatch(o -> o.getId() == u.getId())).toList();
			for (User a : office) askToReview(a, r, true, false); // a reminder by email too
			if (!office.isEmpty()) for (User s : supers) {
				askToReview(s, r, true);
				java.util.Map<String, String> v = new java.util.LinkedHashMap<>();
				v.put("itemType", r.getKindLabel().toLowerCase());
				v.put("itemName", r.getItemName());
				v.put("requestedBy", r.getRequestedByName());
				v.put("where", r.getContext() == null ? "" : r.getContext());
				v.put("office", r.getOffice() == null ? "" : r.getOffice().name());
				String facts = MailService.facts(new String[][] { { "Type", r.getKindLabel() }, { "Name", r.getItemName() },
						{ "Where", r.getContext() == null ? "-" : r.getContext() }, { "Office", r.getOffice() == null ? "-" : r.getOffice().name() },
						{ "Created by", r.getRequestedByName() }, { "Waiting since", r.getRequestedAt().format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")) } });
				var rendered = templates.render("approval-request", s.getFullName(), s.getEmail(), v, facts, mail.link(reviewLink(r)), null, null);
				mail.send(MailService.Outgoing.of(s.getEmail(), s.getFullName(), rendered, "approval-escalated"));
			}
			r.setEscalatedAt(LocalDateTime.now());
			requests.save(r);
		}
	}

	private byte[] bytes() {
		byte[] b = new byte[24];
		random.nextBytes(b);
		return b;
	}

	/** Puts the item in the given state (and hides or shows it). */
	@Transactional
	public void setState(String kind, Long id, String state) {
		boolean on = APPROVED.equals(state);
		switch (kind) {
		case "PROJECT" -> projects.findById(id).ifPresent(p -> {
			p.setApproval(state);
			if (!on) p.setSubTaskStatus(SubTaskStatus.CLOSED);
			else if (p.getSubTaskStatus() == SubTaskStatus.CLOSED && hadRequest("PROJECT", id)) p.setSubTaskStatus(SubTaskStatus.OPEN);
			if (DECLINED.equals(state) || WITHDRAWN.equals(state)) p.setArchived(true);
			projects.save(p);
		});
		case "TASK" -> tasks.findById(id).ifPresent(t -> {
			t.setApproval(state);
			tasks.save(t);
		});
		case "CLIENT" -> clients.findById(id).ifPresent(c -> {
			c.setApproval(state);
			if (DECLINED.equals(state) || WITHDRAWN.equals(state)) c.setArchived(true);
			clients.save(c);
		});
		case "SUBTASK" -> subtasks.findById(id).ifPresent(s -> {
			s.setApproval(state);
			if (!on) s.setSubTaskStatus(SubTaskStatus.CLOSED);
			else if (s.getSubTaskStatus() == SubTaskStatus.CLOSED && hadRequest("SUBTASK", id)) s.setSubTaskStatus(SubTaskStatus.OPEN);
			subtasks.save(s);
		});
		default -> {
		}
		}
	}

	private boolean hadRequest(String kind, Long id) {
		return requests.findFirstByKindAndItemIdAndStatus(kind, id, PENDING).isPresent();
	}

	public record Link(ApprovalRequest request, User approver, boolean expired) {
	}

	/** The request and approver behind an email link, if the link is real. */
	public Optional<Link> byLink(String token) {
		if (token == null || token.length() < 40) return Optional.empty();
		return links.findByToken(token).flatMap(l -> requests.findById(l.getRequestId()).flatMap(r -> users.findById(l.getUserId())
				.map(u -> new Link(r, u, l.getExpiresAt().isBefore(LocalDateTime.now())))));
	}

	public Optional<ApprovalRequest> find(Long id) {
		return requests.findById(id);
	}

	public List<ApprovalRequest> recent() {
		return requests.findTop200ByOrderByRequestedAtDesc();
	}

	/** Decisions on this person's requests they have not looked at yet. */
	public List<ApprovalRequest> unseenDecisions(String username) {
		return requests.findByRequestedByAndRequesterSeenFalseAndStatusNot(username, PENDING);
	}

	@Transactional
	public void markSeen(String username) {
		var l = unseenDecisions(username);
		l.forEach(r -> r.setRequesterSeen(true));
		requests.saveAll(l);
	}

	/** Records the decision, shows or hides the item and tells the requester. */
	@Transactional
	public String decide(ApprovalRequest r, boolean approve, String reason, User by) {
		if (!PENDING.equals(r.getStatus())) {
			return "This was already " + r.getStatus().toLowerCase() + " by " + r.getDecidedByName() + ".";
		}
		setState(r.getKind(), r.getItemId(), approve ? APPROVED : DECLINED); // reads the still-pending request first
		r.setStatus(approve ? APPROVED : DECLINED);
		r.setDecidedBy(by.getUsername());
		r.setDecidedByName(by.getFullName());
		r.setDecidedAt(LocalDateTime.now());
		r.setReason(reason == null || reason.isBlank() ? null : reason.trim());
		requests.save(r);
		users.findByUsername(r.getRequestedBy()).ifPresent(u -> {
			java.util.Map<String, String> v = new java.util.LinkedHashMap<>();
			v.put("itemType", r.getKindLabel().toLowerCase());
			v.put("itemName", r.getItemName());
			v.put("decision", approve ? "approved" : "declined");
			v.put("decidedBy", by.getFullName());
			v.put("nextStep", approve ? "Employees can now see it and start using it."
					: "It will stay hidden from employees. If you have any questions about this decision, please speak to " + by.getFullName() + ".");
			String facts = r.getReason() == null ? null : MailService.facts(new String[][] { { "Reason given", r.getReason() } });
			var rendered = templates.render("approval-decided", u.getFullName(), u.getEmail(), v, facts, mail.link("/approvals"), null, null);
			mail.send(MailService.Outgoing.of(u.getEmail(), u.getFullName(), rendered, "approval-decided"));
		});
		tellRequesterInWave(r, r.getKindLabel() + " " + r.getItemName() + (approve ? " was approved" : " was declined"),
				by.getFullName() + (approve ? " approved " : " declined ") + "your " + r.getKindLabel().toLowerCase() + " " + r.getItemName()
						+ (r.getContext() == null ? "" : " (" + r.getContext() + ")") + "."
						+ (approve ? " Employees can now see it and start using it." : "")
						+ (r.getReason() != null ? "\n\nReason: " + r.getReason() : "")
						+ (approve ? "" : "\n\nIf this was a mistake, ask an admin to restore it."));
		return r.getKindLabel() + " " + r.getItemName() + (approve ? " is approved. Employees can use it now."
				: " was declined. " + r.getRequestedByName() + " has been told.");
	}

	/** How many of this person's own requests still wait for an admin. */
	public long waitingFrom(String username) {
		return requests.countByRequestedByAndStatus(username, PENDING);
	}

	/** The requester takes back a request made by mistake: the item stays hidden and is deleted after 30 days. */
	@Transactional
	public String withdraw(ApprovalRequest r, String username) {
		if (!r.getRequestedBy().equals(username)) return "Only the person who made a request can withdraw it.";
		if (!PENDING.equals(r.getStatus())) return "Only requests that still wait for approval can be withdrawn.";
		setState(r.getKind(), r.getItemId(), WITHDRAWN);
		r.setStatus(WITHDRAWN);
		r.setWithdrawnAt(LocalDateTime.now());
		r.setRequesterSeen(true);
		requests.save(r);
		jdbc.update("delete from approval_link where request_id = ?", r.getId());
		return r.getKindLabel() + " " + r.getItemName() + " was withdrawn. It is deleted on "
				+ r.getDeletesAt().format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy")) + " unless an admin restores it.";
	}

	/** An admin brings back a withdrawn or declined request: it waits for approval again. */
	@Transactional
	public String restore(ApprovalRequest r, User by) {
		if (!WITHDRAWN.equals(r.getStatus()) && !DECLINED.equals(r.getStatus())) return "Only withdrawn or declined requests can be restored.";
		r.setStatus(PENDING);
		r.setWithdrawnAt(null);
		r.setDecidedAt(null);
		r.setDecidedBy(null);
		r.setDecidedByName(null);
		r.setReason(null);
		requests.save(r);
		setState(r.getKind(), r.getItemId(), PENDING);
		switch (r.getKind()) {
		case "PROJECT" -> projects.findById(r.getItemId()).ifPresent(p -> { p.setArchived(false); projects.save(p); });
		case "CLIENT" -> clients.findById(r.getItemId()).ifPresent(c -> { c.setArchived(false); clients.save(c); });
		default -> { }
		}
		tellRequester(r, r.getKindLabel() + " " + r.getItemName() + " was restored", by.getFullName() + " restored your "
				+ r.getKindLabel().toLowerCase() + " " + r.getItemName() + ". It waits for approval again.");
		return r.getKindLabel() + " " + r.getItemName() + " was restored by " + by.getFullName() + " and waits for approval again.";
	}

	/** An admin removes a withdrawn or declined request for good, with its item when nothing depends on it. */
	public String deleteForGood(ApprovalRequest r, User by) {
		if (!WITHDRAWN.equals(r.getStatus()) && !DECLINED.equals(r.getStatus()))
			return "Only withdrawn or declined requests can be deleted. Decline it first.";
		try {
			tx.executeWithoutResult(st -> {
				deleteItem(r.getKind(), r.getItemId());
				jdbc.update("delete from approval_link where request_id = ?", r.getId());
				jdbc.update("delete from approval_request where id = ?", r.getId());
			});
		} catch (RuntimeException e) {
			String why = switch (String.valueOf(e.getMessage())) {
			case "has work" -> "work has already been recorded on it";
			case "has subtasks" -> "it still has subtasks: delete those first";
			case "has tasks" -> "it still has tasks: delete those first";
			case "has projects" -> "it still has projects: delete those first";
			default -> "other records still use it";
			};
			return r.getKindLabel() + " " + r.getItemName() + " was not deleted because " + why + ". It stays archived and hidden.";
		}
		tellRequester(r, r.getKindLabel() + " " + r.getItemName() + " was deleted", by.getFullName() + " permanently deleted your "
				+ r.getKindLabel().toLowerCase() + " request " + r.getItemName() + ".");
		return r.getKindLabel() + " " + r.getItemName() + " was deleted permanently.";
	}

	/** Every night: withdrawn requests older than 30 days go, with their item when nothing else depends on it. */
	@org.springframework.scheduling.annotation.Scheduled(cron = "0 30 2 * * *")
	public void purgeWithdrawn() {
		LocalDateTime cut = LocalDateTime.now().minusDays(ApprovalRequest.KEEP_DAYS);
		for (ApprovalRequest r : requests.findAll()) {
			if (!WITHDRAWN.equals(r.getStatus()) || r.getWithdrawnAt() == null || r.getWithdrawnAt().isAfter(cut)) continue;
			try {
				tx.executeWithoutResult(st -> {
					deleteItem(r.getKind(), r.getItemId());
					jdbc.update("delete from approval_link where request_id = ?", r.getId());
					jdbc.update("delete from approval_request where id = ?", r.getId());
				});
			} catch (RuntimeException e) {
				// Something still uses the item (work logged, children): it stays archived and hidden.
			}
		}
	}

	private void deleteItem(String kind, Long id) {
		switch (kind) {
		case "SUBTASK" -> {
			if (count("select count(*) from productivity where subtask_id = ?", id) > 0) throw new IllegalStateException("has work");
			for (String t : List.of("task_subtask", "supervisor_subtask", "subtask_employee", "live_session", "leave_period", "report_jobs"))
				jdbc.update("delete from " + t + " where subtask_id = ?", id);
			jdbc.update("delete from subtask where id = ?", id);
		}
		case "TASK" -> {
			if (count("select count(*) from task_subtask where task_id = ?", id) > 0) throw new IllegalStateException("has subtasks");
			for (String t : List.of("task_project", "project_manager_task", "live_session")) jdbc.update("delete from " + t + " where task_id = ?", id);
			jdbc.update("delete from task where id = ?", id);
		}
		case "PROJECT" -> {
			if (count("select count(*) from task_project where project_id = ?", id) > 0) throw new IllegalStateException("has tasks");
			jdbc.update("delete from live_session where project_id = ?", id);
			jdbc.update("delete from project where id = ?", id);
		}
		case "CLIENT" -> {
			if (count("select count(*) from project where client_id = ?", id) > 0) throw new IllegalStateException("has projects");
			jdbc.update("delete from client where id = ?", id);
		}
		default -> { }
		}
	}

	private int count(String sql, Long id) {
		Integer n = jdbc.queryForObject(sql, Integer.class, id);
		return n == null ? 0 : n;
	}

	public List<ApprovalRequest> pendingFor(String username) {
		return requests.findByStatusOrderByRequestedAtDesc(PENDING).stream().filter(r -> mayApprove(username, r)).toList();
	}
}
