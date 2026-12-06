package com.driveralert.export;

import java.io.IOException;
import java.io.Writer;
import java.util.List;

public final class CsvExporter {
    private CsvExporter() {}

    public static void row(Writer writer, List<?> cells) throws IOException {
        String separator = "";
        for (Object cell : cells) {
            writer.write(separator);
            writer.write(field(cell));
            separator = ",";
        }
        writer.write("\r\n");
    }

    static String field(Object cell) {
        if (cell == null || cell instanceof Double value && !Double.isFinite(value)
                || cell instanceof Float value && !Float.isFinite(value)) {
            return "";
        }
        String value = cell.toString();
        if (cell instanceof CharSequence && formula(value)) {
            value = "'" + value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static boolean formula(String value) {
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if ("=+-@\t\r\n＝＋－＠".indexOf(character) >= 0) {
                return true;
            }
            if (!Character.isWhitespace(character) && !Character.isSpaceChar(character)
                    && Character.getType(character) != Character.FORMAT) {
                return false;
            }
        }
        return false;
    }
}
