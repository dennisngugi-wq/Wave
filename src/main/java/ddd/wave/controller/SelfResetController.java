package ddd.wave.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.service.MailService;
import ddd.wave.service.SelfServiceReset;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** "Forgot password?": ask for a link by email, then choose a new password from it. No sign-in needed. */
@Controller
public class SelfResetController {

	private final SelfServiceReset reset;
	private final MailService mail;

	public SelfResetController(SelfServiceReset reset, MailService mail) {
		this.reset = reset;
		this.mail = mail;
	}

	private static void noCache(HttpServletResponse r) {
		r.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
		r.setHeader("Pragma", "no-cache");
		r.setHeader("Referrer-Policy", "no-referrer"); // the link carries the token
	}

	@GetMapping("/forgot-password")
	public String form(Model model, HttpServletResponse response) {
		noCache(response);
		model.addAttribute("emailOn", mail.isEnabled());
		return "forgot-password";
	}

	@PostMapping("/forgot-password")
	public String ask(@RequestParam(required = false) String identifier, HttpServletRequest request, Model model,
			HttpServletResponse response) {
		noCache(response);
		String base = request.getRequestURL().toString().replace(request.getRequestURI(), request.getContextPath());
		String problem = reset.request(identifier, request.getRemoteAddr(), base);
		model.addAttribute("emailOn", mail.isEnabled());
		if (problem != null) {
			model.addAttribute("problem", problem);
			model.addAttribute("waveNotice", problem);
			model.addAttribute("waveNoticeType", "error");
			model.addAttribute("identifier", identifier == null ? "" : identifier.trim());
			return "forgot-password";
		}
		model.addAttribute("sent", true);
		model.addAttribute("minutes", SelfServiceReset.VALID_MINUTES);
		return "forgot-password";
	}

	@GetMapping("/reset-password")
	public String choose(@RequestParam(required = false) String token, Model model, HttpServletResponse response) {
		noCache(response);
		var who = reset.whoseLink(token);
		model.addAttribute("valid", who != null);
		if (who != null) {
			model.addAttribute("token", token);
			model.addAttribute("username", who.getUsername());
		}
		return "reset-password";
	}

	@PostMapping("/reset-password")
	public String save(@RequestParam String token, @RequestParam String password, @RequestParam String confirm, Model model,
			HttpServletResponse response, RedirectAttributes ra) {
		noCache(response);
		String problem = reset.complete(token, password, confirm);
		if (problem == null) {
			ra.addFlashAttribute("waveNotice", "Your password was changed. Sign in with the new password.");
			ra.addFlashAttribute("waveNoticeType", "success");
			return "redirect:/";
		}
		var who = reset.whoseLink(token);
		model.addAttribute("valid", who != null);
		if (who != null) {
			model.addAttribute("token", token);
			model.addAttribute("username", who.getUsername());
		}
		model.addAttribute("problem", problem);
		model.addAttribute("waveNotice", problem);
		model.addAttribute("waveNoticeType", "error");
		return "reset-password";
	}
}
