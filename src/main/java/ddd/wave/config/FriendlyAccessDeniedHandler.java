package ddd.wave.config;

import java.io.IOException;
import java.net.URI;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * When someone opens a page their role does not allow, keeps them where they were (or takes them to their
 * dashboard) and explains why in an error message. Access is still refused.
 */
public class FriendlyAccessDeniedHandler implements AccessDeniedHandler {

	@Override
	public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException denied)
			throws IOException {
		String accept = request.getHeader("Accept");
		if ("XMLHttpRequest".equals(request.getHeader("X-Requested-With")) || accept == null
				|| !accept.contains("text/html")) {
			response.sendError(HttpServletResponse.SC_FORBIDDEN);
			return;
		}
		request.getSession().setAttribute("waveNotice", denied instanceof CsrfException
				? "That form had expired, so nothing was changed. Please try again."
				: "You do not have access to that page. Ask an Admin if you need it.");
		request.getSession().setAttribute("waveNoticeType", "error");
		response.sendRedirect(back(request));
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
