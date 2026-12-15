package ddd.wave.controller;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.List;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ddd.wave.util.ReportDownloads;
import jakarta.servlet.http.HttpServletResponse;

/** Turns a table the signed-in user is looking at into a formatted Excel or PDF file. */
@RestController
public class ExportController {

	private static final int MAX_ROWS = 5000, MAX_COLS = 30, MAX_CELL = 2000;

	public record TableData(String title, List<String> headers, List<List<String>> rows) {
	}

	@PostMapping("/export/table")
	public void export(@RequestBody TableData data, @RequestParam(defaultValue = "xlsx") String format,
			HttpServletResponse response) throws IOException {
		if (data.headers() == null || data.rows() == null || data.headers().isEmpty()
				|| data.headers().size() > MAX_COLS || data.rows().size() > MAX_ROWS) {
			response.sendError(HttpServletResponse.SC_BAD_REQUEST);
			return;
		}
		String title = data.title() == null || data.title().isBlank() ? "Table" : cut(data.title(), 80);
		String base = title.replaceAll("[^A-Za-z0-9]+", "-").toLowerCase();
		File file = Files.createTempFile("wave-export", ".xlsx").toFile();
		try {
			try (XSSFWorkbook wb = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(file.toPath())) {
				var sheet = wb.createSheet("Data");
				var head = sheet.createRow(0);
				for (int c = 0; c < data.headers().size(); c++) head.createCell(c).setCellValue(cut(data.headers().get(c), MAX_CELL));
				int n = 1;
				for (List<String> values : data.rows()) {
					var row = sheet.createRow(n++);
					for (int c = 0; c < Math.min(values.size(), data.headers().size()); c++) {
						// stored as text, so a value starting with "=" is never run as a formula
						row.createCell(c).setCellValue(cut(values.get(c), MAX_CELL));
					}
				}
				wb.write(out);
			}
			ReportDownloads.stream(file, base, title, format, response);
		} finally {
			file.delete();
		}
	}

	private static String cut(String s, int max) {
		return s == null ? "" : s.length() > max ? s.substring(0, max) : s;
	}
}
