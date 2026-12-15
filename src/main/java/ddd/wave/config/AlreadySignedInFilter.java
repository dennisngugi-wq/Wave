package ddd.wave.config;

import java.io.IOException;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * One person per browser: while someone is signed in, the login page and the login endpoint send
 * them to their dashboard instead of letting a second account sign in over the top. They must
 * sign out first. Also stops browsers from caching the login page, so the Back button after
 * signing in cannot show a stale login form.
 */
public class AlreadySignedInFilter extends OncePerRequestFilter {

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {

		String path = request.getRequestURI().substring(request.getContextPath().length());
		boolean loginPage = path.equals("/") || path.equals("/login") || path.equals("/forgot-password");

		if (loginPage) {
			response.setHeader("Cache-Control", "no-cache, no-store, must-revalidate");
			response.setHeader("Pragma", "no-cache");
			response.setDateHeader("Expires", 0);

			Authentication auth = SecurityContextHolder.getContext().getAuthentication();
			boolean signedIn = auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
			if (signedIn) {
				// Say why, instead of silently landing on the dashboard (shown once as a message).
				request.getSession(true).setAttribute("waveNotice", "You are already signed in as " + auth.getName()
						+ ". To sign in as someone else, log out first (top right), then sign in again.");
				response.sendRedirect(request.getContextPath() + "/dashboard");
				return;
			}
		}
		chain.doFilter(request, response);
	}
}
