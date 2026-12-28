package ddd.wave.activity;

import java.security.Principal;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Records every change a signed-in person sends (the address, not what was typed). */
@Component
public class ActivityInterceptor implements HandlerInterceptor {

	private final ActivityLogService activity;

	public ActivityInterceptor(ActivityLogService activity) {
		this.activity = activity;
	}

	@Override
	public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
		Principal who = request.getUserPrincipal();
		String method = request.getMethod();
		if (who == null || "GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) return;
		String path = request.getRequestURI().substring(request.getContextPath().length());
		if (path.endsWith("/live")) return; // the timer heartbeat every few seconds is not something a person did
		// Background pings (typing, delivery receipts, progress) are not changes anyone needs to review.
		if (path.matches(".*/(typing|seen|delivered|read|ping|heartbeat)(/.*)?|/upload-progress.*|/upload-preview.*")) return;
		boolean ok = ex == null && response.getStatus() < 400;
		activity.record(who.getName(), "Change", method + " " + path + (ok ? "" : " (status " + response.getStatus() + ")"), ok,
				request.getRemoteAddr(), null);
	}
}
