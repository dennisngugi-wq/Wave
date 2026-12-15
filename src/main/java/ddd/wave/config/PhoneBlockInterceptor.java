package ddd.wave.config;

import java.io.IOException;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Employees record time on their work computer, not on a phone.
 * Turn off with wave.block-phones=false.
 */
@Component
public class PhoneBlockInterceptor implements HandlerInterceptor {

	private static final Pattern PHONE = Pattern.compile("iPhone|iPod|Android.*Mobile|Windows Phone|Opera Mini|BlackBerry");

	@Value("${wave.block-phones:true}")
	private boolean enabled;

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
			throws IOException {
		String agent = request.getHeader("User-Agent");
		if (!enabled || agent == null || !request.isUserInRole("EMPLOYEE") || !PHONE.matcher(agent).find()) {
			return true;
		}
		response.setStatus(HttpServletResponse.SC_FORBIDDEN);
		response.setContentType("text/html;charset=UTF-8");
		response.getWriter().write("<!DOCTYPE html><meta name=viewport content='width=device-width,initial-scale=1'>"
				+ "<title>WAVE</title><body style='font-family:Arial;padding:2rem;text-align:center;color:#1f2a44'>"
				+ "<h2>Use your work computer</h2><p>WAVE cannot be used on a phone. "
				+ "Please sign in from your workstation.</p></body>");
		return false;
	}
}
