package bai08.util;

import java.io.Closeable;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;

/**
 * Ghi log CSV (UTF-8). Tự tạo thư mục cha nếu chưa có.
 * Trường chứa dấu phẩy hoặc dấu nháy được đặt trong dấu nháy kép theo RFC 4180.
 */
public final class CsvLog implements Closeable {

    private final PrintWriter out;
    private final String path;

    public CsvLog(String path, String header) throws IOException {
        this.path = path;
        Path p = Paths.get(path).toAbsolutePath();
        if (p.getParent() != null) {
            Files.createDirectories(p.getParent());
        }
        this.out = new PrintWriter(Files.newBufferedWriter(p, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE), true);
        this.out.println(header);
    }

    public synchronized void row(Object... cols) {
        if (out == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cols.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(escape(cols[i]));
        }
        out.println(sb);
    }

    private static String escape(Object o) {
        String s = o == null ? "" : o.toString();
        s = s.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
        if (s.indexOf(',') >= 0 || s.indexOf('"') >= 0) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    public String getPath() {
        return path;
    }

    @Override
    public synchronized void close() {
        out.flush();
        out.close();
    }
}
