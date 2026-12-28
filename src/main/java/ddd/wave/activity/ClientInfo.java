package ddd.wave.activity;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.regex.Pattern;

import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Where a request came from, in words people can use. */
final class ClientInfo {

	private ClientInfo() {
	}

	/**
	 * "::1" and "127.x" only mean "the machine WAVE runs on": show that machine's network address instead.
	 * Any other address is what the server saw (the public one of an office, when WAVE is on the internet).
	 */
	static String address(String ip) {
		if (ip == null) return null;
		if (ip.startsWith("::ffff:")) ip = ip.substring(7);
		if (!(ip.equals("::1") || ip.equals("0:0:0:0:0:0:0:1") || ip.startsWith("127."))) return ip;
		try {
			for (NetworkInterface card : Collections.list(NetworkInterface.getNetworkInterfaces())) {
				if (!card.isUp() || card.isLoopback() || card.isVirtual() || card.getName().matches("(docker|br-|veth|virbr).*")) continue;
				for (InetAddress a : Collections.list(card.getInetAddresses())) {
					if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
				}
			}
		} catch (java.net.SocketException e) {
			// no network card to ask
		}
		return "127.0.0.1";
	}

	/** The signed browser id that LoginGuardFilter read from this request, if any. */
	static String browser() {
		return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes web
				&& web.getRequest().getAttribute(ddd.wave.security.LoginGuardFilter.COOKIE) instanceof String id ? id : null;
	}

	/** "Chrome 141 on Windows", from what the browser says about itself. */
	static String device() {
		if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes web)) return null;
		String ua = web.getRequest().getHeader("User-Agent");
		if (ua == null || ua.isBlank()) return null;
		String system = ua.contains("Windows") ? "Windows" : ua.contains("Android") ? "Android" : ua.contains("iPhone") ? "iPhone"
				: ua.contains("iPad") ? "iPad" : ua.contains("Mac OS X") ? "Mac" : ua.contains("CrOS") ? "Chromebook"
				: ua.contains("Linux") ? "Linux" : "unknown system";
		for (String[] b : new String[][] { { "Edg/", "Edge" }, { "OPR/", "Opera" }, { "Firefox/", "Firefox" }, { "Chrome/", "Chrome" }, { "Version/", "Safari" } }) {
			var m = Pattern.compile(Pattern.quote(b[0]) + "(\\d+)").matcher(ua);
			if (m.find()) return b[1] + " " + m.group(1) + " on " + system;
		}
		return system;
	}
}
