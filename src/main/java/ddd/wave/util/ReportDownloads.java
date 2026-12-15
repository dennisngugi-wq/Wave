package ddd.wave.util;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;

import jakarta.servlet.http.HttpServletResponse;

/**
 * Sends a finished report to the browser as Excel (the file as generated) or as a PDF drawn from that
 * same file, so both formats always contain exactly the same numbers.
 */
public final class ReportDownloads {

	public static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
	/** A PDF is for reading and printing; very large reports should be taken as Excel. */
	private static final int MAX_PDF_ROWS = 15000;

	private ReportDownloads() {
	}

	public static boolean wantsPdf(String format) {
		return format != null && format.equalsIgnoreCase("pdf");
	}

	/** Streams {@code xlsx} to the response in the requested format ("xlsx" or "pdf"). */
	public static void stream(File xlsx, String baseName, String title, String format, HttpServletResponse response)
			throws IOException {
		if (wantsPdf(format)) {
			ByteArrayOutputStream buf = new ByteArrayOutputStream();
			try {
				toPdf(xlsx, title, buf);
			} catch (IOException e) {
				throw e;
			} catch (Exception e) {
				throw new IOException("Could not build the PDF: " + e.getMessage(), e);
			}
			response.setContentType("application/pdf");
			response.setHeader("Content-Disposition", "attachment; filename=" + baseName + ".pdf");
			response.setContentLength(buf.size());
			buf.writeTo(response.getOutputStream());
		} else {
			ByteArrayOutputStream styled = new ByteArrayOutputStream();
			boolean ok = polish(xlsx, styled);
			response.setContentType(XLSX);
			response.setHeader("Content-Disposition", "attachment; filename=" + baseName + ".xlsx");
			if (ok) {
				response.setContentLength(styled.size());
				styled.writeTo(response.getOutputStream());
			} else {
				response.setContentLengthLong(xlsx.length());
				Files.copy(xlsx.toPath(), response.getOutputStream());
			}
		}
		response.flushBuffer();
	}

	/**
	 * Adds the WAVE look to a workbook: navy header, ruled and banded rows, fitted columns, frozen header and
	 * filter buttons. Values and number formats are left as they are. Very large files are left untouched.
	 */
	private static boolean polish(File xlsx, OutputStream out) {
		if (xlsx.length() > 3_000_000) return false;
		try (java.io.InputStream in = Files.newInputStream(xlsx.toPath()); XSSFWorkbook wb = new XSSFWorkbook(in)) {
			applyLook(wb);
			wb.write(out);
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	/** The WAVE look on any workbook built in memory (templates, samples): see {@link #polish}. */
	public static void applyLook(XSSFWorkbook wb) {
		{
			DataFormatter fmt = new DataFormatter();
			XSSFFont headFont = wb.createFont();
			headFont.setBold(true);
			headFont.setColor(IndexedColors.WHITE.getIndex());
			XSSFColor navy = rgb(0x30, 0x46, 0x75), band = rgb(0xf2, 0xf5, 0xf8), line = rgb(0x8a, 0x94, 0xa6);
			Map<String, XSSFCellStyle> styles = new HashMap<>();
			for (Sheet sheet : wb) {
				int cols = widthOf(sheet);
				if (cols == 0) continue;
				int[] widths = new int[cols];
				boolean[] numeric = numericColumns(sheet, cols, fmt);
				Row header = null;
				int n = 0, lastRow = 0;
				for (Row row : sheet) {
					boolean any = false;
					for (int c = 0; c < cols; c++) {
						Cell cell = row.getCell(c);
						if (cell == null) continue;
						int len = fmt.formatCellValue(cell).length();
						any |= len > 0;
						widths[c] = Math.max(widths[c], Math.min(len, 45));
					}
					if (!any) continue;
					boolean isHead = header == null;
					if (isHead) header = row;
					else n++;
					lastRow = row.getRowNum();
					for (int c = 0; c < cols; c++) {
						Cell cell = row.getCell(c, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
						boolean shaded = !isHead && n % 2 == 0;
						CellStyle base = cell.getCellStyle();
						boolean right = numeric[c];
						String key = base.getIndex() + ":" + isHead + shaded + right;
						XSSFCellStyle style = styles.computeIfAbsent(key, k -> {
							XSSFCellStyle s = wb.createCellStyle();
							s.cloneStyleFrom(base);
							s.setVerticalAlignment(VerticalAlignment.CENTER);
							s.setAlignment(right ? HorizontalAlignment.RIGHT : HorizontalAlignment.LEFT);
							s.setBorderTop(BorderStyle.THIN);
							s.setBorderBottom(BorderStyle.THIN);
							s.setBorderLeft(BorderStyle.THIN);
							s.setBorderRight(BorderStyle.THIN);
							s.setTopBorderColor(line);
							s.setBottomBorderColor(line);
							s.setLeftBorderColor(line);
							s.setRightBorderColor(line);
							if (isHead || shaded) {
								s.setFillForegroundColor(isHead ? navy : band);
								s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
							}
							if (isHead) {
								s.setFont(headFont);
								s.setWrapText(true);
							}
							return s;
						});
						cell.setCellStyle(style);
					}
				}
				if (header == null) continue;
				header.setHeightInPoints(22);
				sheet.setRepeatingRows(new CellRangeAddress(header.getRowNum(), header.getRowNum(), -1, -1));
				for (int c = 0; c < cols; c++) sheet.setColumnWidth(c, (Math.max(widths[c], 10) + 4) * 256);
				sheet.createFreezePane(0, header.getRowNum() + 1);
				if (sheet instanceof XSSFSheet xs && xs.getTables().isEmpty()) {
					sheet.setAutoFilter(new CellRangeAddress(header.getRowNum(), lastRow, 0, cols - 1));
				}
				sheet.setFitToPage(true);
				sheet.getPrintSetup().setLandscape(true);
				sheet.getPrintSetup().setFitHeight((short) 0);
			}
		}
	}


	/** True for each column whose values (below the header) are all numbers, so header and cells align alike. */
	private static boolean[] numericColumns(Sheet sheet, int cols, DataFormatter fmt) {
		boolean[] numeric = new boolean[cols], seen = new boolean[cols];
		java.util.Arrays.fill(numeric, true);
		boolean header = true;
		java.util.Set<Integer> ids = new java.util.HashSet<>();
		for (Row row : sheet) {
			boolean any = false;
			for (int c = 0; c < cols; c++) {
				Cell cell = row.getCell(c);
				String v = cell == null ? "" : fmt.formatCellValue(cell).trim();
				if (v.isEmpty()) continue;
				any = true;
				if (header) {
					if (v.matches("(?i).*\\bID\\b.*")) ids.add(c);
					continue;
				}
				seen[c] = true;
				if (!v.matches("-?[\\d,]*\\.?\\d+%?")) numeric[c] = false;
			}
			if (any) header = false;
		}
		for (int c = 0; c < cols; c++) numeric[c] &= seen[c] && !ids.contains(c);
		return numeric;
	}

	private static XSSFColor rgb(int r, int g, int b) {
		return new XSSFColor(new byte[] { (byte) r, (byte) g, (byte) b }, null);
	}

	/** Draws every sheet of the workbook as a table; header row repeats on each page. */
	public static void toPdf(File xlsx, String title, OutputStream out) throws Exception {
		DataFormatter fmt = new DataFormatter();
		try (Workbook wb = WorkbookFactory.create(xlsx, null, true)) {

			// pick a page big enough for the widest sheet
			int widest = 1;
			for (Sheet sh : wb) widest = Math.max(widest, widthOf(sh));
			// sized for the paper people actually print on; long values wrap inside their cell
			Rectangle page = widest <= 17 ? PageSize.A4.rotate() : PageSize.A3.rotate();
			float fontSize = widest <= 8 ? 8.5f : widest <= 12 ? 7.5f : 6.5f;

			Document doc = new Document(page, 30, 30, 30, 44);
			PdfWriter writer = PdfWriter.getInstance(doc, out);
			final String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm"));
			writer.setPageEvent(new Footer(title));
			doc.open();

			java.awt.Color navy = new java.awt.Color(0x30, 0x46, 0x75), steel = new java.awt.Color(0x69, 0x8e, 0xa3),
					zebra = new java.awt.Color(0xf7, 0xf8, 0xfa), line = new java.awt.Color(0x6b, 0x78, 0x90);
			Font head = FontFactory.getFont(FontFactory.HELVETICA_BOLD, fontSize, java.awt.Color.WHITE);
			Font body = FontFactory.getFont(FontFactory.HELVETICA, fontSize, new java.awt.Color(0x1d, 0x29, 0x39));

			boolean first = true;
			for (Sheet sh : wb) {
				int cols = widthOf(sh);
				if (cols == 0) continue;
				if (!first) doc.newPage();
				first = false;

				letterhead(doc, title, wb.getNumberOfSheets() > 1 ? sh.getSheetName() : null, stamp, records(sh, cols, fmt), navy);

				float[] weights = columnWidths(sh, cols, fmt, head, body, doc.right() - doc.left());
				PdfPTable t = new PdfPTable(cols);
				t.setWidthPercentage(100);
				t.setWidths(weights);
				t.setHeaderRows(1);
				t.setSplitLate(true);

				boolean[] numeric = numericColumns(sh, cols, fmt);
				int written = 0;
				boolean headerDone = false, truncated = false;
				for (Row r : sh) {
					List<String> vals = new ArrayList<>();
					boolean any = false;
					for (int c = 0; c < cols; c++) {
						Cell cell = r.getCell(c);
						String v = cell == null ? "" : fmt.formatCellValue(cell).trim();
						if (!v.isEmpty()) any = true;
						vals.add(v);
					}
					if (!any) continue;
					if (!headerDone) {
						for (int c = 0; c < cols; c++) {
							t.addCell(cell(vals.get(c), head, navy, line, numeric[c] ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT));
						}
						headerDone = true;
						continue;
					}
					if (written >= MAX_PDF_ROWS) { truncated = true; break; }
					java.awt.Color bg = written % 2 == 1 ? zebra : java.awt.Color.WHITE;
					for (int c = 0; c < cols; c++) {
						t.addCell(cell(vals.get(c), body, bg, line, numeric[c] ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT));
					}
					written++;
				}
				if (!headerDone) continue;
				doc.add(t);
				if (truncated) {
					Paragraph note = new Paragraph("Showing the first " + MAX_PDF_ROWS
							+ " rows. Download the Excel file to get every row.", FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8, steel));
					note.setSpacingBefore(8);
					doc.add(note);
				} else if (written == 0) {
					doc.add(new Paragraph("No entries in this period.", body));
				}
			}
			if (first) doc.add(new Paragraph("This report has no data.", body));
			doc.close();
		}
	}

	/**
	 * Column widths measured from the text: every column first gets room for its longest word (so words and
	 * dates are never split), then the space left over goes to the columns whose full values need it.
	 */
	private static float[] columnWidths(Sheet sh, int cols, DataFormatter fmt, Font head, Font body, float available) {
		float[] min = new float[cols], want = new float[cols];
		float pad = (body.getSize() < 7 ? 7f : 12f) + 2f;
		int seen = 0;
		boolean header = true;
		for (Row r : sh) {
			if (seen++ > 300) break;
			boolean any = false;
			for (int c = 0; c < cols; c++) {
				Cell cell = r.getCell(c);
				String v = cell == null ? "" : fmt.formatCellValue(cell).trim();
				if (v.isEmpty()) continue;
				any = true;
				com.lowagie.text.pdf.BaseFont base = (header ? head : body).getCalculatedBaseFont(false);
				float size = (header ? head : body).getSize();
				for (String word : v.split("\\s+")) {
					min[c] = Math.max(min[c], Math.min(base.getWidthPoint(word, size) + pad, available / 4));
				}
				if (!header) want[c] = Math.max(want[c], Math.min(base.getWidthPoint(v, size) + pad, available / 4));
			}
			if (any) header = false;
		}
		float minSum = 0, extraSum = 0;
		for (int c = 0; c < cols; c++) {
			min[c] = Math.max(min[c], 20);
			want[c] = Math.max(want[c], min[c]);
			minSum += min[c];
			extraSum += want[c] - min[c];
		}
		float spare = Math.max(available - minSum, 0);
		float[] widths = new float[cols];
		for (int c = 0; c < cols; c++) {
			widths[c] = extraSum > spare ? min[c] + spare * (want[c] - min[c]) / extraSum
					: want[c] * available / (minSum + extraSum);
		}
		return widths;
	}

	/** Organisation letterhead, then the report title and a ruled box saying who produced what, and when. */
	private static void letterhead(Document doc, String title, String sheet, String stamp, int records,
			java.awt.Color navy) throws Exception {
		java.awt.Color grey = new java.awt.Color(0x5b, 0x66, 0x7a), red = new java.awt.Color(0xab, 0x2b, 0x2b),
				line = new java.awt.Color(0x6b, 0x78, 0x90), tint = new java.awt.Color(0xed, 0xf0, 0xf6);

		PdfPTable top = new PdfPTable(new float[] { 1f, 2f });
		top.setWidthPercentage(100);
		PdfPCell logo = new PdfPCell();
		try (java.io.InputStream in = ReportDownloads.class.getResourceAsStream("/static/images/logo.png")) {
			if (in != null) {
				com.lowagie.text.Image img = com.lowagie.text.Image.getInstance(in.readAllBytes());
				img.scaleToFit(130, 40);
				logo.addElement(img);
			}
		}
		PdfPCell company = new PdfPCell();
		company.addElement(right("DIGITAL DIVIDE DATA", FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15, navy), 17));
		company.addElement(right("Work Analytics Value Evaluation Tool (WAVE)",
				FontFactory.getFont(FontFactory.HELVETICA, 9, grey), 13));
		for (PdfPCell c : new PdfPCell[] { logo, company }) {
			c.setBorder(Rectangle.BOTTOM);
			c.setBorderColor(navy);
			c.setBorderWidthBottom(2.5f);
			c.setPaddingBottom(10);
			c.setVerticalAlignment(Element.ALIGN_MIDDLE);
			top.addCell(c);
		}
		doc.add(top);

		Paragraph heading = new Paragraph(18, title.toUpperCase(), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14, navy));
		heading.setAlignment(Element.ALIGN_CENTER);
		heading.setSpacingBefore(10);
		doc.add(heading);
		com.lowagie.text.pdf.draw.LineSeparator accent = new com.lowagie.text.pdf.draw.LineSeparator(2f, 8f, red,
				Element.ALIGN_CENTER, -7);
		doc.add(new com.lowagie.text.Chunk(accent));

		var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
		String by = auth == null ? "WAVE" : auth.getName();
		Font key = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8, navy);
		Font val = FontFactory.getFont(FontFactory.HELVETICA, 8, new java.awt.Color(0x1d, 0x29, 0x39));
		PdfPTable info = new PdfPTable(new float[] { 1f, 2f, 1f, 2f });
		info.setWidthPercentage(100);
		info.setSpacingBefore(12);
		info.setSpacingAfter(12);
		String[][] facts = { { "Generated on", stamp }, { "Prepared by", by },
				{ "Total records", String.format("%,d", records) }, { sheet == null ? "Classification" : "Section",
						sheet == null ? "Internal use only" : sheet } };
		for (String[] f : facts) {
			info.addCell(cell(f[0], key, tint, line, Element.ALIGN_LEFT));
			info.addCell(cell(f[1], val, java.awt.Color.WHITE, line, Element.ALIGN_LEFT));
		}
		doc.add(info);
	}

	private static Paragraph right(String text, Font font, float leading) {
		Paragraph p = new Paragraph(leading, text, font);
		p.setAlignment(Element.ALIGN_RIGHT);
		return p;
	}

	/** Rows below the header that hold anything. */
	private static int records(Sheet sheet, int cols, DataFormatter fmt) {
		int n = -1;
		for (Row r : sheet) {
			for (int c = 0; c < cols; c++) {
				Cell cell = r.getCell(c);
				if (cell != null && !fmt.formatCellValue(cell).isBlank()) {
					n++;
					break;
				}
			}
		}
		return Math.max(n, 0);
	}

	/** Ruled footer with "Page x of y"; the total is written into a placeholder when the document closes. */
	private static final class Footer extends PdfPageEventHelper {
		private final String title;
		private com.lowagie.text.pdf.PdfTemplate total;
		private final Font font = FontFactory.getFont(FontFactory.HELVETICA, 8, new java.awt.Color(0x5b, 0x66, 0x7a));

		Footer(String title) {
			this.title = title;
		}

		@Override
		public void onOpenDocument(PdfWriter w, Document d) {
			total = w.getDirectContent().createTemplate(30, 12);
		}

		@Override
		public void onEndPage(PdfWriter w, Document d) {
			PdfContentByte cb = w.getDirectContent();
			cb.setColorStroke(new java.awt.Color(0x30, 0x46, 0x75));
			cb.setLineWidth(1f);
			cb.moveTo(d.left(), d.bottom() - 10);
			cb.lineTo(d.right(), d.bottom() - 10);
			cb.stroke();
			float y = d.bottom() - 23;
			ColumnText.showTextAligned(cb, Element.ALIGN_LEFT, new Phrase("Digital Divide Data  |  " + title, font), d.left(), y, 0);
			ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT, new Phrase("Page " + w.getPageNumber() + " of", font), d.right() - 16, y, 0);
			cb.addTemplate(total, d.right() - 13, y);
		}

		@Override
		public void onCloseDocument(PdfWriter w, Document d) {
			// the writer has already moved on to the next page number when this runs
			ColumnText.showTextAligned(total, Element.ALIGN_LEFT, new Phrase(String.valueOf(w.getPageNumber() - 1), font), 0, 0, 0);
		}
	}

	private static PdfPCell cell(String text, Font font, java.awt.Color bg, java.awt.Color border, int align) {
		PdfPCell c = new PdfPCell(new Phrase(text, font));
		c.setBackgroundColor(bg);
		c.setBorderColor(border);
		c.setBorderWidth(0.8f);
		c.setPadding(font.getSize() < 7 ? 3.5f : 6);
		c.setHorizontalAlignment(align);
		c.setVerticalAlignment(Element.ALIGN_MIDDLE);
		return c;
	}

	private static int widthOf(Sheet sh) {
		int max = 0, seen = 0;
		for (Row r : sh) {
			if (seen++ > 50) break;
			max = Math.max(max, r.getLastCellNum());
		}
		return Math.max(max, 0);
	}
}
