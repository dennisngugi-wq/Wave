package ddd.wave.config;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/**
 * List pages take ?page=N&size=N. A "Previous" link on the first page, an old bookmark or a typed URL can send a
 * negative page, a page size of 0 or text, which Spring Data refuses with an error page. This turns those into the
 * first page and a normal size, for every list page at once.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class PageParamFilter extends OncePerRequestFilter {

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String page = request.getParameter("page"), size = request.getParameter("size");
		boolean badPage = page != null && !isAtLeast(page, 0), badSize = size != null && !isAtLeast(size, 1);
		if (!badPage && !badSize) {
			chain.doFilter(request, response);
			return;
		}
		Map<String, String[]> fixed = new HashMap<>(request.getParameterMap());
		if (badPage) fixed.put("page", new String[] { "0" });
		if (badSize) fixed.put("size", new String[] { "10" });
		chain.doFilter(new HttpServletRequestWrapper(request) {
			@Override
			public String getParameter(String name) {
				String[] v = fixed.get(name);
				return v == null || v.length == 0 ? null : v[0];
			}

			@Override
			public String[] getParameterValues(String name) {
				return fixed.get(name);
			}

			@Override
			public Map<String, String[]> getParameterMap() {
				return fixed;
			}

			@Override
			public java.util.Enumeration<String> getParameterNames() {
				return java.util.Collections.enumeration(fixed.keySet());
			}
		}, response);
	}

	private static boolean isAtLeast(String v, int min) {
		try {
			return Integer.parseInt(v.trim()) >= min;
		} catch (NumberFormatException e) {
			return false;
		}
	}
}
