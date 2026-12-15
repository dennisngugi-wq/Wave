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

	private Collection<? extends GrantedAuthority> getAuthorities(User user) {
		return user.getRoles().stream().map(role -> new SimpleGrantedAuthority(role.getName()))
				.collect(Collectors.toList());
	}
}
