package ddd.wave.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

	@Autowired
	private OfficeGuard officeGuard;

	@Autowired
	private RequiredFieldsInterceptor requiredFieldsInterceptor;

	@Autowired
	private BackAfterChangeInterceptor backAfterChangeInterceptor;

	@Autowired
	private AccessInterceptor accessInterceptor;

	@Autowired
	private PhoneBlockInterceptor phoneBlockInterceptor;

	@Autowired
	private ddd.wave.activity.ActivityInterceptor activityInterceptor;

	/** Style sheets, scripts, fonts and pictures: no user checks are needed to send them. */
	private static final String[] STATIC = { "/css/**", "/js/**", "/images/**", "/vendor/**", "/static/**", "/favicon*", "/error" };

	@Autowired
	private jakarta.persistence.EntityManagerFactory entityManagerFactory;

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		// Keep a database session open for the whole page (templates read lazy data), but NOT for the live-updates
		// stream: it stays open for minutes, and each one would hold a pooled connection until the pool ran dry.
		var session = new org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor();
		session.setEntityManagerFactory(entityManagerFactory);
		registry.addWebRequestInterceptor(session).excludePathPatterns("/live");
		forgetBadgesAfterChanges(registry);
		registry.addInterceptor(phoneBlockInterceptor).excludePathPatterns(STATIC);
		registry.addInterceptor(accessInterceptor).excludePathPatterns(STATIC); // first: nothing else runs for a refused request
		registry.addInterceptor(officeGuard).excludePathPatterns(STATIC); // other offices: read only or hidden
		registry.addInterceptor(requiredFieldsInterceptor).excludePathPatterns(STATIC);
		registry.addInterceptor(backAfterChangeInterceptor).excludePathPatterns(STATIC);
		registry.addInterceptor(activityInterceptor).excludePathPatterns(STATIC);
	}

	/**
	 * Browsers keep every file for a year, so a page view asks for the page only. Libraries never change under the same
	 * name; WAVE's own files get a fingerprint of their content in the address (made by @{...} links), so an update is
	 * fetched at once.
	 */
	@Override
	public void addResourceHandlers(org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry registry) {
		var year = org.springframework.http.CacheControl.maxAge(365, java.util.concurrent.TimeUnit.DAYS).cachePublic().immutable();
		registry.addResourceHandler("/vendor/**").addResourceLocations("classpath:/static/vendor/").setCacheControl(year);
		for (String dir : new String[] { "css", "js", "images" }) {
			registry.addResourceHandler("/" + dir + "/**").addResourceLocations("classpath:/static/" + dir + "/")
					.setCacheControl(year).resourceChain(true)
					.addResolver(new org.springframework.web.servlet.resource.VersionResourceResolver().addContentVersionStrategy("/**"))
					.addTransformer(new org.springframework.web.servlet.resource.CssLinkResourceTransformer());
		}
	}

	/** Puts the fingerprint into the addresses the pages print. */
	@org.springframework.context.annotation.Bean
	org.springframework.web.servlet.resource.ResourceUrlEncodingFilter resourceUrlEncodingFilter() {
		return new org.springframework.web.servlet.resource.ResourceUrlEncodingFilter();
	}

	@Autowired
	private org.springframework.cache.CacheManager caches;

	/** Anything that changes data empties the cached menu counts and bell, so they are never stale after an action. */
	private void forgetBadgesAfterChanges(InterceptorRegistry registry) {
		registry.addInterceptor(new org.springframework.web.servlet.HandlerInterceptor() {
			@Override
			public void afterCompletion(jakarta.servlet.http.HttpServletRequest request,
					jakarta.servlet.http.HttpServletResponse response, Object handler, Exception ex) {
				if (!"GET".equals(request.getMethod()) && !"HEAD".equals(request.getMethod())) {
					var badges = caches.getCache("badges");
					if (badges != null) badges.clear();
				}
			}
		}).excludePathPatterns(STATIC).excludePathPatterns("/live/**");
	}
}
