package ddd.wave.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import ddd.wave.entity.Admin;
import ddd.wave.entity.User;
import ddd.wave.repo.UserRepository;
import ddd.wave.util.Office;

/**
 * NBO, PNH and VTE have one active admin each. "Other", admins with no office (who look after every office) and
 * super admins are not limited.
 */
@Service
public class OfficeAdmins {

	private final UserRepository users;

	public OfficeAdmins(UserRepository users) {
		this.users = users;
	}

	private static boolean limited(Office office) {
		return office != null && office != Office.OTHER;
	}

	private List<User> active() {
		return users.findAll().stream()
				.filter(u -> u instanceof Admin && u.isActive() && !u.isArchived() && limited(u.getOffice())).toList();
	}

	/**
	 * Why this person cannot be the working admin of the office: another one already is. Empty when they can, or when
	 * they are not an admin. Ask before moving, enabling or restoring someone.
	 */
	public Optional<String> refusal(User person, Office office) {
		if (!(person instanceof Admin) || !limited(office)) return Optional.empty();
		return active().stream().filter(u -> u.getOffice() == office && u.getId() != person.getId()).findFirst()
				.map(u -> u.getFullName() + " is already the admin for " + office
						+ ". Each office has one admin: move or disable them first.");
	}

	/** Offices that had more than one admin before the limit, as "NBO: name, name". */
	public List<String> crowded() {
		List<String> found = new ArrayList<>();
		for (Office office : Office.values()) {
			List<String> names = active().stream().filter(u -> u.getOffice() == office).map(User::getFullName).sorted().toList();
			if (names.size() > 1) found.add(office + ": " + String.join(", ", names));
		}
		return found;
	}
}
