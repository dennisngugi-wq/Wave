package ddd.wave.service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Downloads a Google sheet as an Excel file, read-only. With a service account key it opens sheets shared with that
 * account; without one, only sheets shared as "anyone with the link".
 */
@Component
public class GoogleSheets {

	private static final Pattern LINK = Pattern.compile("^https://docs\\.google\\.com/spreadsheets/(?:u/\\d+/)?d/([A-Za-z0-9_-]{20,100})(?:[/?#].*)?$");
	private static final ObjectMapper JSON = new ObjectMapper();

	@Value("${wave.sources.key-file:${WAVE_GOOGLE_KEY:${WAVE_CLIENT_SHEET_KEY:}}}")
	private String keyFile;

	/** The sheet id in a Google Sheets link, or null when it is not one. Only this id is ever requested. */
	public static String sheetId(String link) {
		Matcher m = LINK.matcher(link == null ? "" : link.trim());
		return m.matches() ? m.group(1) : null;
	}

	/** The address a sheet must be shared with, or null when no key is configured. */
	public String accountEmail() {
		if (keyFile.isBlank()) return null;
		try {
			return JSON.readTree(Files.readString(Path.of(keyFile))).path("client_email").asText(null);
		} catch (Exception e) {
			return null;
		}
	}

	public byte[] download(String sheetId) throws Exception {
		HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
				.followRedirects(HttpClient.Redirect.NORMAL).build();
		HttpRequest.Builder request;
		if (keyFile.isBlank()) {
			request = HttpRequest.newBuilder(URI.create("https://docs.google.com/spreadsheets/d/" + sheetId + "/export?format=xlsx"));
		} else {
			request = HttpRequest.newBuilder(URI.create("https://www.googleapis.com/drive/v3/files/" + sheetId
					+ "/export?mimeType=application%2Fvnd.openxmlformats-officedocument.spreadsheetml.sheet"))
					.header("Authorization", "Bearer " + token(http));
		}
		HttpResponse<byte[]> response = http.send(request.timeout(Duration.ofSeconds(90)).GET().build(),
				HttpResponse.BodyHandlers.ofByteArray());
		byte[] body = response.body();
		if (response.statusCode() == 404 || response.statusCode() == 410) {
			throw new IllegalStateException("The sheet was not found: it may have been deleted or moved"
					+ (keyFile.isBlank() ? "" : ", or is not shared with " + accountEmail()) + ". Paste a new link or upload a copy.");
		}
		// an .xlsx file is a zip and starts "PK"; a private sheet answers with a sign-in page or an error
		if (response.statusCode() != 200 || body.length < 4 || body[0] != 'P' || body[1] != 'K') {
			throw new IllegalStateException(keyFile.isBlank()
					? "WAVE cannot open this sheet because it is private. Download it from Google as .xlsx and upload it here, or ask its owner to share it with a WAVE Google account."
					: "WAVE cannot open this sheet (Google answered " + response.statusCode() + "). Share it with " + accountEmail() + ".");
		}
		return body;
	}

	private String token(HttpClient http) throws Exception {
		JsonNode key = JSON.readTree(Files.readString(Path.of(keyFile)));
		long at = Instant.now().getEpochSecond();
		String tokenUri = key.path("token_uri").asText("https://oauth2.googleapis.com/token");
		String head = base64(JSON.writeValueAsBytes(Map.of("alg", "RS256", "typ", "JWT")));
		String claims = base64(JSON.writeValueAsBytes(Map.of("iss", key.path("client_email").asText(), "scope",
				"https://www.googleapis.com/auth/drive.readonly", "aud", tokenUri, "iat", at, "exp", at + 600)));
		byte[] pkcs8 = Base64.getMimeDecoder().decode(key.path("private_key").asText().replaceAll("-----[^-]+-----", ""));
		Signature signer = Signature.getInstance("SHA256withRSA");
		signer.initSign(KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(pkcs8)));
		signer.update((head + "." + claims).getBytes(StandardCharsets.US_ASCII));
		String jwt = head + "." + claims + "." + base64(signer.sign());
		HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(tokenUri)).timeout(Duration.ofSeconds(30))
				.header("Content-Type", "application/x-www-form-urlencoded")
				.POST(HttpRequest.BodyPublishers.ofString("grant_type="
						+ URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", StandardCharsets.UTF_8) + "&assertion=" + jwt))
				.build(), HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) throw new IllegalStateException("Google rejected the service account key.");
		return JSON.readTree(response.body()).path("access_token").asText();
	}

	private static String base64(byte[] bytes) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
