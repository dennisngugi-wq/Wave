package ddd.wave.config;

import java.io.IOException;
import java.net.URI;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;

import ddd.wave.activity.ActivityLogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Someone asked for a page their role does not allow: they get the 403 page and the attempt goes in the activity log.
 * A form that had merely expired is not an attempt at anything, so that person is sent back to try again.
 */
public class FriendlyAccessDeniedHandler implements AccessDeniedHandler {

	private final ActivityLogService activity;

	public FriendlyAccessDeniedHandler(ActivityLogService activity) {
		this.activity = activity;
	}

	@Override
	public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException denied)
			throws IOException {
		String accept = request.getHeader("Accept");
		if (denied instanceof CsrfException && accept != null && accept.contains("text/html")) {
			request.getSession().setAttribute("waveNotice", "That form had expired, so nothing was changed. Please try again.");
			request.getSession().setAttribute("waveNoticeType", "error");
			response.sendRedirect(back(request));
			return;
		}
		// An associate's page left open, or gone back to, after someone else signed in on the same browser.
		if (!(denied instanceof CsrfException) && request.getUserPrincipal() != null && "GET".equals(request.getMethod())
				&& request.getRequestURI().startsWith(request.getContextPath() + "/employee/")) {
			request.getSession().setAttribute("waveNotice", "That page belongs to an associate account. This browser is now signed in as "
					+ request.getUserPrincipal().getName() + ", so you were brought to your dashboard.");
			response.sendRedirect(request.getContextPath() + "/dashboard");
			return;
		}
		if (!(denied instanceof CsrfException) && request.getUserPrincipal() != null)
			activity.record(request.getUserPrincipal().getName(), "Blocked page", request.getMethod() + " " + request.getRequestURI(),
					false, request.getRemoteAddr(), null);
		response.sendError(HttpServletResponse.SC_FORBIDDEN);
	}

	/** The previous page on this application, otherwise the dashboard. */
	private static String back(HttpServletRequest request) {
		String fallback = request.getContextPath() + "/dashboard";
		String referer = request.getHeader("Referer");
		if (referer == null) return fallback;
		try {
			URI from = URI.create(referer);
			String path = from.getRawPath();
			if (path == null || !path.startsWith("/") || path.startsWith("//") || path.equals("/")
					|| path.equals(request.getRequestURI()) || !request.getServerName().equals(from.getHost())) {
				return fallback;
			}
			return path + (from.getRawQuery() == null ? "" : "?" + from.getRawQuery());
		} catch (IllegalArgumentException e) {
			return fallback;
		}
	}
}
