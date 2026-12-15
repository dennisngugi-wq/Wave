package ddd.wave.config;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.RequestContextHolder;

/** How far the signed-in person's current batch upload has got, 0 to 100. */
@RestController
public class UploadProgress {

	private static final Map<String, Integer> PERCENT = new ConcurrentHashMap<>();

	/** Called from the upload code, on the request thread. */
	public static void set(int percent) {
		var request = RequestContextHolder.getRequestAttributes();
		if (request != null) PERCENT.put(request.getSessionId(), Math.max(0, Math.min(100, percent)));
	}

	@GetMapping("/upload-progress")
	public Map<String, Integer> read() {
		return Map.of("percent", PERCENT.getOrDefault(RequestContextHolder.currentRequestAttributes().getSessionId(), 0));
	}

	@PostMapping("/upload-progress/reset")
	public void reset() {
		PERCENT.remove(RequestContextHolder.currentRequestAttributes().getSessionId());
	}
}
