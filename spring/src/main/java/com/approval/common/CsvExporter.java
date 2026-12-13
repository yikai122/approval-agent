package com.approval.common;

import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.PrintWriter;

/**
 * 极简 CSV 导出：UTF-8 BOM、RFC 4180 引号转义、公式注入防护。
 * 只服务审计/登录日志两个只读导出，不引入 Excel 依赖。
 */
public final class CsvExporter {

    private CsvExporter() {
    }

    public static PrintWriter begin(HttpServletResponse response, String filename) throws IOException {
        response.setContentType("text/csv;charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"");
        PrintWriter writer = response.getWriter();
        writer.write('\uFEFF');
        return writer;
    }

    public static void row(PrintWriter writer, Object... values) {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                writer.print(',');
            }
            writer.print(cell(values[i]));
        }
        writer.print("\r\n");
    }

    static String cell(Object value) {
        String text = value == null ? "" : String.valueOf(value);
        if (!text.isEmpty() && "=+-@\t\r\n".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
