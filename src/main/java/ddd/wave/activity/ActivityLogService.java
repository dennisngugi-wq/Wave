package ddd.wave.activity;

import java.time.Duration;
import java.time.LocalDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import ddd.wave.cluster.SharedCounters;
import ddd.wave.repo.EmailLogRepository;
import ddd.wave.service.SettingsService;

/** Writes the activity log and removes what is older than the retention period (activity and sent-email records). */
@Service
public class ActivityLogService {

	private static final Logger log = LoggerFactory.getLogger(ActivityLogService.class);
	public static final String RETENTION = "logs.retention.days";
	public static final int DEFAULT_DAYS = 180, MIN_DAYS = 30, MAX_DAYS = 3650;

	private final ActivityLogRepository repo;
	private final EmailLogRepository emails;
	private final SettingsService settings;
	private final SharedCounters counts;
	private final TransactionTemplate tx;

	public ActivityLogService(ActivityLogRepository repo, EmailLogRepository emails, SettingsService settings,
			SharedCounters counts, PlatformTransactionManager txm) {
		this.repo = repo;
		this.emails = emails;
		this.settings = settings;
		this.counts = counts;
		this.tx = new TransactionTemplate(txm);
	}

	/** Never lets a logging problem break what the person was doing. */
	public void record(String username, String action, String detail, boolean ok, String ip, String browser) {
		try {
			if (browser == null) browser = ClientInfo.browser();
			ActivityLog entry = new ActivityLog(username, action, detail, ok, ClientInfo.address(ip), browser);
			if (ip != null) entry.setDevice(ClientInfo.device());
			repo.save(entry);
		} catch (RuntimeException e) {
			log.warn("Activity not recorded ({} {}): {}", action, username, e.getMessage());
		}
	}

	public int retentionDays() {
		return clamp(settings.number(RETENTION, DEFAULT_DAYS));
	}

	public static int clamp(int days) {
		return Math.max(MIN_DAYS, Math.min(MAX_DAYS, days));
	}

	/** Deletes records older than this many days (never fewer than 30). Returns how many went. */
	public int purge(int days) {
		LocalDateTime before = LocalDateTime.now().minusDays(clamp(days));
		return tx.execute(s -> repo.deleteOlderThan(before) + emails.deleteOlderThan(before));
	}

	@Scheduled(cron = "0 30 2 * * *")
	public void nightly() {
		if (!counts.claim("log-purge", Duration.ofHours(1))) return;
		int days = retentionDays(), gone = purge(days);
		if (gone > 0) record("system", "Old logs deleted", gone + " records older than " + days + " days", true, null, null);
	}
}
