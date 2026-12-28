package ddd.wave.util;

import java.util.regex.Pattern;

/** Clients and projects are read as "number name", as in the client list, but stored as two fields. */
public final class Numbered {
	/** A real number such as 504, 102292 or LS838; "P-..." and "C-..." are made up by WAVE and never shown. */
	private static final Pattern NUMBER = Pattern.compile("(?!P-|C-)[A-Z]{0,4}-?\\d{2,}[A-Z0-9-]*");
	private static final Pattern TYPED = Pattern.compile("\\s*([A-Z]{0,4}\\d{3,}[A-Z0-9]*)(?:\\s*[-\u2013:]\\s*|\\s+)(\\S.*?)\\s*");

	private Numbered() {
	}

	public static String label(String code, String name) {
		if (code == null || name == null || !NUMBER.matcher(code).matches()) return name;
		String first = name.split("\\s", 2)[0];
		// The name may already begin with its number.
		if (first.matches(".*\\d{2,}.*") && (first.startsWith(code) || code.startsWith(first))) return name;
		return code + " " + name;
	}

	/** What was typed in the one name box, as {number, name}; the number is empty when none was typed. */
	public static String[] split(String typed) {
		var m = TYPED.matcher(typed == null ? "" : typed);
		return m.matches() ? new String[] { m.group(1), m.group(2) } : new String[] { "", typed == null ? "" : typed.trim() };
	}
}
