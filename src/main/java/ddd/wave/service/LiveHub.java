package ddd.wave.service;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Live updates to open WAVE pages (server-sent events): a new message, someone typing, a message delivered or seen. Each
 * signed-in staff member's open tabs keep one connection; nothing is stored here, so a restart only makes pages reconnect.
 */
@Service
public class LiveHub {

	private final Map<Long, Set<SseEmitter>> open = new ConcurrentHashMap<>();
	/** When each person's last WAVE page closed (since the app started). */
	private final Map<Long, java.time.LocalDateTime> lastSeen = new ConcurrentHashMap<>();

	/** Passes a message to the servers holding the person's open pages (set only when there are several). */
	public interface Relay {
		void send(long userId, String event, Object data);
	}

	private volatile Relay relay;

	public void relayThrough(Relay r) {
		relay = r;
	}

	public SseEmitter connect(long userId) {
		SseEmitter e = new SseEmitter(15 * 60_000L); // the page reconnects by itself after this
		Set<SseEmitter> mine = open.computeIfAbsent(userId, k -> new CopyOnWriteArraySet<>());
		boolean wasOffline = mine.isEmpty();
		mine.add(e);
		if (wasOffline) broadcast("presence", Map.of("id", userId, "online", true), userId);
		Runnable drop = () -> {
			if (mine.remove(e) && mine.isEmpty()) {
				lastSeen.put(userId, java.time.LocalDateTime.now());
				// A reload reconnects within seconds: only say "offline" if they really left.
				new Thread(() -> {
					try { Thread.sleep(8000); } catch (InterruptedException ignored) { }
					if (!isOnline(userId)) broadcast("presence", Map.of("id", userId, "online", false), userId);
				}).start();
			}
		};
		e.onCompletion(drop);
		e.onTimeout(drop);
		e.onError(t -> drop.run());
		try {
			e.send(SseEmitter.event().name("hello").data("{}").reconnectTime(3000));
		} catch (IOException ex) {
			drop.run();
		}
		return e;
	}

	public java.time.LocalDateTime lastSeen(long userId) {
		return lastSeen.get(userId);
	}

	/** To everyone with WAVE open (except one person). */
	public void broadcast(String event, Object data, long except) {
		open.keySet().forEach(u -> { if (u != except) sendNow(u, event, data); });
	}

	public boolean isOnline(long userId) {
		Set<SseEmitter> s = open.get(userId);
		return s != null && !s.isEmpty();
	}

	/** Sends now, or right after the current transaction commits so the page can already read what changed. */
	public void push(long userId, String event, Object data) {
		Runnable r = () -> sendNow(userId, event, data);
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() { r.run(); }
			});
		} else r.run();
	}

	private void sendNow(long userId, String event, Object data) {
		if (relay != null) relay.send(userId, event, data);
		else deliver(userId, event, data);
	}

	/** To this person's pages that are connected to this server. */
	public void deliver(long userId, String event, Object data) {
		Set<SseEmitter> s = open.get(userId);
		if (s == null) return;
		for (SseEmitter e : s) {
			try {
				e.send(SseEmitter.event().name(event).data(data, org.springframework.http.MediaType.APPLICATION_JSON));
			} catch (Exception ex) {
				s.remove(e);
			}
		}
	}

	/** Keeps connections open through proxies and finds the ones that went away. */
	@Scheduled(fixedDelay = 25_000)
	public void heartbeat() {
		open.forEach((u, s) -> s.forEach(e -> {
			try {
				e.send(SseEmitter.event().comment("ping"));
			} catch (Exception ex) {
				if (s.remove(e) && s.isEmpty()) lastSeen.put(u, java.time.LocalDateTime.now());
			}
		}));
	}
}
