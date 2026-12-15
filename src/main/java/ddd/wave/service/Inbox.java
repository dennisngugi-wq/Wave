package ddd.wave.service;

import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.entity.User;
import ddd.wave.entity.UserNotice;
import ddd.wave.repo.UserNoticeRepository;

/** Puts messages and QA scores in a person's WAVE inbox (bell + Messages page). */
@Service
public class Inbox {

	private final UserNoticeRepository notices;

	public Inbox(UserNoticeRepository notices) {
		this.notices = notices;
	}

	@Transactional
	public UserNotice post(Long userId, String kind, String title, String body, Integer score, String subtask, User from,
			boolean emailed) {
		UserNotice n = new UserNotice();
		n.setUserId(userId);
		n.setKind(kind);
		n.setTitle(cut(title, 200));
		n.setBody(cut(body, 4000));
		n.setScore(score);
		n.setSubtaskName(subtask);
		if (from != null) {
			n.setFromUserId(from.getId());
			n.setFromName(from.getFullName());
		}
		n.setCreatedAt(LocalDateTime.now());
		n.setEmailed(emailed);
		boolean online = live != null && live.isOnline(userId);
		if (online) n.setDeliveredAt(n.getCreatedAt()); // their WAVE is open: it reaches them now
		n = notices.save(n);
		// Updates from WAVE also go by email (chat messages stay in WAVE); once the facts and link are added.
		if (UserNotice.UPDATE.equals(kind) && !emailed) emailAfterCommit(n.getId());
		if (live != null) {
			java.util.Map<String, Object> d = new java.util.LinkedHashMap<>();
			d.put("id", n.getId());
			d.put("fromId", n.getFromUserId() == null ? 0 : n.getFromUserId());
			d.put("from", n.getFromName() == null ? "WAVE" : n.getFromName().trim());
			d.put("kind", n.getKind());
			d.put("title", n.getTitle());
			d.put("body", cut(n.getBody(), 140));
			live.push(userId, "notice", d);
			if (online && n.getFromUserId() != null) live.push(n.getFromUserId(), "status", java.util.Map.of("with", userId));
		}
		return n;
	}

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private LiveHub live;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	@org.springframework.context.annotation.Lazy
	private MailService mail;

	private void emailAfterCommit(Long id) {
		Runnable r = () -> notices.findById(id).ifPresent(this::emailUpdate);
		if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive())
			org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
					new org.springframework.transaction.support.TransactionSynchronization() {
						@Override
						public void afterCommit() { r.run(); }
					});
		else r.run();
	}

	/** The update as an email: heading, message, the facts, and a button to the page in WAVE. */
	private void emailUpdate(UserNotice n) {
		try {
			if (mail == null || !mail.isEnabled() || n.isEmailed()) return;
			var row = jdbc.queryForList("select full_name, email from user where id = ?", n.getUserId());
			if (row.isEmpty()) return;
			String name = String.valueOf(row.get(0).get("full_name")).trim(), email = (String) row.get(0).get("email");
			if (email == null || !email.contains("@")) return;
			StringBuilder b = new StringBuilder();
			b.append(MailService.heading(n.getTitle(), "WAVE update", "#304675"));
			b.append("<p style=\"margin:0 0 14px\">Hello ").append(MailService.esc(name.split("\\s+")[0])).append(",</p>");
			b.append("<p style=\"margin:0 0 18px;white-space:pre-line\">").append(MailService.esc(n.getBody())).append("</p>");
			var facts = n.getDetailRows();
			if (!facts.isEmpty()) b.append(MailService.facts(facts.toArray(new String[0][])));
			if (n.getLink() != null) {
				boolean review = n.getLink().startsWith("/approvals?focus=");
				b.append("<p style=\"margin:22px 0 6px\">").append(MailService.button(mail.link(n.getLink()), review ? "Review and decide" : "Open in WAVE", "#304675"))
						.append("</p>");
				if (review) b.append("<p style=\"margin:8px 0 0;font-size:13px;color:#6b7280\">You will be asked to sign in first, then taken straight to this request.</p>");
			}
			mail.send(new MailService.Outgoing(email, name, n.getTitle(), b.toString(), null, "wave-update", null, null));
			n.setEmailed(true);
			notices.save(n);
		} catch (RuntimeException e) {
			org.slf4j.LoggerFactory.getLogger(Inbox.class).warn("update email not sent for notice {}: {}", n.getId(), e.toString());
		}
	}

	/** An update whose email was already sent by the caller (its own template): in WAVE only. */
	@Transactional
	public void systemNoEmail(Long userId, String title, String body, String link) {
		if (userId == null) return;
		UserNotice n = post(userId, UserNotice.UPDATE, title, body, null, null, null, true);
		n.setLink(link);
		notices.save(n);
	}

	/** Adds the facts grid ("Label", "Value", ...) to a message just posted. */
	@Transactional
	public UserNotice details(UserNotice n, String... labelValue) {
		if (n == null) return null;
		StringBuilder b = new StringBuilder();
		for (int i = 0; i + 1 < labelValue.length; i += 2) {
			if (labelValue[i + 1] == null || labelValue[i + 1].isBlank()) continue;
			if (b.length() > 0) b.append('\n');
			b.append(labelValue[i].replace('\t', ' ')).append('\t').append(labelValue[i + 1].replace('\t', ' ').replace('\n', ' '));
		}
		n.setDetails(b.length() == 0 ? null : b.toString());
		return notices.save(n);
	}

	/** A message written by WAVE itself (assignments, approvals), pointing to the page it is about. */
	@Transactional
	public void system(Long userId, String title, String body, String link) {
		if (userId == null) return;
		UserNotice n = post(userId, UserNotice.UPDATE, title, body, null, null, null, false);
		if (n == null) return;
		n.setLink(link);
		notices.save(n);
	}

	/** The same automatic message to several people, never to the person who caused it. */
	@Transactional
	public void system(java.util.Collection<Long> userIds, Long except, String title, String body, String link) {
		if (userIds == null) return;
		for (Long id : new java.util.LinkedHashSet<>(userIds)) if (id != null && !id.equals(except)) system(id, title, body, link);
	}

	/** An answer within a conversation: goes to the other person, and keeps the conversation together. */
	@Transactional
	public UserNotice reply(UserNotice to, User from, Long recipient, String body) {
		String title = to.getTitle() == null ? "" : to.getTitle().replaceFirst("^(Re: )+", "");
		UserNotice n = post(recipient, UserNotice.MESSAGE, "Re: " + title, body, null, to.getSubtaskName(), from, false);
		if (n == null) return null;
		n.setThreadId(to.getRoot());
		return notices.save(n);
	}

	@org.springframework.beans.factory.annotation.Autowired
	private org.springframework.jdbc.core.JdbcTemplate jdbc;

	private boolean isEmployee(Long userId) {
		if (userId == null) return false;
		var r = jdbc.queryForList("select user_type from user where id = ?", userId);
		return !r.isEmpty() && "Employee".equals(r.get(0).get("user_type"));
	}

	/** "Project › Task › Subtask" for a subtask. */
	public String where(Long subtaskId) {
		var r = jdbc.queryForList("""
				select s.subtask_name s, t.task_name t, p.project_code c, p.project_name p from subtask s
				left join task_subtask ts on ts.subtask_id = s.id left join task t on t.id = ts.task_id
				left join task_project tp on tp.task_id = t.id left join project p on p.id = tp.project_id where s.id = ? limit 1""", subtaskId);
		if (r.isEmpty()) return "a subtask";
		var m = r.get(0);
		String project = m.get("p") == null ? "" : ((m.get("c") == null ? "" : m.get("c") + " ") + m.get("p")).trim() + " › ";
		String task = m.get("t") == null ? "" : String.valueOf(m.get("t")).trim() + " › ";
		return project + task + String.valueOf(m.get("s")).trim();
	}

	/** Who is signed in now (the person causing an automatic message). */
	public Long currentUserId() {
		var a = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
		if (a == null) return null;
		var r = jdbc.queryForList("select id from user where username = ?", a.getName());
		return r.isEmpty() ? null : ((Number) r.get(0).get("id")).longValue();
	}

	public String currentUserName() {
		Long id = currentUserId();
		if (id == null) return "WAVE";
		return String.valueOf(jdbc.queryForObject("select full_name from user where id = ?", String.class, id)).trim();
	}

	/** Someone was given work on a subtask. */
	public void assigned(Long userId, Long subtaskId) {
		system(userId, "You were assigned to " + subtaskName(subtaskId), "You were added to " + where(subtaskId) + " by " + currentUserName()
				+ ". You can now record your work on it in Create Productivity Entry.", "/employee/fill-productivity");
	}

	public void unassigned(Long userId, Long subtaskId) {
		system(userId, "You were removed from " + subtaskName(subtaskId), currentUserName() + " removed you from " + where(subtaskId)
				+ ". Your past entries on it are kept.", null);
	}

	public void supervising(Long userId, Long subtaskId, boolean added) {
		system(userId, (added ? "You now supervise " : "You no longer supervise ") + subtaskName(subtaskId),
				currentUserName() + (added ? " made you a supervisor of " : " removed you as a supervisor of ") + where(subtaskId) + ".",
				added ? "/supervisor/view-employees/" + subtaskId : null);
	}

	private String subtaskName(Long subtaskId) {
		var r = jdbc.queryForList("select subtask_name from subtask where id = ?", subtaskId);
		return r.isEmpty() ? "a subtask" : String.valueOf(r.get(0).get("subtask_name")).trim();
	}

	private static String cut(String s, int max) {
		if (s == null) return null;
		s = s.trim();
		return s.length() <= max ? s : s.substring(0, max - 1) + "…";
	}
}
