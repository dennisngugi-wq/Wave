package ddd.wave.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

/** Works out what each column of each tab holds from its heading, and turns the rows into records. */
final class SheetMapper {

	private static final Pattern CODE = Pattern.compile("^\\s*([A-Za-z]{0,3}\\d+[A-Za-z]?(?:-[A-Za-z0-9]+)?)[\\s\\-\u2013\u2014:]*(.*)$");

	private static final Map<String, String> HEADINGS = new HashMap<>();
	static {
		alias("client", "client", "client name", "client id & name", "client id and name", "customer", "customer name");
		alias("clientCode", "client code", "client id", "client number");
		alias("project", "project", "project name", "project id & name", "project id and name", "l1: project name");
		alias("projectCode", "project code", "project number");
		alias("projectId", "project id");
		alias("task", "task", "task name", "l2: task name", "l2: task");
		alias("taskId", "task id");
		alias("subtask", "subtask", "sub task", "sub-task", "subtask name", "sub task name", "l3: subtask name", "l3: subtask");
		alias("subtaskId", "subtask id");
		alias("serviceLine", "service line", "service lines");
		alias("location", "location", "office");
		alias("state", "project state", "project status");
		alias("unit", "unit", "unit type");
		alias("target", "target", "target productivity", "target per hour");
	}

	private static void alias(String field, String... headings) {
		for (String h : headings) HEADINGS.put(h, field);
	}

	/** One sheet row. Empty strings where the sheet says nothing. */
	record Item(Map<String, String> cells) {
		String get(String field) {
			return cells.getOrDefault(field, "");
		}
	}

	/** Clients and projects first (hierarchy), then rows that only name tasks and subtasks. */
	record Content(List<Item> linked, List<Item> names, List<String> tabs, List<String> skipped) {
	}

	/** CLIENTS: clients with their projects. TASKS: tasks with their subtasks. */
	static Set<String> layout(Content content) {
		Set<String> kinds = new TreeSet<>();
		for (List<Item> rows : List.of(content.linked(), content.names())) {
			for (Item row : rows) {
				if ((!row.get("client").isEmpty() || !row.get("clientCode").isEmpty()) && !row.get("project").isEmpty()) kinds.add("CLIENTS");
				if (!row.get("task").isEmpty() && !row.get("subtask").isEmpty()) kinds.add("TASKS");
			}
		}
		return kinds;
	}

	static Content read(Workbook wb) {
		List<Item> linked = new ArrayList<>(), names = new ArrayList<>();
		List<String> tabs = new ArrayList<>(), skipped = new ArrayList<>();
		DataFormatter fmt = new DataFormatter(Locale.ROOT);
		fmt.setUseCachedValuesForFormulaCells(true);
		for (Sheet sheet : wb) {
			Map<Integer, String> head = null;
			boolean hierarchy = false;
			int looked = 0, used = 0;
			for (Row row : sheet) {
				if (head == null) {
					Map<Integer, String> found = new LinkedHashMap<>();
					for (Cell c : row) {
						String field = HEADINGS.get(text(fmt, c).toLowerCase(Locale.ROOT).replace('_', ' ').replaceAll("\\s+", " "));
						if (field != null && !found.containsValue(field)) found.put(c.getColumnIndex(), field);
					}
					boolean client = found.containsValue("client") || found.containsValue("clientCode");
					boolean project = found.containsValue("project") || found.containsValue("projectCode") || found.containsValue("projectId");
					boolean task = found.containsValue("task");
					if (client && project || project && task || task && found.containsValue("subtask")) {
						head = found;
						hierarchy = project;
					} else if (++looked >= 30) {
						break; // not a table we understand
					}
					continue;
				}
				Map<String, String> cells = new HashMap<>();
				for (var h : head.entrySet()) {
					String v = text(fmt, row.getCell(h.getKey()));
					if (!v.isEmpty()) cells.put(h.getValue(), v.length() > 255 ? v.substring(0, 255) : v);
				}
				if (cells.isEmpty()) continue;
				(hierarchy ? linked : names).add(new Item(cells));
				used++;
			}
			if (used > 0) tabs.add(sheet.getSheetName().trim() + " (" + used + " rows)");
			else skipped.add(sheet.getSheetName().trim());
		}
		return new Content(linked, names, tabs, skipped);
	}

	private static String text(DataFormatter fmt, Cell c) {
		if (c == null) return "";
		CellType type = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
		if (type == CellType.ERROR) return "";
		if (type == CellType.NUMERIC && !DateUtil.isCellDateFormatted(c))
			return java.math.BigDecimal.valueOf(c.getNumericCellValue()).stripTrailingZeros().toPlainString(); // 123000000, not 1.23E+08
		return fmt.formatCellValue(c).trim();
	}

	/** "0006 Arizona State Library" -> ["0006", "Arizona State Library"]; ["", value] when there is no leading ID. */
	static String[] split(String value) {
		Matcher m = CODE.matcher(value);
		if (!m.matches()) return new String[] { "", value.trim() };
		String name = m.group(2).trim();
		return new String[] { m.group(1), name.isEmpty() ? m.group(1) : name };
	}

	private SheetMapper() {
	}
}
