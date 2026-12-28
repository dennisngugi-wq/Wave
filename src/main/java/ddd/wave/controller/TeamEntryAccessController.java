package ddd.wave.controller;

import java.security.Principal;
import java.time.Instant;
import java.time.format.DateTimeParseException;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.entity.TeamEntryRight;
import ddd.wave.entity.User;
import ddd.wave.repo.TeamEntryRightRepository;
import ddd.wave.repo.UserRepository;
import jakarta.servlet.http.HttpServletRequest;

/** A super admin lends Add Team Entry to an admin or supervisor, or takes it back. */
@Controller
public class TeamEntryAccessController {

	private final UserRepository users;
	private final TeamEntryRightRepository rights;

	public TeamEntryAccessController(UserRepository users, TeamEntryRightRepository rights) {
		this.users = users;
		this.rights = rights;
	}

	static boolean mayBorrow(User u) {
		return (u instanceof ddd.wave.entity.Supervisor || u instanceof ddd.wave.entity.Admin)
				&& !(u instanceof ddd.wave.entity.SuperAdmin) && u.isActive() && !u.isArchived()
				&& !u.getUsername().startsWith("DddDefault");
	}

	/** "until" is an ISO instant made by the browser, so the time is the one the super admin picked on their clock. */
	@PostMapping("/admin/team-entry-access")
	public String save(@RequestParam(required = false) Long userId, @RequestParam(required = false) String until,
			@RequestParam(defaultValue = "false") boolean remove, HttpServletRequest request, Principal principal,
			RedirectAttributes ra) {
		if (!request.isUserInRole("SUPERADMIN")) throw new AccessDeniedException("For super admins");
		User to = userId == null ? null : users.findById(userId).orElse(null);
		if (remove && userId != null) {
			rights.deleteById(userId);
			ra.addFlashAttribute("locNotice", "Add Team Entry access removed.");
		} else if (to == null || !mayBorrow(to)) {
			ra.addFlashAttribute("locError", "Choose an admin or supervisor.");
		} else {
			Instant end = null;
			try {
				end = Instant.parse(until);
			} catch (DateTimeParseException | NullPointerException e) {
				// handled below
			}
			if (end == null || !end.isAfter(Instant.now())) {
				ra.addFlashAttribute("locError", "Choose a date and time in the future.");
			} else {
				TeamEntryRight g = new TeamEntryRight();
				g.setUserId(userId);
				g.setExpiresAt(end);
				g.setGrantedBy(principal.getName());
				g.setGrantedAt(Instant.now());
				rights.save(g);
				ra.addFlashAttribute("locNotice", to.getFullName() + " can now use Add Team Entry until the time shown below.");
			}
		}
		return "redirect:/admin/location-admins";
	}
}
