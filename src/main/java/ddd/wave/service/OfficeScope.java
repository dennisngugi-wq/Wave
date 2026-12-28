package ddd.wave.service;

import java.util.Arrays;
import java.util.List;

import org.springframework.stereotype.Service;

import ddd.wave.entity.User;
import ddd.wave.repo.UserRepository;
import ddd.wave.util.Office;

/**
 * The office a person is limited to. Only NBO, PNH and VTE limit anyone: an account with no office (or "Other") keeps
 * the access its role gives, and Super Admins and Solutions Managers are never limited.
 */
@Service
public class OfficeScope {

	public static final List<Office> OFFICES = List.of(Office.NBO, Office.PNH, Office.VTE);

	private final UserRepository users;

	public OfficeScope(UserRepository users) {
		this.users = users;
	}

	public Office limit(String username) {
		User user = username == null ? null : users.findByUsername(username).orElse(null);
		if (user == null || user.getOffice() == null || !OFFICES.contains(user.getOffice())) return null;
		boolean everywhere = user.getRoles().stream()
				.anyMatch(r -> r.getName().equals("ROLE_SUPERADMIN") || r.getName().equals("ROLE_SOLUTIONS"));
		return everywhere ? null : user.getOffice();
	}

	/** The office a Supervisor or Project Manager (not an Admin) is narrowed to, or null when nothing narrows them. */
	public Office narrowed(String username) {
		Office own = limit(username);
		if (own == null) return null;
		boolean admin = users.findByUsername(username).orElseThrow().getRoles().stream()
				.anyMatch(r -> r.getName().equals("ROLE_ADMIN"));
		return admin ? null : own;
	}

	/** Whether a person's record is open to someone limited to {@code own}: same office, or none set. */
	public static boolean within(Office own, User person) {
		return own == null || person == null || person.getOffice() == null || person.getOffice() == own;
	}

	/** The offices this person may put a new record in. */
	public List<Office> choices(String username) {
		Office own = limit(username);
		return own == null ? OFFICES : Arrays.asList(own);
	}
}
