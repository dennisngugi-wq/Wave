package ddd.wave.cluster;

import java.time.Duration;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/** Counters shared by all servers. If Redis cannot be reached, this server counts on its own rather than failing. */
public class RedisCounters implements SharedCounters {

	private static final Logger log = LoggerFactory.getLogger(RedisCounters.class);

	/** Count and set the expiry in one step, so a key can never be left without one. */
	private static final DefaultRedisScript<Long> ADD = new DefaultRedisScript<>(
			"local n = redis.call('INCR', KEYS[1]) if n == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end return n", Long.class);

	private final StringRedisTemplate redis;
	private final LocalCounters fallback = new LocalCounters();

	public RedisCounters(StringRedisTemplate redis) {
		this.redis = redis;
	}

	@Override
	public long increment(String key, Duration window) {
		try {
			return redis.execute(ADD, List.of("wave:count:" + key), String.valueOf(window.toMillis()));
		} catch (RuntimeException e) {
			log.warn("Redis unavailable, counting on this server only: {}", e.getMessage());
			return fallback.increment(key, window);
		}
	}

	@Override
	public long get(String key) {
		try {
			String v = redis.opsForValue().get("wave:count:" + key);
			return v == null ? 0 : Long.parseLong(v);
		} catch (RuntimeException e) {
			return fallback.get(key);
		}
	}

	@Override
	public void reset(String key) {
		fallback.reset(key);
		try {
			redis.delete("wave:count:" + key);
		} catch (RuntimeException e) {
			log.warn("Redis unavailable, could not reset a counter: {}", e.getMessage());
		}
	}
}
