package ddd.wave.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

	@Autowired
	private RequiredFieldsInterceptor requiredFieldsInterceptor;

	@Autowired
	private BackAfterChangeInterceptor backAfterChangeInterceptor;

	@Autowired
	private AccessInterceptor accessInterceptor;

	@Autowired
	private PhoneBlockInterceptor phoneBlockInterceptor;

	/** Style sheets, scripts, fonts and pictures: no user checks are needed to send them. */
	private static final String[] STATIC = { "/css/**", "/js/**", "/images/**", "/vendor/**", "/static/**", "/favicon*", "/error" };

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(phoneBlockInterceptor).excludePathPatterns(STATIC);
		registry.addInterceptor(accessInterceptor).excludePathPatterns(STATIC); // first: nothing else runs for a refused request
		registry.addInterceptor(requiredFieldsInterceptor).excludePathPatterns(STATIC);
		registry.addInterceptor(backAfterChangeInterceptor).excludePathPatterns(STATIC);
	}

	/**
	 * Libraries (Bootstrap, icons, dropdowns, charts) are served by WAVE itself and never change under the same
	 * name, so browsers keep them for a year. WAVE's own scripts and styles are re-checked on each visit (a quick "not changed" answer), so an update shows at once.
	 */
	@Override
	public void addResourceHandlers(org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry registry) {
		registry.addResourceHandler("/vendor/**").addResourceLocations("classpath:/static/vendor/")
				.setCacheControl(org.springframework.http.CacheControl.maxAge(365, java.util.concurrent.TimeUnit.DAYS).cachePublic().immutable());
		registry.addResourceHandler("/css/**", "/js/**", "/images/**").addResourceLocations("classpath:/static/css/", "classpath:/static/js/", "classpath:/static/images/")
				.setCacheControl(org.springframework.http.CacheControl.noCache());
	}
}
