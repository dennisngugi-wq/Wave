package ddd.wave.config;

import java.security.Principal;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import ddd.wave.entity.User;
import ddd.wave.repo.UserRepository;

@ControllerAdvice
public class GlobalModelAttributes {

	@Autowired
	private UserRepository userRepository;

	@ModelAttribute("currentUser")
	public String currentUser(Principal principal) {
		return (principal != null ? principal.getName() : "Guest");
	}

	@ModelAttribute("currentUserName")
	public String currentUserName(Principal principal) {
		if (principal != null) {
			String username = principal.getName();
			Optional<User> userOp = userRepository.findByUsername(username);

			if (userOp.isPresent())
				return userOp.get().getFullName();
			return "Guest";

		}
		return "Guest";
	}
}