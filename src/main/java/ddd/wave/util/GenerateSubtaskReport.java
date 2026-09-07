package ddd.wave.util;

public class GenerateSubtaskReport {

	public static String safePercentage(long numerator, long denominator) {
		if (denominator <= 0)
			return "0.00%";
		return String.format("%.2f%%", (numerator * 100.0) / denominator);
	}
}
