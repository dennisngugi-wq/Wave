package ddd.wave.config;

import java.net.URI;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.support.RequestContextUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Replaces the separate "Done" page: after any change succeeds the person lands on a working page and the
 * result is shown as a toast. Saves that already redirect get a "saved" toast too.
 */
@Component
public class BackAfterChangeInterceptor implements HandlerInterceptor {

	/** Where to go after creating something; anything else returns to the page it came from. */
	private static final Map<String, String> LISTS = Map.of(
			"/admin/add-project", "/admin/view-all-projects",
			"/admin/clone-project", "/admin/view-all-projects",
			"/admin/batch-upload-projects", "/admin/view-all-projects",
			"/admin/add-task", "/admin/view-all-tasks",
			"/admin/add-subtask", "/admin/view-all-subtasks");

	@Override
	public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler, ModelAndView mv) {
		if (mv == null || mv.getViewName() == null) return;
		String uri = request.getRequestURI().substring(request.getContextPath().length());
		String view = mv.getViewName();

		if ("success".equals(view)) {
			Object message = mv.getModel().get("message");
			String target = LISTS.get(uri);
			if (uri.equals("/supervisor/add-employee")
					&& (request.isUserInRole("ADMIN") || request.isUserInRole("SUPERADMIN"))) {
				target = "/admin/view-all-employees";
			}
			if (target == null) target = cameFrom(request);
			if (target == null) target = "/dashboard";
			String text = message == null || "Operation successful".equals(message.toString())
					? saved(uri) : message.toString();
			notice(request, text);
			mv.getModel().clear();
			mv.setViewName("redirect:" + target);
		} else if ("POST".equals(request.getMethod()) && view.startsWith("redirect:")
				&& uri.matches("/(admin|superadmin|supervisor)/(add|edit)-.*")
				// a rejected form also redirects: it carries its errors, so no success message for it
				&& !RequestContextUtils.getOutputFlashMap(request).containsKey("formErrorsJson")) {
			notice(request, saved(uri));
		}
	}

	private static void notice(HttpServletRequest request, String message) {
		request.getSession().setAttribute("waveNotice", message);
		request.getSession().setAttribute("waveNoticeType", "success");
	}

	/** "/admin/add-project-manager" becomes "Project manager saved successfully". */
	private static String saved(String uri) {
		Matcher m = Pattern.compile("/(?:add|edit|clone|batch-upload)-([a-z-]+)").matcher(uri);
		if (!m.find()) return "Saved successfully";
		String name = m.group(1).replace('-', ' ');
		return Character.toUpperCase(name.charAt(0)) + name.substring(1) + " saved successfully";
	}

	/** The path of the page the request came from; only ever a path on this application. */
	private static String cameFrom(HttpServletRequest request) {
		String referer = request.getHeader("Referer");
		if (referer == null) return null;
		try {
			URI from = URI.create(referer);
			String path = from.getRawPath();
			if (path == null || !path.startsWith("/") || path.startsWith("//")) return null;
			return path + (from.getRawQuery() == null ? "" : "?" + from.getRawQuery());
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
