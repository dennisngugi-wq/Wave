package ddd.wave.cluster;

import java.io.IOException;

import javax.sql.DataSource;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** GET /healthz for the load balancer: 200 while this server can reach the database. Creates no session. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class HealthFilter extends OncePerRequestFilter {

	private final DataSource db;

	public HealthFilter(DataSource db) {
		this.db = db;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !"/healthz".equals(request.getRequestURI().substring(request.getContextPath().length()));
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		boolean ok;
		try (var c = db.getConnection()) {
			ok = c.isValid(2);
		} catch (Exception e) {
			ok = false;
		}
		response.setStatus(ok ? 200 : 503);
		response.setContentType("text/plain");
		response.getWriter().write(ok ? "ok" : "database unavailable");
	}
}
