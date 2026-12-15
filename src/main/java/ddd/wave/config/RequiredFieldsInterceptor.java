package ddd.wave.config;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.servlet.HandlerInterceptor;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Server-side "required" check. The HTML pages no longer use the browser's {@code required}
 * attribute; instead a POST with a blank required field is sent back to its form with a message
 * under the field. The list of required fields per form lives in required-fields.json.
 */
@Component
public class RequiredFieldsInterceptor implements HandlerInterceptor {

	private final Map<String, List<Map<String, String>>> rules;
	private final AntPathMatcher matcher = new AntPathMatcher();

	public RequiredFieldsInterceptor() throws IOException {
		try (InputStream in = getClass().getResourceAsStream("/required-fields.json")) {
			rules = in == null ? Map.of()
					: new ObjectMapper().readValue(in, new TypeReference<Map<String, List<Map<String, String>>>>() {
					});
		}
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
			throws Exception {
		if (!"POST".equalsIgnoreCase(request.getMethod())) {
			return true;
		}
		String path = request.getRequestURI().substring(request.getContextPath().length());
		List<Map<String, String>> errors = new ArrayList<>();
		for (Map.Entry<String, List<Map<String, String>>> rule : rules.entrySet()) {
			if (!matcher.match(rule.getKey(), path)) {
				continue;
			}
			for (Map<String, String> field : rule.getValue()) {
				if (isBlank(request, field.get("name"))) {
					errors.add(FormErrors.error(field.get("name"), field.get("label") + " is required."));
				}
			}
		}
		if (errors.isEmpty()) {
			return true;
		}
		FormErrors.backNow(request, response, errors);
		return false;
	}

	private static boolean isBlank(HttpServletRequest request, String name) {
		if (request instanceof MultipartHttpServletRequest multipart) {
			MultipartFile file = multipart.getFile(name);
			if (file != null) {
				return file.isEmpty();
			}
		}
		String[] values = request.getParameterValues(name);
		if (values == null) {
			return true;
		}
		for (String v : values) {
			if (v != null && !v.isBlank()) {
				return false;
			}
		}
		return true;
	}
}
