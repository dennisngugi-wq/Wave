package ddd.wave.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.web.filter.OncePerRequestFilter;

import ddd.wave.activity.ActivityLogService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Gives each browser a signed id cookie on the login page and applies the limits before a password is checked. A web
 * page cannot read a computer's hardware id, so this cookie is how one computer is recognised.
 */
public class LoginGuardFilter extends OncePerRequestFilter {

	public static final String COOKIE = "waveBrowser";

	private final LoginGuard guard;
	private final ActivityLogService activity;
	private final SecretKeySpec key;

	public LoginGuardFilter(LoginGuard guard, ActivityLogService activity, String secret) {
		this.guard = guard;
		this.activity = activity;
		this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String path = request.getRequestURI().substring(request.getContextPath().length());
		boolean post = "POST".equals(request.getMethod());
		String browser = browserId(request);
		request.setAttribute(COOKIE, browser); // so every activity record can say which browser it was

		if (!post && browser == null && (path.equals("/") || path.equals("/forgot-password"))) issue(request, response);

		if (post && path.equals("/login")) {
			var attempt = new LoginGuard.Attempt(request.getParameter("username"), browser, request.getRemoteAddr());
			String reason = guard.refuse(attempt);
			if (reason != null) {
				if (guard.firstRefusal(attempt, reason))
					activity.record(attempt.username(), "Sign-in blocked", reason, false, request.getRemoteAddr(), browser);
				response.sendRedirect(request.getContextPath() + "/?error=blocked");
				return;
			}
		} else if (post && (path.equals("/forgot-password") || path.equals("/reset-password"))
				&& guard.refuseReset(browser, request.getRemoteAddr())) {
			response.sendRedirect(request.getContextPath() + "/?error=blocked");
			return;
		}
		chain.doFilter(request, response);
	}

	/** The id in the cookie, or null if there is none or WAVE did not sign it. */
	public String browserId(HttpServletRequest request) {
		if (request.getCookies() == null) return null;
		for (Cookie c : request.getCookies()) {
			if (!COOKIE.equals(c.getName())) continue;
			int dot = c.getValue().indexOf('.');
			if (dot < 1) return null;
			String id = c.getValue().substring(0, dot);
			return MessageDigest.isEqual(sign(id).getBytes(StandardCharsets.UTF_8),
					c.getValue().substring(dot + 1).getBytes(StandardCharsets.UTF_8)) ? id : null;
		}
		return null;
	}

	private void issue(HttpServletRequest request, HttpServletResponse response) {
		String id = UUID.randomUUID().toString();
		Cookie c = new Cookie(COOKIE, id + "." + sign(id));
		c.setHttpOnly(true);
		c.setSecure(request.isSecure());
		c.setPath("/");
		c.setMaxAge(365 * 24 * 60 * 60);
		c.setAttribute("SameSite", "Lax");
		response.addCookie(c);
	}

	private String sign(String id) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(key);
			return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(id.getBytes(StandardCharsets.UTF_8)));
		} catch (java.security.GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
