package ddd.wave.security;

import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.core.env.Environment;
import org.springframework.http.ResponseCookie;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.saml2.provider.service.authentication.AbstractSaml2AuthenticationRequest;
import org.springframework.security.saml2.provider.service.registration.InMemoryRelyingPartyRegistrationRepository;
import org.springframework.security.saml2.provider.service.registration.RelyingPartyRegistration;
import org.springframework.security.saml2.provider.service.registration.RelyingPartyRegistrations;
import org.springframework.security.saml2.provider.service.web.Saml2AuthenticationRequestRepository;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Sign in with Google through SAML, for people who already have an active WAVE account with that email address. Off
 * unless wave.saml.metadata (Google's metadata file) and wave.saml.base-url (the https address of WAVE) are set.
 */
@Component
public class SamlSignIn {

	private final RelyingPartyRegistration google;
	private final GoogleSignIn accounts;

	public SamlSignIn(Environment env, GoogleSignIn accounts) {
		this.accounts = accounts;
		String metadata = env.getProperty("wave.saml.metadata", "").trim();
		String base = env.getProperty("wave.saml.base-url", "").trim().replaceAll("/+$", "");
		this.google = metadata.isEmpty() || base.isEmpty() ? null
				: RelyingPartyRegistrations.fromMetadataLocation(metadata).registrationId("google")
						.entityId(base + "/saml2/service-provider-metadata/google")
						.assertionConsumerServiceLocation(base + "/login/saml2/sso/google").build();
	}

	public boolean enabled() {
		return google != null;
	}

	/** Spring Security looks this up as a bean; without it the request is kept in the session and Google's answer is lost. */
	@org.springframework.context.annotation.Bean
	Saml2AuthenticationRequestRepository<AbstractSaml2AuthenticationRequest> samlPendingRequests() {
		return new PendingRequests(google != null && URI.create(google.getAssertionConsumerServiceLocation()).getScheme().equals("https"));
	}

	public void configure(HttpSecurity http) throws Exception {
		if (google == null) return;
		var repository = new InMemoryRelyingPartyRegistrationRepository(google);
		http.saml2Login(s -> s.loginPage("/").relyingPartyRegistrationRepository(repository)
				.successHandler((req, res, who) -> accounts.admit(req, res, who.getName()))
				.failureHandler((req, res, e) -> accounts.refuse(req, res, null, "Google SAML: " + e.getMessage())));
	}

	/**
	 * Requests waiting for Google's answer. The answer is a POST from another site, which does not carry the normal
	 * session cookie, so each browser gets a short-lived cookie of its own that may cross sites.
	 */
	static class PendingRequests implements Saml2AuthenticationRequestRepository<AbstractSaml2AuthenticationRequest> {

		private static final String COOKIE = "waveSaml";
		private static final Duration LIFE = Duration.ofMinutes(10);

		private record Waiting(AbstractSaml2AuthenticationRequest request, long until) {
		}

		private final ConcurrentHashMap<String, Waiting> waiting = new ConcurrentHashMap<>();
		private final boolean https;

		PendingRequests(boolean https) {
			this.https = https;
		}

		private static String id(HttpServletRequest request) {
			if (request.getCookies() != null) {
				for (Cookie c : request.getCookies()) {
					if (c.getName().equals(COOKIE)) return c.getValue();
				}
			}
			return null;
		}

		@Override
		public AbstractSaml2AuthenticationRequest loadAuthenticationRequest(HttpServletRequest request) {
			String id = id(request);
			Waiting w = id == null ? null : waiting.get(id);
			return w == null || w.until() < System.currentTimeMillis() ? null : w.request();
		}

		@Override
		public void saveAuthenticationRequest(AbstractSaml2AuthenticationRequest authn, HttpServletRequest request,
				HttpServletResponse response) {
			if (authn == null) {
				removeAuthenticationRequest(request, response);
				return;
			}
			long now = System.currentTimeMillis();
			waiting.values().removeIf(w -> w.until() < now);
			if (waiting.size() > 10_000) waiting.clear(); // anyone can start a sign-in, so the list is capped
			String id = UUID.randomUUID().toString();
			waiting.put(id, new Waiting(authn, now + LIFE.toMillis()));
			cookie(response, id, LIFE);
		}

		@Override
		public AbstractSaml2AuthenticationRequest removeAuthenticationRequest(HttpServletRequest request,
				HttpServletResponse response) {
			AbstractSaml2AuthenticationRequest found = loadAuthenticationRequest(request);
			String id = id(request);
			if (id != null) {
				waiting.remove(id);
				cookie(response, "", Duration.ZERO);
			}
			return found;
		}

		private void cookie(HttpServletResponse response, String value, Duration life) {
			response.addHeader("Set-Cookie", ResponseCookie.from(COOKIE, value).path("/").httpOnly(true).secure(https)
					.sameSite(https ? "None" : "Lax").maxAge(life).build().toString());
		}
	}
}
