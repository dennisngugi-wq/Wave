package ddd.wave.security;

import java.time.Duration;
import java.util.Locale;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import ddd.wave.cluster.SharedCounters;

/**
 * Limits on password guessing. A whole office shares one IP address, so the tight limits are per account and per
 * browser; the IP limits are only high enough to stop a flood. Every number can be changed with wave.limit.*.
 */
@Component
public class LoginGuard {

	private static final Duration MINUTE = Duration.ofMinutes(1), BLOCK = Duration.ofMinutes(15);

	private final SharedCounters counts;
	private final int accountBrowser, account, browserPerMinute, browserFailures, ipPerMinute, ipFailures, unknownPerMinute;

	public LoginGuard(SharedCounters counts, Environment env) {
		this.counts = counts;
		accountBrowser = env.getProperty("wave.limit.account-per-browser", Integer.class, 5);
		account = env.getProperty("wave.limit.account", Integer.class, 30);
		browserPerMinute = env.getProperty("wave.limit.browser-per-minute", Integer.class, 20);
		browserFailures = env.getProperty("wave.limit.browser-failures", Integer.class, 20);
		ipPerMinute = env.getProperty("wave.limit.ip-per-minute", Integer.class, 1200);
		ipFailures = env.getProperty("wave.limit.ip-failures", Integer.class, 300);
		unknownPerMinute = env.getProperty("wave.limit.unknown-browser-per-minute", Integer.class, 30);
	}

	/** One sign-in attempt. browser is null when the request carries no cookie WAVE issued. */
	public record Attempt(String username, String browser, String ip) {
		public Attempt {
			username = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
			if (username.length() > 120) username = username.substring(0, 120);
		}

		private String who() {
			return browser == null ? "ip:" + ip : "b:" + browser;
		}
	}

	/** Counts the attempt and says which limit refuses it, or null when it may go on to the password check. */
	public String refuse(Attempt a) {
		if (counts.increment("ip:" + a.ip(), MINUTE) > ipPerMinute) return "too many sign-ins from this network";
		if (counts.get("ipfail:" + a.ip()) >= ipFailures) return "too many failed sign-ins from this network";
		if (a.browser() == null) {
			if (counts.increment("unknown:" + a.ip(), MINUTE) > unknownPerMinute) return "too many sign-ins without a browser cookie";
		} else {
			if (counts.increment("browser:" + a.browser(), MINUTE) > browserPerMinute) return "too many sign-ins from one computer";
			if (counts.get("bfail:" + a.browser()) >= browserFailures) return "too many failed sign-ins from one computer";
		}
		// Counted before the password is checked, so many requests at once cannot all slip through.
		if (counts.increment("try:" + a.username() + "|" + a.who(), BLOCK) > accountBrowser) return "too many tries for this account";
		if (counts.increment("try:" + a.username(), BLOCK) > account) return "too many tries for this account from several places";
		return null;
	}

	public void succeeded(Attempt a) {
		counts.reset("try:" + a.username() + "|" + a.who());
		counts.reset("try:" + a.username());
	}

	public void failed(Attempt a) {
		counts.increment("ipfail:" + a.ip(), BLOCK);
		if (a.browser() != null) counts.increment("bfail:" + a.browser(), BLOCK);
	}

	/** Password-reset requests: a few per computer, more per office. */
	public boolean refuseReset(String browser, String ip) {
		boolean browserOver = browser != null && counts.increment("reset:b:" + browser, BLOCK) > 10;
		return counts.increment("reset:ip:" + ip, BLOCK) > (browser == null ? 30 : 200) || browserOver;
	}

	/** True once per window, so a flood of refused requests writes one log line, not thousands. */
	public boolean firstRefusal(Attempt a, String reason) {
		return counts.claim("refused:" + a.ip() + "|" + a.who() + "|" + reason, BLOCK);
	}
}
