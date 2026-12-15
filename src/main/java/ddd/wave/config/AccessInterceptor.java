package ddd.wave.config;

import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import ddd.wave.entity.User;
import ddd.wave.entity.UserRestriction;
import ddd.wave.repo.UserRepository;
import ddd.wave.repo.UserRestrictionRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Applies switched-off permissions, and ends sessions whose account was locked or given another role. */
@Component
public class AccessInterceptor implements HandlerInterceptor {

	private final UserRepository users;
	private final UserRestrictionRepository restrictions;

	public AccessInterceptor(UserRepository users, UserRestrictionRepository restrictions) {
		this.users = users;
		this.restrictions = restrictions;
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
			throws Exception {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || !auth.isAuthenticated()) return true;
		User user = users.findByUsername(auth.getName()).orElse(null);
		if (user == null) return true;

		Set<String> now = user.getRoles().stream().map(r -> r.getName()).collect(Collectors.toSet());
		Set<String> signedIn = auth.getAuthorities().stream().map(a -> a.getAuthority()).collect(Collectors.toSet());
		if (!user.isActive() || user.isArchived() || !now.equals(signedIn)) {
			request.logout();
			response.sendRedirect(request.getContextPath() + "/");
			return false;
		}

		String path = request.getRequestURI().substring(request.getContextPath().length());
		if (user.isMustChangePassword() && !path.startsWith("/first-login") && !path.equals("/changePassword")
				&& !path.equals("/logout") && !path.equals("/error")
				&& !path.matches("/(css|js|images|static)/.*|/upload-progress.*")) {
			response.sendRedirect(request.getContextPath() + "/first-login");
			return false;
		}
		if (path.matches("/admin/delete-(employee|supervisor|project-manager|solutions-manager)/.*")) {
			request.getSession().setAttribute("waveNotice", "People are not deleted. Archive the account instead.");
			request.getSession().setAttribute("waveNoticeType", "error");
			response.sendRedirect(request.getContextPath() + "/dashboard");
			return false;
		}

		Permission needed = Permission.forPath(path);
		if (needed != null && restrictions.findByUserId(user.getId()).stream().map(UserRestriction::getCode)
				.anyMatch(needed.name()::equals)) {
			request.getSession().setAttribute("waveNotice", "You do not have permission to do that.");
			request.getSession().setAttribute("waveNoticeType", "error");
			response.sendRedirect(request.getContextPath() + "/dashboard");
			return false;
		}
		return true;
	}
}
