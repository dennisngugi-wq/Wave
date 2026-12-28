package ddd.wave.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** An Excel file as tables that can be shown and corrected on screen before anything is saved. */
public final class SheetGrid {

	private static final int MAX_ROWS = 20000, MAX_COLS = 30;

	private SheetGrid() {
	}

	/** Every tab: its name, width and rows, each row with its place in the file. */
	public static List<Map<String, Object>> tabs(byte[] file) throws IOException {
		DataFormatter fmt = new DataFormatter(Locale.ROOT);
		fmt.setUseCachedValuesForFormulaCells(true);
		List<Map<String, Object>> out = new ArrayList<>();
		try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(file))) {
			int left = MAX_ROWS;
			for (int t = 0; t < wb.getNumberOfSheets(); t++) {
				Sheet sheet = wb.getSheetAt(t);
				List<Object> rows = new ArrayList<>();
				int width = 0;
				boolean cut = false;
				for (Row row : sheet) {
					List<String> cells = new ArrayList<>();
					int last = Math.min(MAX_COLS, Math.max(0, row.getLastCellNum()));
					for (int c = 0; c < last; c++) cells.add(text(fmt, row.getCell(c)));
					if (cells.stream().allMatch(String::isEmpty)) continue;
					if (left-- <= 0) {
						cut = true;
						break;
					}
					width = Math.max(width, cells.size());
					rows.add(List.of(row.getRowNum(), cells));
				}
				Map<String, Object> tab = new LinkedHashMap<>();
				tab.put("t", t);
				tab.put("name", sheet.getSheetName().trim());
				tab.put("width", width);
				tab.put("cut", cut);
				tab.put("rows", rows);
				out.add(tab);
			}
		}
		return out;
	}

	/** The file with the corrections made on screen: {"cells":[[tab,row,column,"text"]],"remove":[[tab,row]]}. */
	public static byte[] edited(byte[] file, String changes) throws IOException {
		if (changes == null || changes.isBlank()) return file;
		JsonNode json = new ObjectMapper().readTree(changes);
		if (json.path("cells").isEmpty() && json.path("remove").isEmpty()) return file;
		try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(file)); var out = new ByteArrayOutputStream()) {
			for (JsonNode c : json.path("cells")) {
				Sheet sheet = wb.getSheetAt(c.get(0).asInt());
				Row row = sheet.getRow(c.get(1).asInt());
				if (row == null || c.get(2).asInt() >= MAX_COLS) continue;
				Cell cell = row.getCell(c.get(2).asInt(), Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
				String value = c.get(3).asText().trim();
				boolean number = cell.getCellType() == CellType.NUMERIC && value.matches("-?\\d{1,15}(\\.\\d+)?") && !value.matches("-?0\\d.*");
				cell.setBlank(); // a formula or inline text would otherwise win over the new value
				if (number) cell.setCellValue(Double.parseDouble(value));
				else cell.setCellValue(value);
			}
			for (JsonNode r : json.path("remove")) {
				Sheet sheet = wb.getSheetAt(r.get(0).asInt());
				Row row = sheet.getRow(r.get(1).asInt());
				if (row != null) sheet.removeRow(row);
			}
			wb.write(out);
			return out.toByteArray();
		}
	}

	static String text(DataFormatter fmt, Cell c) {
		if (c == null) return "";
		CellType type = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
		if (type == CellType.ERROR) return "";
		if (type == CellType.NUMERIC && !org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(c))
			return java.math.BigDecimal.valueOf(c.getNumericCellValue()).stripTrailingZeros().toPlainString();
		return fmt.formatCellValue(c).trim();
	}
}
