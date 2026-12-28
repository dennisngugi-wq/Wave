package ddd.wave.config;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Logs every unhandled controller exception (with user, URL and stack trace) and shows the user a
 * message: the error page for normal requests, a JSON body (toasted by toast.js) for fetch/AJAX calls.
 */
@ControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	/** The live-updates stream reaching its time limit is normal: the browser connects again. */
	@ExceptionHandler(org.springframework.web.context.request.async.AsyncRequestTimeoutException.class)
	public void liveStreamEnded() {
	}

	@ExceptionHandler(AccessDeniedException.class)
	public void rethrowAccessDenied(AccessDeniedException e) {
		throw e; // let Spring Security produce its normal 403 handling
	}

	/** A missing page is a normal 404, shown with the signed-in person's own menu. */
	@ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
	public void notFound(jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
		response.sendError(HttpStatus.NOT_FOUND.value());
	}

	/** A live-updates tab was closed or reloaded: nothing went wrong, so nothing to log or show. */
	@ExceptionHandler(org.springframework.web.context.request.async.AsyncRequestNotUsableException.class)
	public void clientLeft() {
	}

	@ExceptionHandler(Exception.class)
	public Object handle(Exception e, HttpServletRequest request, Model model) {
		String user = request.getUserPrincipal() != null ? request.getUserPrincipal().getName() : "anonymous";
		log.error("Unhandled error for user={} {} {}", user, request.getMethod(), request.getRequestURI(), e);

		String message = "Something went wrong while processing your request. Please try again; "
				+ "if it keeps happening, contact support.";
		String accept = request.getHeader("Accept");
		boolean ajax = "XMLHttpRequest".equals(request.getHeader("X-Requested-With"))
				|| (accept != null && accept.contains("application/json") && !accept.contains("text/html"));
		if (ajax) {
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("message", message));
		}
		model.addAttribute("message", message);
		return "error";
	}
}
