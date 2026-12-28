package ddd.wave.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

import ddd.wave.controller.service.CustomUserDetailsService;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

	// Set app.remember-me.key in application.properties (long random string) for production.
	@Value("${app.remember-me.key:change-this-wave-remember-me-key}")
	private String rememberMeKey;

	@Autowired
	private CustomUserDetailsService userDetailsService;

	@Autowired
	private ddd.wave.security.LoginGuard loginGuard;

	@Autowired
	private ddd.wave.activity.ActivityLogService activity;

	@Autowired
	private ddd.wave.security.GoogleSignIn googleSignIn;

	@Autowired
	private ddd.wave.security.SamlSignIn samlSignIn;

	/** One token checker per Google client id: Spring's own remembers the first id for ever. */
	@Bean
	public org.springframework.security.oauth2.jwt.JwtDecoderFactory<org.springframework.security.oauth2.client.registration.ClientRegistration> idTokenDecoders() {
		var byClient = new java.util.concurrent.ConcurrentHashMap<String, org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenDecoderFactory>();
		return reg -> byClient.computeIfAbsent(reg.getClientId(),
				k -> new org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenDecoderFactory()).createDecoder(reg);
	}

	@Bean
	public BCryptPasswordEncoder bCryptPasswordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		var guard = new ddd.wave.security.LoginGuardFilter(loginGuard, activity, rememberMeKey);

		http.csrf().and().authorizeRequests()
				// The second half of a request already let in (the live-updates stream ending or timing out). Checking it
				// again fails after the headers have gone, which only fills the log with "Access is denied".
				.requestMatchers(new org.springframework.security.web.util.matcher.DispatcherTypeRequestMatcher(jakarta.servlet.DispatcherType.ASYNC))
				.permitAll()
				.requestMatchers("/css/**", "/js/**", "/images/**", "/vendor/**", "/static/**", "/login", "/", "/about-us",
						"/forgot-password", "/reset-password", "/oauth2/**", "/login/oauth2/**", "/saml2/**", "/login/saml2/**", "/dashboard/**", "/approvals/act/**")
				.permitAll() // Permit public resources
				.requestMatchers("/manage/**").hasAnyRole("ADMIN", "SUPERADMIN", "SUPERVISOR", "MANAGER")
				.requestMatchers("/project-manager/pull-*-reports", "/project-manager/request-*-reports",
						"/project-manager/*-reports-status/**", "/project-manager/download-*-report/**")
				.hasAnyRole("MANAGER", "ADMIN", "SUPERADMIN", "SUPERVISOR")
				// Managers and office supervisors may propose new work (it waits for an admin); the controller checks which supervisors.
				.requestMatchers("/admin/add-project", "/admin/add-task", "/admin/add-subtask", "/admin/add-client",
						"/admin/edit-project/*", "/admin/edit-task/*", "/admin/edit-subtask/*",
						"/admin/assign-employees/*", "/admin/assign-supervisors/*").hasAnyRole("ADMIN", "SUPERADMIN", "MANAGER", "SUPERVISOR")
				.requestMatchers(org.springframework.http.HttpMethod.GET, "/approvals").hasAnyRole("ADMIN", "SUPERADMIN", "MANAGER", "SUPERVISOR", "SOLUTIONS")
				.requestMatchers("/approvals", "/approvals/*/*").hasAnyRole("ADMIN", "SUPERADMIN", "MANAGER", "SOLUTIONS", "SUPERVISOR")
				.requestMatchers("/qa", "/qa/**").hasAnyRole("ADMIN", "SUPERADMIN", "MANAGER", "SUPERVISOR")
				// Sent emails: supervisors see their own. Email wording: managers too. Everything else in Settings: admins.
				.requestMatchers("/settings/email/activity").hasAnyRole("ADMIN", "SUPERADMIN", "SOLUTIONS", "MANAGER", "SUPERVISOR")
				.requestMatchers("/settings/email/templates", "/settings/email/templates/**").hasAnyRole("ADMIN", "SUPERADMIN", "SOLUTIONS", "MANAGER")
				// The mail account: whoever sets the server receives the saved password, so only a Super Admin may change it
				// (SettingsController lets admins send a test, using what is saved and nothing from the form).
				.requestMatchers(org.springframework.http.HttpMethod.POST, "/settings/email/forget-password").hasRole("SUPERADMIN")
				.requestMatchers("/settings/google", "/settings/google/**").hasAnyRole("ADMIN", "SUPERADMIN", "MANAGER")
				.requestMatchers("/settings", "/settings/**").hasAnyRole("ADMIN", "SUPERADMIN", "SOLUTIONS")
				.requestMatchers("/people/**", "/messages/**").hasAnyRole("ADMIN", "SUPERADMIN", "MANAGER", "SUPERVISOR")
				.requestMatchers("/superadmin/logs/**").hasRole("SUPERADMIN").requestMatchers("/superadmin/**").hasAnyRole("SUPERADMIN", "SOLUTIONS").requestMatchers("/admin/logs", "/admin/logs/export").hasAnyRole("ADMIN", "SUPERADMIN", "DIRECTOR").requestMatchers("/admin/**").hasAnyRole("ADMIN", "SUPERADMIN")
				.requestMatchers("/scores").hasAnyRole("EMPLOYEE", "SUPERVISOR", "MANAGER", "ADMIN", "SUPERADMIN")
				.requestMatchers("/backfill", "/backfill/**").hasAnyRole("EMPLOYEE", "SUPERVISOR", "MANAGER", "ADMIN", "SUPERADMIN")
				.requestMatchers("/project-page/**").hasAnyRole("MANAGER", "ADMIN", "SUPERADMIN", "SOLUTIONS", "DIRECTOR", "CLIENT")
				.requestMatchers("/staff", "/staff/**").hasAnyRole("HR", "DIRECTOR", "ADMIN", "SUPERADMIN")
				.requestMatchers("/my-projects").hasAnyRole("DIRECTOR", "CLIENT", "MANAGER", "SOLUTIONS", "ADMIN", "SUPERADMIN")
				.requestMatchers("/project-manager/**").hasAnyRole("MANAGER","ADMIN","SUPERADMIN").requestMatchers("/supervisor/**")
				.hasAnyRole("SUPERVISOR", "ADMIN", "MANAGER", "SUPERADMIN").requestMatchers("/employee/**")
				.hasAnyRole("EMPLOYEE", "SOLUTIONS").requestMatchers("/solutions-manager/**").hasAnyRole("SOLUTIONS", "SUPERADMIN")
				.requestMatchers("/user/**").hasRole("USER")

				.anyRequest().authenticated() // All other URLs require authentication
				.and().exceptionHandling().accessDeniedHandler(new FriendlyAccessDeniedHandler(activity))
				.and().formLogin().loginPage("/") // Custom login page
				.loginProcessingUrl("/login") // where to POST credentials
				.successHandler((req, res, auth) -> { // back to a review link that asked for sign-in, else the dashboard
					String browser = guard.browserId(req);
					loginGuard.succeeded(new ddd.wave.security.LoginGuard.Attempt(req.getParameter("username"), browser, req.getRemoteAddr()));
					activity.record(auth.getName(), "Signed in", null, true, req.getRemoteAddr(), browser);
					var cache = new org.springframework.security.web.savedrequest.HttpSessionRequestCache();
					var saved = cache.getRequest(req, res);
					String target = "/dashboard";
					if (saved != null) {
						try {
							var u = java.net.URI.create(saved.getRedirectUrl());
							String p = u.getPath();
							if ("GET".equals(saved.getMethod()) && p != null && (p.equals("/approvals") || p.equals("/inbox")))
							{
								String q = u.getRawQuery() == null ? "" : u.getRawQuery().replaceAll("(^|&)continue(=[^&]*)?", "").replaceFirst("^&", "");
								target = p + (q.isEmpty() ? "" : "?" + q);
							}
						} catch (RuntimeException ignored) {
						}
						cache.removeRequest(req, res);
					}
					res.sendRedirect(req.getContextPath() + target);
				})
				.failureHandler((req, res, ex) -> {
					String browser = guard.browserId(req);
					var attempt = new ddd.wave.security.LoginGuard.Attempt(req.getParameter("username"), browser, req.getRemoteAddr());
					loginGuard.failed(attempt);
					activity.record(attempt.username(), "Sign-in failed", null, false, req.getRemoteAddr(), browser);
					res.sendRedirect(req.getContextPath() + "/?error=true");
				})
				.permitAll().and().rememberMe().key(rememberMeKey).userDetailsService(userDetailsService)
				.rememberMeParameter("remember-me").tokenValiditySeconds(14 * 24 * 60 * 60) // 14 days
				.and().logout().logoutUrl("/logout").logoutSuccessUrl("/")
				.addLogoutHandler((req, res, auth) -> {
					if (auth != null) activity.record(auth.getName(), "Signed out", null, true, req.getRemoteAddr(), guard.browserId(req));
				}) // Redirect to homepage after
																						// logout

				.invalidateHttpSession(true).deleteCookies("JSESSIONID", "remember-me").permitAll();

		// Runs after the session / remember-me login is known, before a new login is processed.
		http.addFilterBefore(new AlreadySignedInFilter(), org.springframework.security.web.csrf.CsrfFilter.class);

		googleSignIn.configure(http);
		samlSignIn.configure(http);

		// Login limits: after the CSRF check, before any password is looked at.
		http.addFilterBefore(guard, org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class);

		return http.build();
	}

	@Bean
	public AuthenticationManager authenticationManager(HttpSecurity http) throws Exception {
		return http.getSharedObject(AuthenticationManagerBuilder.class).userDetailsService(userDetailsService)
				.passwordEncoder(bCryptPasswordEncoder()).and().build();
	}
}
