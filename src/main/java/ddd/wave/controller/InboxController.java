package ddd.wave.controller;

import java.security.Principal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import ddd.wave.entity.User;
import ddd.wave.entity.UserNotice;
import ddd.wave.repo.UserNoticeRepository;
import ddd.wave.repo.UserRepository;
import ddd.wave.service.Inbox;

/**
 * Messages for staff, laid out as chats: one conversation per person, plus WAVE's own updates. Opening a conversation
 * marks it read.
 */
@Controller
public class InboxController {

	private final UserNoticeRepository notices;
	private final UserRepository users;
	private final Inbox inbox;
	private final JdbcTemplate jdbc;

	public InboxController(UserNoticeRepository notices, UserRepository users, Inbox inbox, JdbcTemplate jdbc) {
		this.notices = notices;
		this.users = users;
		this.inbox = inbox;
		this.jdbc = jdbc;
	}

	/** "Today", "Yesterday", the weekday this week, else the date. */
	static String day(LocalDateTime at) {
		var d = at.toLocalDate();
		var today = java.time.LocalDate.now();
		if (d.equals(today)) return "Today";
		if (d.equals(today.minusDays(1))) return "Yesterday";
		if (d.isAfter(today.minusDays(7))) return d.format(DateTimeFormatter.ofPattern("EEEE"));
		return d.format(DateTimeFormatter.ofPattern(d.getYear() == today.getYear() ? "d MMMM" : "d MMMM yyyy"));
	}

	/** The time for today, else a short date. */
	static String when(LocalDateTime at) {
		return at.toLocalDate().equals(java.time.LocalDate.now()) ? at.format(DateTimeFormatter.ofPattern("HH:mm"))
				: at.format(DateTimeFormatter.ofPattern("d MMM"));
	}

	public static String initials(String name) {
		if (name == null || name.isBlank()) return "?";
		String[] p = name.trim().split("\\s+");
		return (p[0].substring(0, 1) + (p.length > 1 ? p[p.length - 1].substring(0, 1) : "")).toUpperCase();
	}

	/** One conversation in the list: with a person, or (id 0) WAVE's own updates. */
	public record Conversation(long id, String name, String initials, String role, String preview, boolean lastMine, String when,
			int unread, boolean online, String seen) {
	}

	public record Contact(long id, String label, String group) {
		public String getName() { return label.contains(" · ") ? label.substring(0, label.indexOf(" · ")) : label; }
		public String getUsername() { return label.contains(" · ") ? label.substring(label.indexOf(" · ") + 3) : ""; }
		public String getInitials() { return initials(getName()); }
	}

	@GetMapping("/inbox")
	@Transactional(readOnly = true)
	public String inbox(Principal principal, Model model) {
		User me = users.findByUsername(principal.getName()).orElse(null);
		if (me == null) return "redirect:/dashboard";
		List<Conversation> list = conversations(me);
		model.addAttribute("conversations", list);
		model.addAttribute("unread", list.stream().mapToInt(Conversation::unread).sum());
		model.addAttribute("canStart", mayStart(me)); // employees answer; they do not start conversations
		model.addAttribute("meName", me.getFullName().trim());
		model.addAttribute("meInitials", initials(me.getFullName()));
		return "inbox";
	}

	/** Everyone this person has written with, newest first. */
	List<Conversation> conversations(User me) {
		Map<Long, List<UserNotice>> byOther = new LinkedHashMap<>();
		for (UserNotice n : notices.involving(me.getId(), org.springframework.data.domain.PageRequest.of(0, 1500))) {
			boolean mine = Long.valueOf(me.getId()).equals(n.getFromUserId());
			Long other = mine ? n.getUserId() : n.getFromUserId();
			byOther.computeIfAbsent(other == null ? 0L : other, k -> new ArrayList<>()).add(n);
		}
		Map<Long, User> people = new java.util.HashMap<>();
		users.findAllById(byOther.keySet().stream().filter(k -> k != 0).toList()).forEach(u -> people.put(u.getId(), u));
		List<Conversation> list = new ArrayList<>();
		byOther.forEach((other, rows) -> {
			UserNotice last = rows.get(0);
			boolean lastMine = Long.valueOf(me.getId()).equals(last.getFromUserId());
			int unread = (int) rows.stream().filter(r -> r.getUserId().equals(me.getId()) && r.isUnread()).count();
			String preview = last.isQa() || UserNotice.SCORE.equals(last.getKind()) || last.getBody() == null || last.getBody().isBlank() ? last.getTitle() : last.getBody();
			if (other == 0) {
				list.add(new Conversation(0, "WAVE updates", "", "Automatic", last.getTitle(), false, when(last.getCreatedAt()), unread, false, null));
				return;
			}
			User u = people.get(other);
			String name = u != null ? u.getFullName().trim() : (lastMine ? "Someone" : last.getFromName());
			list.add(new Conversation(other, name, initials(name), u != null ? roleName(u) : "", preview, lastMine, when(last.getCreatedAt()), unread,
					live.isOnline(other), seen(other)));
		});
		return list;
	}

	/** The conversation list again, for the page to refresh itself. */
	@GetMapping("/inbox/list")
	@ResponseBody
	@Transactional
	public ResponseEntity<Map<String, Object>> list(Principal principal) {
		User me = users.findByUsername(principal.getName()).orElse(null);
		if (me == null) return ResponseEntity.status(404).build();
		notices.markDelivered(me.getId());
		var list = conversations(me);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("conversations", list);
		res.put("unread", list.stream().mapToInt(Conversation::unread).sum());
		return ResponseEntity.ok(res);
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.LiveHub live;

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.config.GlobalModelAttributes globals;

	/** The live connection every open staff page keeps (new messages, typing, delivered, seen). */
	@GetMapping(path = "/live", produces = org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE)
	public ResponseEntity<org.springframework.web.servlet.mvc.method.annotation.SseEmitter> live(Principal principal) {
		User me = principal == null ? null : users.findByUsername(principal.getName()).orElse(null);
		if (me == null) return ResponseEntity.noContent().build();
		// Online now: what was waiting for them is delivered; tell the people who wrote it.
		var senders = jdbc.queryForList("select distinct from_user_id from user_notice where user_id = ? and delivered_at is null and from_user_id is not null",
				Long.class, me.getId());
		if (!senders.isEmpty()) {
			notices.markDelivered(me.getId());
			senders.forEach(s -> live.push(s, "status", Map.of("with", me.getId())));
		}
		return ResponseEntity.ok().header("X-Accel-Buffering", "no").header("Cache-Control", "no-cache").body(live.connect(me.getId()));
	}

	/** The bell's items and the unread count, for a page to refresh them without reloading. */
	@GetMapping("/bell")
	@ResponseBody
	public Map<String, Object> bell(org.springframework.security.core.Authentication auth) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("items", globals.bellItems(auth));
		m.put("unread", globals.inboxUnread(auth));
		return m;
	}

	/** Who is typing to whom: "from>to" and when they last pressed a key. Kept in memory only. */
	private final Map<String, Long> typing = new java.util.concurrent.ConcurrentHashMap<>();

	@PostMapping("/inbox/c/{other}/typing")
	@ResponseBody
	public Map<String, Object> typing(@PathVariable long other, Principal principal) {
		users.findByUsername(principal.getName()).ifPresent(me -> {
			typing.put(me.getId() + ">" + other, System.currentTimeMillis());
			live.push(other, "typing", Map.of("from", me.getId()));
		});
		return Map.of("ok", true);
	}

	private boolean isTyping(long from, long to) {
		Long t = typing.get(from + ">" + to);
		return t != null && System.currentTimeMillis() - t < 6000;
	}

	private static String roleName(User u) {
		return switch (type(u)) {
			case "Admin" -> "Admin";
			case "SuperAdmin" -> "Super admin";
			case "Supervisor" -> "Supervisor";
			case "ProjectManager" -> "Project manager";
			case "SolutionsManager" -> "Solutions manager";
			default -> "Employee";
		};
	}

	/** One bubble in a conversation. */
	public record Bubble(Long id, boolean mine, String body, String time, String day, String title, String kind, Integer score,
			String tone, List<String[]> details, String link, String status, String statusAt, String subtask) {
	}

	/** A conversation, oldest first; opening it marks what was sent to me as read. */
	@GetMapping("/inbox/c/{other}")
	@ResponseBody
	@Transactional
	public ResponseEntity<Map<String, Object>> conversation(@PathVariable long other, Principal principal) {
		User me = users.findByUsername(principal.getName()).orElse(null);
		if (me == null) return ResponseEntity.status(404).build();
		List<UserNotice> rows = other == 0 ? notices.updatesFor(me.getId()) : notices.between(me.getId(), other);
		DateTimeFormatter hm = DateTimeFormatter.ofPattern("HH:mm");
		List<Bubble> out = new ArrayList<>();
		LocalDateTime now = LocalDateTime.now();
		java.util.Set<Long> tellSeen = new java.util.HashSet<>();
		for (UserNotice n : rows) {
			boolean mine = Long.valueOf(me.getId()).equals(n.getFromUserId());
			// A message that opened a topic keeps its subject; a plain chat line does not repeat it.
			String title = n.isQa() || n.isUpdate() || (n.getThreadId() == null && !n.getTitle().startsWith("Message from")) ? n.getTitle() : null;
			// My lines: sent, delivered (reached their WAVE), seen (they opened this conversation).
			String status = !mine ? null : n.getReadAt() != null ? "seen" : n.getDeliveredAt() != null ? "delivered" : "sent";
			LocalDateTime sAt = !mine ? null : n.getReadAt() != null ? n.getReadAt() : n.getDeliveredAt();
			out.add(new Bubble(n.getId(), mine, n.getBody(), n.getCreatedAt().format(hm), day(n.getCreatedAt()), title, n.getKind(),
					n.getScore(), n.getScoreTone(), n.getDetailRows(), n.getLink(), status,
					sAt == null ? null : sAt.format(DateTimeFormatter.ofPattern(sAt.toLocalDate().equals(now.toLocalDate()) ? "HH:mm" : "d MMM, HH:mm")),
					n.getSubtaskName()));
			if (!mine && n.getUserId().equals(me.getId()) && n.getReadAt() == null) {
				n.setReadAt(now);
				if (n.getDeliveredAt() == null) n.setDeliveredAt(now);
				notices.save(n);
				if (n.getFromUserId() != null) tellSeen.add(n.getFromUserId());
			}
		}
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("messages", out);
		res.put("typing", other != 0 && isTyping(other, me.getId()));
		tellSeen.forEach(s -> live.push(s, "status", Map.of("with", me.getId())));
		res.put("unread", notices.countByUserIdAndReadAtIsNull(me.getId()));
		return ResponseEntity.ok(res);
	}

	/** Write to one person: the line lands in their Messages (and bell). */
	@PostMapping("/inbox/c/{other}/send")
	@ResponseBody
	@Transactional
	public ResponseEntity<Map<String, Object>> send(@PathVariable long other, @RequestParam String body, Principal principal) {
		User me = users.findByUsername(principal.getName()).orElse(null);
		if (me == null || body == null || body.isBlank()) return ResponseEntity.badRequest().build();
		if (other == 0) return ResponseEntity.unprocessableEntity().body(Map.of("error", "WAVE updates cannot be answered."));
		if (other == me.getId()) return ResponseEntity.badRequest().build();
		// Staff write to anyone active; employees answer people who wrote to them.
		boolean allowed = mayStart(me)
				? jdbc.queryForObject("select count(*) from user where id = ? and is_active and not archived", Integer.class, other) > 0
				: jdbc.queryForObject("select count(*) from user_notice where user_id = ? and from_user_id = ?", Integer.class, me.getId(), other) > 0;
		if (!allowed) return ResponseEntity.status(403).body(Map.of("error",
				mayStart(me) ? "This person cannot receive messages." : "You can answer messages sent to you, but not start a new conversation."));
		typing.remove(me.getId() + ">" + other);
		UserNotice n = inbox.post(other, UserNotice.MESSAGE, "Message from " + me.getFullName().trim(), body.trim(), null, null, me, false);
		if (n == null) return ResponseEntity.unprocessableEntity().body(Map.of("error", "Your message was not sent. Try again."));
		return ResponseEntity.ok(Map.of("ok", true, "time", n.getCreatedAt().format(DateTimeFormatter.ofPattern("HH:mm"))));
	}

	static boolean mayStart(User me) {
		return !(me instanceof ddd.wave.entity.Employee);
	}

	public record Person(long id, String name, String username, String role, String office, String initials, boolean online, String seen) {
	}

	/** "Last seen 14:20" / "Last seen yesterday" / null when not known (they have not been on since WAVE started). */
	String seen(long userId) {
		if (live.isOnline(userId)) return null;
		var t = live.lastSeen(userId);
		if (t == null) return null;
		var d = t.toLocalDate();
		var today = java.time.LocalDate.now();
		if (d.equals(today)) return "Last seen today at " + t.format(DateTimeFormatter.ofPattern("HH:mm"));
		if (d.equals(today.minusDays(1))) return "Last seen yesterday at " + t.format(DateTimeFormatter.ofPattern("HH:mm"));
		return "Last seen " + t.format(DateTimeFormatter.ofPattern("d MMM"));
	}

	/**
	 * Finds people to write to as the name is typed: every word must match the name, username, role or office. With
	 * nothing typed, the admins, supervisors and managers of my office come first. Staff only.
	 */
	@GetMapping("/inbox/people")
	@ResponseBody
	public ResponseEntity<List<Person>> people(@RequestParam(defaultValue = "") String q, Principal principal) {
		User me = users.findByUsername(principal.getName()).orElse(null);
		if (me == null || !mayStart(me)) return ResponseEntity.ok(List.of());
		String role = "case u.user_type when 'Admin' then 'Admin' when 'SuperAdmin' then 'Super admin' when 'Supervisor' then 'Supervisor' "
				+ "when 'ProjectManager' then 'Project manager' when 'SolutionsManager' then 'Solutions manager' else 'Employee' end";
		StringBuilder sql = new StringBuilder("select u.id, trim(u.full_name), u.username, " + role + " r, coalesce(u.office, '') from user u "
				+ "where u.is_active and not u.archived and u.id <> ? and u.username not in ('DddDefaultSupervisor', 'DddDefaultPm')");
		List<Object> args = new ArrayList<>(List.of(me.getId()));
		String[] words = q.trim().toLowerCase().split("\\s+");
		boolean any = !q.isBlank();
		for (String w : words) {
			if (w.isBlank()) continue;
			sql.append(" and (lower(u.full_name) like ? or lower(u.username) like ? or lower(" + role + ") like ? or lower(coalesce(u.office, '')) like ?)");
			String like = "%" + w.replace("%", "").replace("_", "\\_") + "%";
			args.addAll(List.of(like, like, like, like));
		}
		String first = any ? words[0] : "";
		// Best first: name starts with what was typed, then a word in the name does, then staff before employees.
		sql.append(" order by case when lower(trim(u.full_name)) like ? then 0 when lower(u.full_name) like ? then 1 when lower(u.username) like ? then 2 else 3 end,"
				+ " case when u.user_type = 'Employee' then 1 else 0 end, case when u.office = ? then 0 else 1 end, trim(u.full_name) limit 30");
		args.addAll(List.of(first + "%", "% " + first + "%", first + "%", me.getOffice() == null ? "" : me.getOffice().toString()));
		if (!any) {
			// Nothing typed: staff only, my office first.
			int at = sql.indexOf(" order by");
			sql.insert(at, " and u.user_type <> 'Employee'");
		}
		return ResponseEntity.ok(jdbc.query(sql.toString(), (rs, i) -> new Person(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
				rs.getString(5), initials(rs.getString(2)), live.isOnline(rs.getLong(1)), seen(rs.getLong(1))), args.toArray())
				.stream().sorted(java.util.Comparator.comparing((Person p) -> !p.online())).toList()); // who is on now, first
	}

	/**
	 * Who this person can start a conversation with: the other staff (admins, supervisors and managers). Employees are written
	 * to from Send Email.
	 */
	List<Contact> contacts(User me) {
		boolean employee = "Employee".equals(type(me));
		String role = "case u.user_type when 'Admin' then 'Admins' when 'SuperAdmin' then 'Admins' when 'Supervisor' then 'Supervisors' "
				+ "when 'ProjectManager' then 'Project managers' when 'SolutionsManager' then 'Solutions managers' else 'Employees' end";
		String sql = employee ? """
				select distinct u.id, u.full_name, u.username, %s grp from user u where u.is_active and not u.archived and u.id <> ? and u.username not in ('DddDefaultSupervisor', 'DddDefaultPm') and (
				  u.id in (select ss.supervisor_id from supervisor_subtask ss join subtask_employee se on se.subtask_id = ss.subtask_id where se.employee_id = ?)
				  or u.id in (select pmt.project_manager_id from project_manager_task pmt join task_subtask ts on ts.task_id = pmt.task_id
				              join subtask_employee se on se.subtask_id = ts.subtask_id where se.employee_id = ?)
				  or (u.user_type = 'Admin' and (u.office is null or u.office = (select office from user where id = ?))))
				order by grp, u.full_name""".formatted(role)
				: """
				select u.id, u.full_name, u.username, %s grp from user u where u.is_active and not u.archived and u.id <> ?
				  and u.user_type <> 'Employee' and u.username not in ('DddDefaultSupervisor', 'DddDefaultPm') order by grp, u.full_name""".formatted(role);
		Object[] args = employee ? new Object[] { me.getId(), me.getId(), me.getId(), me.getId() } : new Object[] { me.getId() };
		return jdbc.query(sql, (rs, i) -> new Contact(rs.getLong(1), rs.getString(2).trim() + " · " + rs.getString(3), rs.getString(4)), args);
	}

	private static String type(User u) {
		var d = u.getClass().getAnnotation(jakarta.persistence.DiscriminatorValue.class);
		return d != null ? d.value() : u.getClass().getSimpleName();
	}

	/** Opening one message marks it read; answers with how many are still unread. */
	@PostMapping("/inbox/{id}/read")
	@ResponseBody
	@Transactional
	public Map<String, Long> read(@PathVariable Long id, Principal principal) {
		var me = users.findByUsername(principal.getName()).orElse(null);
		if (me == null) return Map.of("unread", 0L);
		notices.findById(id).filter(n -> n.getUserId().equals(me.getId()) && n.getReadAt() == null).ifPresent(n -> {
			n.setReadAt(LocalDateTime.now());
			notices.save(n);
		});
		return Map.of("unread", notices.countByUserIdAndReadAtIsNull(me.getId()));
	}

	@PostMapping("/inbox/read-all")
	@Transactional
	public String readAll(Principal principal) {
		users.findByUsername(principal.getName()).ifPresent(me -> notices.markAllRead(me.getId()));
		return "redirect:/inbox";
	}
}
