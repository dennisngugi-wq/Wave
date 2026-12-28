package ddd.wave.security;

import java.util.Optional;

import org.springframework.core.env.Environment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Component;

import ddd.wave.activity.ActivityLogService;
import ddd.wave.controller.service.CustomUserDetailsService;
import ddd.wave.entity.User;
import ddd.wave.repo.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * "Sign in with Google", only for people who already have an active WAVE account with that email address. Google never
 * creates an account here. Off unless wave.google.client-id and wave.google.client-secret are set.
 */
@Component
public class GoogleSignIn {

	/** Set on the session of someone who came in through Google: they have no password they need to replace. */
	public static final String SESSION = "waveGoogle";

	private final Environment env;
	private final ddd.wave.service.SettingsService settings;
	private final UserRepository users;
	private final CustomUserDetailsService details;
	private final ActivityLogService activity;

	public GoogleSignIn(Environment env, ddd.wave.service.SettingsService settings, UserRepository users,
			CustomUserDetailsService details, ActivityLogService activity) {
		this.env = env;
		this.settings = settings;
		this.users = users;
		this.details = details;
		this.activity = activity;
	}

	/** The keys saved on the Google sign-in page; otherwise the ones in application.properties. */
	public String clientId() {
		return settings.get("google.client-id", env.getProperty("wave.google.client-id", "")).trim();
	}

	private String clientSecret() {
		String saved = settings.secret("google.client-secret");
		return saved != null && !saved.isBlank() ? saved : env.getProperty("wave.google.client-secret", "").trim();
	}

	public boolean enabled() {
		return !clientId().isEmpty() && !clientSecret().isEmpty();
	}

	/** Read each time, so new keys work without a restart. */
	private ClientRegistration registration(String id) {
		if (!"google".equals(id) || !enabled()) return null;
		ClientRegistration.Builder google = CommonOAuth2Provider.GOOGLE.getBuilder("google").clientId(clientId())
				.clientSecret(clientSecret());
		// Google's own addresses, replaceable so the sign-in can be tested against a stand-in.
		override("wave.google.authorization-uri", google::authorizationUri);
		override("wave.google.token-uri", google::tokenUri);
		override("wave.google.jwk-set-uri", google::jwkSetUri);
		override("wave.google.user-info-uri", google::userInfoUri);
		override("wave.google.issuer-uri", google::issuerUri);
		return google.build();
	}

	public void configure(HttpSecurity http) throws Exception {
		http.oauth2Login(o -> o.loginPage("/")
				.clientRegistrationRepository(this::registration)
				.successHandler(this::signedIn)
				.failureHandler((req, res, e) -> {
					// Someone merely opened the return address: not a sign-in attempt, so leave their session alone.
					if (req.getParameter("code") == null && req.getParameter("error") == null)
						res.sendRedirect(req.getContextPath() + "/dashboard");
					else refuse(req, res, null, "Google sign-in was not completed");
				}));
	}

	private void override(String key, java.util.function.Consumer<String> set) {
		String v = env.getProperty(key);
		if (v != null && !v.isBlank()) set.accept(v);
	}

	/** Google has confirmed who they are; now find the WAVE account, or turn them away. */
	private void signedIn(HttpServletRequest request, HttpServletResponse response, Authentication google) throws java.io.IOException {
		String email = null;
		if (google.getPrincipal() instanceof OidcUser u && Boolean.TRUE.equals(u.getEmailVerified())) email = u.getEmail();
		admit(request, response, email);
	}

	/** Signs in the active WAVE account with this address, however Google proved it; anyone else is turned away. */
	void admit(HttpServletRequest request, HttpServletResponse response, String email) throws java.io.IOException {
		Optional<User> account = email == null || email.isBlank() ? Optional.empty()
				: users.findByEmail(email).or(() -> users.findByUsername(email));
		if (account.isEmpty() || !account.get().isActive() || account.get().isArchived()) {
			refuse(request, response, email, "Google: no active WAVE account");
			return;
		}
		// From here on they are an ordinary WAVE session, with the account's own name and roles.
		var user = details.loadUserByUsername(account.get().getUsername());
		var context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
		SecurityContextHolder.setContext(context);
		request.changeSessionId();
		request.getSession().setAttribute(SESSION, true);
		new HttpSessionSecurityContextRepository().saveContext(context, request, response);
		activity.record(user.getUsername(), "Signed in", "with Google", true, request.getRemoteAddr(), null);
		response.sendRedirect(request.getContextPath() + "/dashboard");
	}

	void refuse(HttpServletRequest request, HttpServletResponse response, String email, String why) throws java.io.IOException {
		SecurityContextHolder.clearContext();
		var session = request.getSession(false);
		if (session != null) session.invalidate(); // nothing of the Google sign-in is kept
		activity.record(email, "Sign-in failed", why, false, request.getRemoteAddr(), null);
		response.sendRedirect(request.getContextPath() + "/?error=google");
	}
}
