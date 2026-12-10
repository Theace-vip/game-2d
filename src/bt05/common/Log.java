package bt05.common;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Ghi log ra man hinh console va ra tep trong thu muc logs/.
 * Dung cho ca server va client (moi tien trinh mot tep rieng).
 */
public final class Log {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private static PrintWriter file;
    private static String process = "app";

    private Log() {
    }

    /** Mo tep log rieng cho tien trinh (vi du "server" hoac "client"). */
    public static synchronized void init(String processName) {
        process = processName;
        try {
            File dir = new File("logs");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            String name = processName + "-"
                    + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".log";
            file = new PrintWriter(new FileOutputStream(new File(dir, name)), true);
            file.println("# log cua tien trinh " + processName + " - nhom 05 (G051)");
        } catch (Exception e) {
            System.err.println("Khong mo duoc tep log: " + e.getMessage());
        }
    }

    public static void info(String message) {
        write("INFO", message);
    }

    public static void warn(String message) {
        write("WARN", message);
    }

    public static void error(String message) {
        write("ERROR", message);
    }

    private static synchronized void write(String level, String message) {
        String line = LocalDateTime.now().format(TS) + " [" + level + "] [" + process + "] " + message;
        System.out.println(line);
        if (file != null) {
            file.println(line);
        }
    }
}
