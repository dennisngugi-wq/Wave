package ddd.wave.cluster;

import java.time.Duration;

/** Counts that expire: login limits and "only one server runs this job". Shared through Redis when it is on. */
public interface SharedCounters {

	/** Adds one and returns the new total. The window starts with the first count and is not extended. */
	long increment(String key, Duration window);

	long get(String key);

	void reset(String key);

	/** True for the first caller in the window, so a scheduled job runs on one server only. */
	default boolean claim(String job, Duration window) {
		return increment("job:" + job, window) == 1;
	}
}
