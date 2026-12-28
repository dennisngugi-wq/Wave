package ddd.wave.service;

import java.time.Instant;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import ddd.wave.repo.TeamEntryRightRepository;
import ddd.wave.repo.UserRepository;

/** Add Team Entry is for super admins, and for the admins and supervisors they lend it to, until it expires. */
@Service
public class TeamEntryAccess {

	private final UserRepository users;
	private final TeamEntryRightRepository rights;

	public TeamEntryAccess(UserRepository users, TeamEntryRightRepository rights) {
		this.users = users;
		this.rights = rights;
	}

	public boolean may(Authentication auth) {
		if (auth == null) return false;
		var roles = auth.getAuthorities().stream().map(a -> a.getAuthority()).toList();
		if (roles.contains("ROLE_SUPERADMIN")) return true;
		if (!roles.contains("ROLE_ADMIN") && !roles.contains("ROLE_SUPERVISOR")) return false;
		return users.findByUsername(auth.getName()).flatMap(u -> rights.findById((long) u.getId()))
				.map(r -> r.getExpiresAt().isAfter(Instant.now())).orElse(false);
	}
}
