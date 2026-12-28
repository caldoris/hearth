package caldoris.hearth.client;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryUtil;

import java.awt.FileDialog;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

public final class TinyFileDialogs {
    private TinyFileDialogs() {
    }

    public static String tinyfd_openFileDialog(CharSequence title, CharSequence defaultPath, PointerBuffer filterPatterns,
                                               CharSequence description, boolean allowMultiple) {
        return show(FileDialog.LOAD, title, defaultPath, patterns(filterPatterns));
    }

    public static String tinyfd_saveFileDialog(CharSequence title, CharSequence defaultPath, PointerBuffer filterPatterns,
                                               CharSequence description) {
        return show(FileDialog.SAVE, title, defaultPath, patterns(filterPatterns));
    }

    private static List<String> patterns(PointerBuffer buffer) {
        List<String> patterns = new ArrayList<>();
        if (buffer != null) {
            for (int i = buffer.position(); i < buffer.limit(); i++) {
                patterns.add(MemoryUtil.memUTF8(buffer.get(i)));
            }
        }
        return patterns;
    }

    private static String show(int mode, CharSequence title, CharSequence defaultPath, List<String> patterns) {
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("No windowing available for a file window");
        }
        FileDialog dialog = new FileDialog((java.awt.Frame) null, String.valueOf(title), mode);
        try {
            String start = defaultPath == null ? "" : defaultPath.toString();
            if (!start.isEmpty()) {
                File file = new File(start);
                if (file.getParentFile() != null) {
                    dialog.setDirectory(file.getParentFile().getPath());
                }
                if (mode == FileDialog.SAVE || !file.isDirectory()) {
                    dialog.setFile(file.getName());
                }
            }
            if (mode == FileDialog.LOAD && !patterns.isEmpty()) {
                dialog.setFile(patterns.get(0));
            }
            dialog.setAlwaysOnTop(true);
            dialog.setVisible(true);
            if (dialog.getFile() == null) {
                return null;
            }
            return new File(dialog.getDirectory(), dialog.getFile()).getPath();
        } finally {
            dialog.dispose();
        }
    }
}
