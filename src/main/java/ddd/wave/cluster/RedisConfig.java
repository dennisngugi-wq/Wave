package ddd.wave.cluster;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.data.redis.LettuceClientConfigurationBuilderCustomizer;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.SimpleCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.session.data.redis.config.annotation.web.http.EnableRedisHttpSession;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;

import ddd.wave.service.LiveHub;
import ddd.wave.service.SettingsService;

/**
 * For two or more servers behind a load balancer (wave.redis.enabled=true): sign-ins, caches and login counters are
 * shared, and a live message or a changed setting on one server reaches the others.
 */
@Configuration
@EnableCaching
@EnableRedisHttpSession(maxInactiveIntervalInSeconds = 30 * 60, redisNamespace = "wave:session")
@ConditionalOnProperty(name = "wave.redis.enabled", havingValue = "true")
public class RedisConfig implements CachingConfigurer {

	private static final Logger log = LoggerFactory.getLogger(RedisConfig.class);
	private static final String LIVE = "wave:live", SETTINGS = "wave:settings";

	/** Give up on Redis quickly: the default of a minute per command leaves every page hanging when it is down. */
	@Bean
	LettuceClientConfigurationBuilderCustomizer redisTimeouts() {
		return b -> b.commandTimeout(Duration.ofSeconds(2)).clientOptions(ClientOptions.builder()
				.disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
				.socketOptions(SocketOptions.builder().connectTimeout(Duration.ofSeconds(2)).build()).build());
	}

	@Bean
	SharedCounters sharedCounters(StringRedisTemplate redis) {
		return new RedisCounters(redis);
	}

	@Bean
	CacheManager cacheManager(RedisConnectionFactory factory) {
		return RedisCacheManager.builder(factory)
				.cacheDefaults(RedisCacheConfiguration.defaultCacheConfig().entryTtl(Duration.ofSeconds(60))
						.prefixCacheNameWith("wave:cache:"))
				.build();
	}

	/** A cache that cannot be reached is skipped: the database answers instead. */
	@Override
	public CacheErrorHandler errorHandler() {
		return new SimpleCacheErrorHandler() {
			@Override
			public void handleCacheGetError(RuntimeException e, org.springframework.cache.Cache cache, Object key) {
				log.warn("Cache read failed: {}", e.getMessage());
			}

			@Override
			public void handleCachePutError(RuntimeException e, org.springframework.cache.Cache cache, Object key, Object value) {
				log.warn("Cache write failed: {}", e.getMessage());
			}
		};
	}

	@Bean
	RedisMessageListenerContainer waveListeners(RedisConnectionFactory factory, StringRedisTemplate redis, LiveHub live,
			SettingsService settings) {
		ObjectMapper json = new ObjectMapper().findAndRegisterModules();
		live.relayThrough((userId, event, data) -> {
			try {
				redis.convertAndSend(LIVE, json.writeValueAsString(Map.of("user", userId, "event", event, "data", data)));
			} catch (Exception e) {
				log.warn("Live message not shared with other servers: {}", e.getMessage());
				live.deliver(userId, event, data);
			}
		});
		settings.onChange(() -> redis.convertAndSend(SETTINGS, "changed"));

		var container = new RedisMessageListenerContainer();
		container.setConnectionFactory(factory);
		container.addMessageListener((message, pattern) -> {
			try {
				var n = json.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
				live.deliver(n.get("user").asLong(), n.get("event").asText(), n.get("data"));
			} catch (Exception e) {
				log.warn("Unreadable live message: {}", e.getMessage());
			}
		}, new ChannelTopic(LIVE));
		container.addMessageListener((message, pattern) -> settings.forget(), new ChannelTopic(SETTINGS));
		return container;
	}
}
