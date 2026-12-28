package ddd.wave.service;

import java.io.Serializable;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import ddd.wave.config.Permission;
import ddd.wave.repo.UserRepository;
import ddd.wave.repo.UserRestrictionRepository;

/**
 * What every page asks for, cached for up to a minute. Only for what is shown on screen: access checks
 * (AccessInterceptor) always read the database.
 */
@Service
public class CachedLookups {

	public record Header(String fullName, String email, String deniedPaths) implements Serializable {
	}

	private final UserRepository users;
	private final UserRestrictionRepository restrictions;

	public CachedLookups(UserRepository users, UserRestrictionRepository restrictions) {
		this.users = users;
		this.restrictions = restrictions;
	}

	@Cacheable("header")
	public Header header(String username) {
		return users.findByUsername(username)
				.map(u -> new Header(u.getFullName(), u.getEmail() == null ? "" : u.getEmail(),
						restrictions.findByUserId(u.getId()).stream().map(r -> Permission.valueOf(r.getCode()).getRegex())
								.collect(java.util.stream.Collectors.joining(" "))))
				.orElse(new Header("Guest", "", ""));
	}

	@Cacheable("archivedCount")
	public long archivedCount() {
		return users.countByArchivedTrue();
	}
}
