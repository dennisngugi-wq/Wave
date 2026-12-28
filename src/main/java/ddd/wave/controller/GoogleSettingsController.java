package ddd.wave.controller;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import ddd.wave.security.GoogleSignIn;
import ddd.wave.service.SettingsService;

/** Where admins, managers and super admins put the Google sign-in keys. The secret is stored encrypted and never shown. */
@Controller
public class GoogleSettingsController {

	private final SettingsService settings;
	private final GoogleSignIn google;

	public GoogleSettingsController(SettingsService settings, GoogleSignIn google) {
		this.settings = settings;
		this.google = google;
	}

	@GetMapping("/settings/google")
	public String page(Model model) {
		model.addAttribute("clientId", google.clientId());
		model.addAttribute("on", google.enabled());
		model.addAttribute("secretSaved", settings.isSet("google.client-secret"));
		model.addAttribute("redirectUri",
				ServletUriComponentsBuilder.fromCurrentContextPath().path("/login/oauth2/code/google").toUriString());
		return "settings-google";
	}

	@PostMapping("/settings/google")
	public String save(@RequestParam String clientId, @RequestParam(required = false) String clientSecret,
			Authentication auth, RedirectAttributes ra) {
		String id = clientId.trim();
		String secret = clientSecret == null ? "" : clientSecret.trim();
		String problem = null;
		if (!id.matches("^[A-Za-z0-9._-]{5,200}$")) problem = "Paste the client ID exactly as Google shows it.";
		// A saved secret belongs to one client ID: a different ID needs its own.
		else if (secret.isEmpty() && !id.equals(google.clientId())) problem = "Paste the client secret for this client ID.";
		if (problem == null) {
			settings.set("google.client-id", id, auth.getName());
			settings.setSecret("google.client-secret", secret, auth.getName());
		}
		ra.addFlashAttribute("waveNotice", problem == null ? "Google sign-in keys saved." : problem);
		ra.addFlashAttribute("waveNoticeType", problem == null ? "success" : "error");
		return "redirect:/settings/google";
	}

	@PostMapping("/settings/google/remove")
	public String remove(RedirectAttributes ra) {
		settings.clear("google.client-id");
		settings.clear("google.client-secret");
		ra.addFlashAttribute("waveNotice", "The saved Google keys were removed.");
		return "redirect:/settings/google";
	}
}
