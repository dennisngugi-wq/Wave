package ddd.wave.config;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.support.RequestContextUtils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Sends a failed form submission back to the SAME form with the error(s) shown inside it and the
 * user's entries refilled (see static/js/toast.js and templates/fragments/form-errors.html).
 *
 * Use in a POST handler: {@code return FormErrors.back("Message");} or
 * {@code return FormErrors.back("fieldName", "Message");} or {@code return FormErrors.back(bindingResult);}
 */
public final class FormErrors {

	private static final ObjectMapper JSON = new ObjectMapper();

	private FormErrors() {
	}

	public static String back(String message) {
		return back(null, message);
	}

	public static String back(String field, String message) {
		return redirect(List.of(error(field, message)));
	}

	/** Send the user to another page (where they can fix the cause) with a notice shown in its form. */
	public static String to(String url, String message) {
		HttpServletRequest request = ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes())
				.getRequest();
		try {
			var flash = RequestContextUtils.getOutputFlashMap(request);
			flash.put("formErrorsJson", JSON.writeValueAsString(List.of(error(null, message))));
			flash.put("formValuesJson", "{}");
			flash.put("formErrorsTitle", "Before you continue");
		} catch (JsonProcessingException e) {
			// redirect without the notice
		}
		return "redirect:" + url;
	}

	public static String back(BindingResult result) {
		List<Map<String, String>> errors = new ArrayList<>();
		for (FieldError fe : result.getFieldErrors()) {
			errors.add(error(fe.getField(), fe.getDefaultMessage()));
		}
		for (ObjectError ge : result.getGlobalErrors()) {
			errors.add(error(null, ge.getDefaultMessage()));
		}
		if (errors.isEmpty()) {
			errors.add(error(null, "Please check the form and try again."));
		}
		return redirect(errors);
	}

	/** For use outside a controller (interceptors/filters): redirect straight back with field errors. */
	public static void backNow(HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response,
			List<Map<String, String>> errors) throws java.io.IOException {
		String path = returnPath(request);
		var flash = new org.springframework.web.servlet.FlashMap();
		fill(flash, request, errors);
		flash.setTargetRequestPath(path.contains("?") ? path.substring(0, path.indexOf('?')) : path);
		RequestContextUtils.getFlashMapManager(request).saveOutputFlashMap(flash, request, response);
		response.sendRedirect(request.getContextPath() + path);
	}

	public static Map<String, String> error(String field, String message) {
		Map<String, String> m = new LinkedHashMap<>();
		m.put("field", field == null ? "" : field);
		m.put("message", message == null ? "Invalid value." : message);
		return m;
	}

	private static String redirect(List<Map<String, String>> errors) {
		HttpServletRequest request = ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes())
				.getRequest();

		fill(RequestContextUtils.getOutputFlashMap(request), request, errors);
		return "redirect:" + returnPath(request);
	}

	private static void fill(java.util.Map<String, Object> flash, HttpServletRequest request,
			List<Map<String, String>> errors) {
		Map<String, List<String>> values = new LinkedHashMap<>();
		request.getParameterMap().forEach((name, vals) -> {
			String n = name.toLowerCase();
			if (n.equals("_csrf") || n.contains("password")) {
				return; // never echo secrets back
			}
			values.put(name, List.of(vals));
		});
		try {
			flash.put("formErrorsJson", JSON.writeValueAsString(errors));
			flash.put("formValuesJson", JSON.writeValueAsString(values));
		} catch (JsonProcessingException e) {
			// redirect without the extras
		}
	}

	/** The form page the user came from (same-site Referer), else the URL that was posted to. */
	private static String returnPath(HttpServletRequest request) {
		String referer = request.getHeader("Referer");
		if (referer != null) {
			try {
				URI u = URI.create(referer);
				if (u.getHost() != null && u.getHost().equalsIgnoreCase(request.getServerName())
						&& u.getRawPath() != null && !u.getRawPath().isEmpty()) {
					return u.getRawPath() + (u.getRawQuery() != null ? "?" + u.getRawQuery() : "");
				}
			} catch (IllegalArgumentException ignored) {
				// use request URI below
			}
		}
		return request.getRequestURI();
	}
}
