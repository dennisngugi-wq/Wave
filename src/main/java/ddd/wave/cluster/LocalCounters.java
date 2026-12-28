package ddd.wave.cluster;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Counters kept in this server's memory: right for a single server. */
public class LocalCounters implements SharedCounters {

	private record Count(long value, long until) {
	}

	private final Map<String, Count> counts = new ConcurrentHashMap<>();
	private volatile long nextSweep;

	@Override
	public long increment(String key, Duration window) {
		long now = System.currentTimeMillis();
		if (now > nextSweep) {
			nextSweep = now + 60_000;
			counts.values().removeIf(c -> c.until() <= now);
		}
		return counts.merge(key, new Count(1, now + window.toMillis()),
				(old, one) -> old.until() <= now ? one : new Count(old.value() + 1, old.until())).value();
	}

	@Override
	public long get(String key) {
		Count c = counts.get(key);
		return c == null || c.until() <= System.currentTimeMillis() ? 0 : c.value();
	}

	@Override
	public void reset(String key) {
		counts.remove(key);
	}
}
