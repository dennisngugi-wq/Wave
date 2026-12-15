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

	@Bean
	public BCryptPasswordEncoder bCryptPasswordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		http.csrf().and().authorizeRequests()
				.requestMatchers("/css/**", "/js/**", "/images/**", "/vendor/**", "/static/**", "/login", "/", "/about-us",
						"/forgot-password", "/dashboard/**", "/approvals/act/**")
				.permitAll() // Permit public resources
				.requestMatchers("/manage/**").hasAnyRole("ADMIN", "SUPERADMIN", "SUPERVISOR")
				.requestMatchers("/project-manager/pull-*-reports", "/project-manager/request-*-reports",
						"/project-manager/*-reports-status/**", "/project-manager/download-*-report/**")
				.hasAnyRole("MANAGER", "ADMIN", "SUPERADMIN", "SUPERVISOR")
				// Managers and office supervisors may propose new work (it waits for an admin); the controller checks which supervisors.
				.requestMatchers("/admin/add-project", "/admin/add-task", "/admin/add-subtask", "/admin/add-client",
						"/admin/edit-project/*", "/admin/edit-task/*", "/admin/edit-subtask/*",
						"/admin/assign-employees/*", "/admin/assign-supervisors/*").hasAnyRole("ADMIN", "SUPERADMIN", "MANAGER", "SUPERVISOR")
				.requestMatchers(org.springframework.http.HttpMethod.GET, "/approvals").hasAnyRole("ADMIN", "SUPERADMIN", "MANAGER", "SUPERVISOR", "SOLUTIONS")
				.requestMatchers("/approvals", "/approvals/*/*").hasAnyRole("ADMIN", "SUPERADMIN", "MANAGER", "SOLUTIONS")
				.requestMatchers("/qa", "/qa/**").hasAnyRole("ADMIN", "SUPERADMIN", "MANAGER", "SUPERVISOR")
				// Sent emails: supervisors see their own. Email wording: managers too. Everything else in Settings: admins.
				.requestMatchers("/settings/email/activity").hasAnyRole("ADMIN", "SUPERADMIN", "SOLUTIONS", "MANAGER", "SUPERVISOR")
				.requestMatchers("/settings/email/templates", "/settings/email/templates/**").hasAnyRole("ADMIN", "SUPERADMIN", "SOLUTIONS", "MANAGER")
				.requestMatchers("/settings", "/settings/**").hasAnyRole("ADMIN", "SUPERADMIN", "SOLUTIONS")
				.requestMatchers("/people/**", "/messages/**").hasAnyRole("ADMIN", "SUPERADMIN", "MANAGER", "SUPERVISOR")
				.requestMatchers("/superadmin/**").hasRole("SUPERADMIN").requestMatchers("/admin/**").hasAnyRole("ADMIN", "SUPERADMIN")
				.requestMatchers("/project-manager/**").hasAnyRole("MANAGER","ADMIN","SUPERADMIN").requestMatchers("/supervisor/**")
				.hasAnyRole("SUPERVISOR", "ADMIN", "MANAGER", "SUPERADMIN").requestMatchers("/employee/**")
				.hasAnyRole("EMPLOYEE", "SOLUTIONS").requestMatchers("/solutions-manager/**").hasAnyRole("SOLUTIONS", "SUPERADMIN")
				.requestMatchers("/user/**").hasRole("USER")

				.anyRequest().authenticated() // All other URLs require authentication
				.and().exceptionHandling().accessDeniedHandler(new FriendlyAccessDeniedHandler())
				.and().formLogin().loginPage("/") // Custom login page
				.loginProcessingUrl("/login") // where to POST credentials
				.successHandler((req, res, auth) -> { // back to a review link that asked for sign-in, else the dashboard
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
				.failureUrl("/?error=true") // Redirect on login for our case login method is "/" failure
				.permitAll().and().rememberMe().key(rememberMeKey).userDetailsService(userDetailsService)
				.rememberMeParameter("remember-me").tokenValiditySeconds(14 * 24 * 60 * 60) // 14 days
				.and().logout().logoutUrl("/logout").logoutSuccessUrl("/") // Redirect to homepage after
																						// logout

				.invalidateHttpSession(true).deleteCookies("JSESSIONID", "remember-me").permitAll();

		// Runs after the session / remember-me login is known, before a new login is processed.
		http.addFilterBefore(new AlreadySignedInFilter(), org.springframework.security.web.csrf.CsrfFilter.class);

		return http.build();
	}

	@Bean
	public AuthenticationManager authenticationManager(HttpSecurity http) throws Exception {
		return http.getSharedObject(AuthenticationManagerBuilder.class).userDetailsService(userDetailsService)
				.passwordEncoder(bCryptPasswordEncoder()).and().build();
	}
}
