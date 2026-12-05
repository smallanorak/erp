package com.liteerp.framework.excel;

import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 导出响应封装。
 *
 * <p>文件名用 RFC 5987 的 {@code filename*} 形式，中文文件名在各浏览器都能正常落地；
 * 同时保留 ASCII 兜底名，避免个别客户端拿到乱码。</p>
 */
public final class ExcelExporter {

    private ExcelExporter() {
    }

    public static void send(HttpServletResponse response, String fileName, String sheetName,
                            List<String> headers, List<List<Object>> rows) {
        try {
            String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setCharacterEncoding("UTF-8");
            response.setHeader("Content-Disposition",
                    "attachment; filename=\"export.xlsx\"; filename*=UTF-8''" + encoded + ".xlsx");
            response.setHeader("Access-Control-Expose-Headers", "Content-Disposition");
            ExcelUtils.write(response.getOutputStream(), sheetName, headers, rows);
            response.flushBuffer();
        } catch (IOException e) {
            throw new IllegalStateException("导出失败：" + e.getMessage(), e);
        }
    }
}