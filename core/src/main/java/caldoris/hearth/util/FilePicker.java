package caldoris.hearth.util;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class FilePicker {
    private FilePicker() {
    }

    private static final String WINDOWS_HEAD = "Add-Type -AssemblyName System.Windows.Forms;"
            + "[Console]::OutputEncoding=[System.Text.Encoding]::UTF8;"
            + "$o=New-Object System.Windows.Forms.Form;$o.TopMost=$true;";
    private static final String WINDOWS_TAIL = "$d.Title=$env:HEARTH_TITLE;$d.Filter='PNG images (*.png)|*.png';"
            + "if($d.ShowDialog($o) -eq 'OK'){[Console]::Write($d.FileName)}";

    public static String open(String title) throws IOException {
        return show(false, title, "");
    }

    public static String save(String title, String suggestedName) throws IOException {
        return show(true, title, suggestedName);
    }

    private static String show(boolean save, String title, String name) throws IOException {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            String dialog = save
                    ? "$d=New-Object System.Windows.Forms.SaveFileDialog;$d.FileName=$env:HEARTH_NAME;$d.DefaultExt='png';"
                    : "$d=New-Object System.Windows.Forms.OpenFileDialog;";
            return run(title, name, Arrays.asList("powershell.exe", "-NoProfile", "-STA", "-Command",
                    WINDOWS_HEAD + dialog + WINDOWS_TAIL));
        }
        if (os.contains("mac")) {
            String choose = save
                    ? "POSIX path of (choose file name with prompt (item 1 of argv) default name (item 2 of argv))"
                    : "POSIX path of (choose file with prompt (item 1 of argv) of type {\"png\"})";
            return run(title, name, Arrays.asList("osascript", "-e", "on run argv", "-e", choose, "-e", "end run", title, name));
        }
        List<String> zenity = new ArrayList<String>(Arrays.asList("zenity", "--file-selection", "--title=" + title, "--file-filter=*.png"));
        if (save) {
            zenity.add("--save");
            zenity.add("--confirm-overwrite");
            zenity.add("--filename=" + name);
        }
        try {
            return run(title, name, zenity);
        } catch (IOException e) {
            String start = new File(System.getProperty("user.home", "."), name).getPath();
            return run(title, name, Arrays.asList("kdialog", "--title", title,
                    save ? "--getsavefilename" : "--getopenfilename", start, "*.png"));
        }
    }

    private static String run(String title, String name, List<String> command) throws IOException {
        File errors = File.createTempFile("hearth-picker", ".log");
        try {
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.environment().put("HEARTH_TITLE", title);
            builder.environment().put("HEARTH_NAME", name);
            builder.redirectError(errors);
            Process process = builder.start();
            process.getOutputStream().close();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = process.getInputStream()) {
                byte[] buffer = new byte[1024];
                for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                    out.write(buffer, 0, read);
                }
            }
            int code = process.waitFor();
            String path = new String(out.toByteArray(), StandardCharsets.UTF_8).trim();
            if (code == 0) {
                return path.isEmpty() ? null : path;
            }
            if (code == 1 && !command.get(0).startsWith("powershell")) {
                return null;
            }
            throw new IOException("The file window closed with error " + code);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (!errors.delete()) {
                errors.deleteOnExit();
            }
        }
    }
}
