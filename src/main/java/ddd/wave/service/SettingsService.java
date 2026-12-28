package ddd.wave.service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.entity.AppSetting;
import ddd.wave.repo.AppSettingRepository;

/**
 * Settings kept in the database and changed on the Settings page. Every module reads its settings here by key
 * ("mail.host", "mail.port" ...), with a default for keys nobody has set yet. Secrets are encrypted with AES-GCM; the
 * key comes from the WAVE_SECRET_KEY environment variable, or else from a key file WAVE creates once in the
 * home folder of the user running it (~/.wave/secret.key). Keep that file (or set the variable) when moving servers,
 * or saved secrets must be typed again.
 */
@Service
public class SettingsService {

	private static final Logger log = LoggerFactory.getLogger(SettingsService.class);

	private final AppSettingRepository repo;
	private final Map<String, String> cache = new ConcurrentHashMap<>();
	private volatile SecretKeySpec key;
	private volatile long version = 0;

	public SettingsService(AppSettingRepository repo) {
		this.repo = repo;
	}

	private volatile Runnable changed = () -> { };

	/** Told after every save, so other servers can drop what they remember. */
	public void onChange(Runnable r) {
		changed = r;
	}

	/** Another server saved a setting. */
	public void forget() {
		cache.clear();
		version++;
	}

	private void saved(String k) {
		cache.remove(k);
		version++;
		Runnable tell = () -> {
			try {
				changed.run();
			} catch (RuntimeException e) {
				log.warn("Other servers not told about setting {}: {}", k, e.getMessage());
			}
		};
		if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
			org.springframework.transaction.support.TransactionSynchronizationManager
					.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
						@Override
						public void afterCommit() {
							cache.remove(k);
							tell.run();
						}
					});
		} else tell.run();
	}

	/** Goes up on every save, so a module can rebuild what it made from the settings (e.g. the mail sender). */
	public long version() {
		return version;
	}

	public String get(String k, String fallback) {
		String v = cache.computeIfAbsent(k, x -> repo.findById(x).map(s -> s.isSecret() ? "" : nz(s.getValue())).orElse("\u0000"));
		return "\u0000".equals(v) || v.isBlank() ? fallback : v;
	}

	public boolean flag(String k, boolean fallback) {
		String v = get(k, null);
		return v == null ? fallback : "true".equalsIgnoreCase(v);
	}

	public int number(String k, int fallback) {
		try {
			return Integer.parseInt(get(k, String.valueOf(fallback)).trim());
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	/** Whether a value was ever saved for this key (secrets: whether one is stored). */
	public boolean isSet(String k) {
		return repo.findById(k).map(s -> s.getValue() != null && !s.getValue().isBlank()).orElse(false);
	}

	@Transactional
	public void set(String k, String value, String by) {
		AppSetting s = repo.findById(k).orElseGet(() -> new AppSetting(k));
		s.setValue(value == null ? "" : value.trim());
		s.setSecret(false);
		s.setUpdatedAt(LocalDateTime.now());
		s.setUpdatedBy(by);
		repo.save(s);
		saved(k);
	}

	/** Stores a secret encrypted. A blank value keeps the one already stored. */
	@Transactional
	public void setSecret(String k, String value, String by) {
		if (value == null || value.isBlank()) return;
		AppSetting s = repo.findById(k).orElseGet(() -> new AppSetting(k));
		s.setValue(encrypt(value.trim()));
		s.setSecret(true);
		s.setUpdatedAt(LocalDateTime.now());
		s.setUpdatedBy(by);
		repo.save(s);
		saved(k);
	}

	@Transactional
	public void clear(String k) {
		repo.deleteById(k);
		saved(k);
	}

	/** The plain secret, for the module that needs it. Never put it in a page. */
	public String secret(String k) {
		return repo.findById(k).filter(s -> s.getValue() != null && !s.getValue().isBlank()).map(s -> {
			try {
				return decrypt(s.getValue());
			} catch (Exception e) {
				log.warn("Setting {} could not be decrypted (was the secret key changed?)", k);
				return null;
			}
		}).orElse(null);
	}

	public AppSetting info(String k) {
		return repo.findById(k).orElse(null);
	}

	private static String nz(String s) {
		return s == null ? "" : s;
	}

	// ---- encryption ----

	private SecretKeySpec key() throws Exception {
		if (key != null) return key;
		synchronized (this) {
			if (key != null) return key;
			String raw = System.getenv("WAVE_SECRET_KEY");
			if (raw == null || raw.isBlank()) {
				Path file = Path.of(System.getProperty("user.home"), ".wave", "secret.key");
				if (!Files.exists(file)) {
					Files.createDirectories(file.getParent());
					byte[] b = new byte[32];
					new SecureRandom().nextBytes(b);
					Files.writeString(file, Base64.getEncoder().encodeToString(b));
					try {
						Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
					} catch (UnsupportedOperationException ignored) {
					}
					log.info("Created the settings secret key at {}", file);
				}
				raw = Files.readString(file).trim();
			}
			byte[] k = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
			key = new SecretKeySpec(k, "AES");
			return key;
		}
	}

	private String encrypt(String plain) {
		try {
			byte[] iv = new byte[12];
			new SecureRandom().nextBytes(iv);
			Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
			c.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, iv));
			byte[] out = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
			byte[] all = new byte[iv.length + out.length];
			System.arraycopy(iv, 0, all, 0, iv.length);
			System.arraycopy(out, 0, all, iv.length, out.length);
			return "v1:" + Base64.getEncoder().encodeToString(all);
		} catch (Exception e) {
			throw new IllegalStateException("Could not encrypt the setting", e);
		}
	}

	private String decrypt(String stored) throws Exception {
		byte[] all = Base64.getDecoder().decode(stored.substring(3));
		Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
		c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, 12));
		return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
	}
}
