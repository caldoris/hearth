package caldoris.hearth.compat;

import java.awt.FileDialog;
import java.awt.GraphicsEnvironment;
import java.io.File;

public final class TinyFileDialogs {
    private TinyFileDialogs() {
    }

    public static String tinyfd_openFileDialog(String title, String defaultPath, PointerBuffer filterPatterns, String description,
                                               boolean allowMultiple) {
        return show(FileDialog.LOAD, title, defaultPath, filterPatterns);
    }

    public static String tinyfd_saveFileDialog(String title, String defaultPath, PointerBuffer filterPatterns, String description) {
        return show(FileDialog.SAVE, title, defaultPath, filterPatterns);
    }

    private static String show(int mode, String title, String defaultPath, PointerBuffer filters) {
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("No windowing available for a file window");
        }
        FileDialog dialog = new FileDialog((java.awt.Frame) null, title, mode);
        try {
            if (defaultPath != null && !defaultPath.isEmpty()) {
                File file = new File(defaultPath);
                if (file.getParentFile() != null) {
                    dialog.setDirectory(file.getParentFile().getPath());
                }
                if (mode == FileDialog.SAVE || !file.isDirectory()) {
                    dialog.setFile(file.getName());
                }
            }
            if (mode == FileDialog.LOAD && filters != null && !filters.items().isEmpty()) {
                dialog.setFile(filters.items().get(0));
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
