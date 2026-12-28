package ddd.wave.cluster;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

/** Without Redis (the default): counters and caches live in this server's memory, sessions in Tomcat. */
@Configuration
@EnableCaching
@ConditionalOnProperty(name = "wave.redis.enabled", havingValue = "false", matchIfMissing = true)
public class SingleServerConfig {

	private final ConcurrentMapCacheManager caches = new ConcurrentMapCacheManager();

	@Bean
	SharedCounters sharedCounters() {
		return new LocalCounters();
	}

	@Bean
	CacheManager cacheManager() {
		return caches;
	}

	/** Cached values are at most a minute old. */
	@Scheduled(fixedDelay = 60_000)
	void expire() {
		caches.getCacheNames().forEach(n -> caches.getCache(n).clear());
	}
}
