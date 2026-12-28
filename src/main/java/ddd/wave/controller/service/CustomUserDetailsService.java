package ddd.wave.controller.service;

import java.util.Collection;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import ddd.wave.entity.User;
import ddd.wave.repo.UserRepository;

@Service
public class CustomUserDetailsService implements UserDetailsService {

	@Autowired
	private UserRepository userRepository;

	@Override
	public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
		User user = userRepository.findByUsername(username).or(() -> userRepository.findByEmail(username))
				.orElseThrow(() -> new UsernameNotFoundException("User not found"));
		if (!user.isActive() || user.isArchived()) {
			throw new DisabledException("User account is inactive");
		}

		// Return CustomUserDetails with the user ID
		return new CustomUserDetails(user.getUsername(), user.getPassword(), getAuthorities(user), user.getId() // Include
																												// the
																												// user
																												// ID
		);
	}

	/**
	 * What a signed-in person may act as. Solutions Managers fix problems anywhere in the system, so they also have an
	 * Admin's rights. What stays with the Super Admin: the mail account, deleting the activity log, setting someone's
	 * password by hand, and anything about a Super Admin's own account.
	 */
	public static java.util.Set<String> rolesOf(User user) {
		var names = user.getRoles().stream().map(r -> r.getName()).collect(Collectors.toSet());
		if (names.contains("ROLE_SOLUTIONS")) names.add("ROLE_ADMIN");
		return names;
	}

	private Collection<? extends GrantedAuthority> getAuthorities(User user) {
		return rolesOf(user).stream().map(SimpleGrantedAuthority::new).collect(Collectors.toList());
	}
}
