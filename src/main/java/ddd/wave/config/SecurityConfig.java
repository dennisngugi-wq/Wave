package ddd.wave.config;

import org.springframework.beans.factory.annotation.Autowired;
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

	@Autowired
	private CustomUserDetailsService userDetailsService;

	@Bean
	public BCryptPasswordEncoder bCryptPasswordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		http.csrf().and().authorizeRequests()
				.requestMatchers("/css/**", "/js/**", "/images/**", "/static/**", "/login", "/", "/about-us",
						"/recover-password/**", "/dashboard/**", "/changePassword")
				.permitAll() // Permit public resources
				.requestMatchers("/superadmin/**").hasRole("SUPERADMIN").requestMatchers("/admin/**").hasRole("ADMIN")
				.requestMatchers("/project-manager/**").hasAnyRole("MANAGER","ADMIN").requestMatchers("/supervisor/**")
				.hasAnyRole("SUPERVISOR", "ADMIN", "MANAGER").requestMatchers("/employee/**")
				.hasAnyRole("EMPLOYEE", "SOLUTIONS").requestMatchers("/solutions-manager/**").hasRole("SOLUTIONS")
				.requestMatchers("/user/**").hasRole("USER")

				.anyRequest().authenticated() // All other URLs require authentication
				.and().formLogin().loginPage("/") // Custom login page
				.loginProcessingUrl("/login") // where to POST credentials
				.defaultSuccessUrl("/dashboard", true) // Redirect to homepage on successful login
				.failureUrl("/?error=true") // Redirect on login for our case login method is "/" failure
				.permitAll().and().logout().logoutUrl("/logout").logoutSuccessUrl("/") // Redirect to homepage after
																						// logout

				.invalidateHttpSession(true).deleteCookies("JSESSIONID").permitAll();

		return http.build();
	}

	@Bean
	public AuthenticationManager authenticationManager(HttpSecurity http) throws Exception {
		return http.getSharedObject(AuthenticationManagerBuilder.class).userDetailsService(userDetailsService)
				.passwordEncoder(bCryptPasswordEncoder()).and().build();
	}
}
