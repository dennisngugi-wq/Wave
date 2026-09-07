package ddd.wave.util;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;

public class ExcelFileHandler {

	public static String getCellAsString(Cell cell) {
		if (cell == null) {
			return "";
		}

		switch (cell.getCellType()) {
		case STRING:
			return cell.getStringCellValue();

		case NUMERIC:
			if (DateUtil.isCellDateFormatted(cell)) {
				return cell.getDateCellValue().toString();
			} else {
				double numericValue = cell.getNumericCellValue();
				// Avoid showing .0 for integers
				if (numericValue == Math.floor(numericValue)) {
					return String.valueOf((long) numericValue);
				} else {
					return String.valueOf(numericValue);
				}
			}

		case BOOLEAN:
			return String.valueOf(cell.getBooleanCellValue());

		case FORMULA:
			// Evaluate formula
			try {
				FormulaEvaluator evaluator = cell.getSheet().getWorkbook().getCreationHelper().createFormulaEvaluator();
				CellValue evaluated = evaluator.evaluate(cell);
				switch (evaluated.getCellType()) {
				case STRING:
					return evaluated.getStringValue();
				case NUMERIC:
					double numericValue = evaluated.getNumberValue();
					if (numericValue == Math.floor(numericValue)) {
						return String.valueOf((long) numericValue);
					} else {
						return String.valueOf(numericValue);
					}
				case BOOLEAN:
					return String.valueOf(evaluated.getBooleanValue());
				case BLANK:
					return "";
				default:
					return "";
				}
			} catch (Exception e) {
				return "";
			}

		case BLANK:
			return "";

		default:
			return "";
		}
	}
}
