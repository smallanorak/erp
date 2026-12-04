package com.liteerp.framework.excel;

import lombok.Getter;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.ClientAnchor;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Drawing;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * xlsx 读写工具。
 *
 * <p>刻意直接用 POI，不引 EasyExcel 之类的封装：导入是一个"用户会用错"的功能，
 * 出错时要能精确告诉用户第几行第几列错在哪，封装层的抽象反而挡路。</p>
 *
 * <p>约定：第 1 行为表头，表头文本即字段 key，数据从第 2 行开始。</p>
 */
public final class ExcelUtils {

    /** 单次导入行数上限。超过就分批，避免一次性把内存吃穿。 */
    public static final int MAX_DATA_ROWS = 5000;

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ExcelUtils() {
    }

    /**
     * 读取首个工作表的全部数据行。
     *
     * @return 每行的 rowNo（=Excel 行号，从 2 开始）与 key→value（key 为表头文本）
     */
    public static List<ExcelRow> read(InputStream in) throws IOException {
        List<ExcelRow> result = new ArrayList<>();
        try (Workbook workbook = new XSSFWorkbook(in)) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new IllegalArgumentException("Excel 中没有工作表");
            }
            Sheet sheet = workbook.getSheetAt(0);
            Row headerRow = sheet.getRow(0);
            if (headerRow == null) {
                throw new IllegalArgumentException("Excel 第 1 行必须为表头");
            }

            int lastCol = headerRow.getLastCellNum();
            List<String> headers = new ArrayList<>();
            for (int c = 0; c < lastCol; c++) {
                headers.add(text(headerRow.getCell(c)).trim());
            }

            int lastRow = sheet.getLastRowNum();
            for (int r = 1; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                Map<String, String> cells = new LinkedHashMap<>();
                boolean blank = true;
                for (int c = 0; c < headers.size(); c++) {
                    String header = headers.get(c);
                    if (header.isEmpty()) {
                        continue;
                    }
                    String value = text(row.getCell(c)).trim();
                    cells.put(header, value);
                    if (!value.isEmpty()) {
                        blank = false;
                    }
                }
                if (blank) {
                    continue;
                }
                result.add(new ExcelRow(r + 1, cells));
            }
        }
        if (result.size() > MAX_DATA_ROWS) {
            throw new IllegalArgumentException("单次最多导入 " + MAX_DATA_ROWS + " 行，当前 " + result.size() + " 行");
        }
        return result;
    }

    /**
     * 生成导入模板：表头加粗、灰底、冻结首行，第 2 行给一条示例，列提示写在单元格批注里。
     *
     * <p>提示不单独占行，是为了让"下载模板 → 改内容 → 上传"三步闭环，
     * 文件里除了表头和示例之外没有别的行会干扰解析。</p>
     */
    public static void writeTemplate(OutputStream out, List<Column> columns) throws IOException {
        try (Workbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("导入模板");

            CellStyle headerStyle = workbook.createCellStyle();
            Font font = workbook.createFont();
            font.setBold(true);
            headerStyle.setFont(font);
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);
            headerStyle.setBorderBottom(BorderStyle.THIN);

            Drawing<?> drawing = sheet.createDrawingPatriarch();

            Row header = sheet.createRow(0);
            Row sample = sheet.createRow(1);
            for (int i = 0; i < columns.size(); i++) {
                Column col = columns.get(i);
                Cell cell = header.createCell(i);
                cell.setCellValue(col.getHeader());
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, Math.min(255, (col.getHeader().length() * 3 + 8)) * 256);

                // 每个批注必须独占 anchor，复用同一个 anchor 会被 POI 判定为同一单元格重复批注
                ClientAnchor anchor = workbook.getCreationHelper().createClientAnchor();
                anchor.setCol1(i);
                anchor.setCol2(i + 4);
                anchor.setRow1(0);
                anchor.setRow2(4);
                Comment comment = drawing.createCellComment(anchor);
                comment.setString(workbook.getCreationHelper().createRichTextString(
                        (col.isRequired() ? "【必填】" : "【选填】") + col.getHint()));
                cell.setCellComment(comment);

                sample.createCell(i).setCellValue(col.getSample() == null ? "" : col.getSample());
            }
            sheet.createFreezePane(0, 1);

            workbook.write(out);
        }
    }

    /**
     * 单元格转字符串。数字去掉无意义的尾随 0，日期按 yyyy-MM-dd HH:mm:ss 输出。
     */
    private static String text(Cell cell) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType() == CellType.FORMULA
                ? cell.getCachedFormulaResultType() : cell.getCellType();
        return switch (type) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    LocalDateTime dt = cell.getLocalDateTimeCellValue();
                    yield dt.format(DATE_TIME);
                }
                double d = cell.getNumericCellValue();
                yield BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            default -> "";
        };
    }

    /** 一行数据 */
    @Getter
    public static class ExcelRow {
        /** Excel 行号，用于错误提示 */
        private final int rowNo;
        private final Map<String, String> cells;

        public ExcelRow(int rowNo, Map<String, String> cells) {
            this.rowNo = rowNo;
            this.cells = cells;
        }

        public String get(String header) {
            String v = cells.get(header);
            return v == null ? "" : v;
        }

        public String get(String header, String defaultValue) {
            String v = get(header);
            return v.isEmpty() ? defaultValue : v;
        }
    }

    /** 模板列定义 */
    @Getter
    public static class Column {
        private final String header;
        private final boolean required;
        private final String hint;
        private final String sample;

        public Column(String header, boolean required, String hint, String sample) {
            this.header = header;
            this.required = required;
            this.hint = hint;
            this.sample = sample;
        }
    }
}