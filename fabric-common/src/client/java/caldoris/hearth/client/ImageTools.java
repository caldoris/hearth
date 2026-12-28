package caldoris.hearth.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import javax.imageio.ImageIO;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

public final class ImageTools {
    private ImageTools() {
    }

    public static Path screenshotsDir() {
        return FabricLoader.getInstance().getGameDir().resolve("screenshots");
    }

    public static Path uniquePath(String base, String extension) {
        Path dir = screenshotsDir();
        String clean = base.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (clean.isEmpty()) {
            clean = "screenshot";
        }
        Path candidate = dir.resolve(clean + "." + extension);
        for (int n = 2; Files.exists(candidate); n++) {
            candidate = dir.resolve(clean + " (" + n + ")." + extension);
        }
        return candidate;
    }

    public static Path saveToScreenshots(byte[] bytes, String extension) throws IOException {
        Files.createDirectories(screenshotsDir());
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss"));
        Path target = uniquePath(stamp + "_from-chat", extension);
        Files.write(target, bytes);
        return target;
    }

    public static void copyImage(Path file, Consumer<String> status) {
        Thread thread = new Thread(() -> {
            String result = null;
            try {
                if (!java.awt.GraphicsEnvironment.isHeadless()) {
                    BufferedImage image = ImageIO.read(file.toFile());
                    if (image != null) {
                        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new ImageSelection(image), null);
                        result = "Copied the picture to your clipboard.";
                    }
                }
            } catch (Throwable ignored) {
            }
            if (result == null && copyWithSystemTools(file)) {
                result = "Copied the picture to your clipboard.";
            }
            if (result == null) {
                String path = file.toAbsolutePath().toString();
                Minecraft.getInstance().execute(() -> Minecraft.getInstance().keyboardHandler.setClipboard(path));
                result = "Couldn't copy the picture itself, so its file path is on your clipboard instead.";
            }
            String finalResult = result;
            Minecraft.getInstance().execute(() -> status.accept(finalResult));
        }, "hearth-picture-copy");
        thread.setDaemon(true);
        thread.start();
    }

    private static boolean copyWithSystemTools(Path file) {
        try {
            String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
            Process process;
            if (os.contains("win")) {
                String path = file.toAbsolutePath().toString().replace("'", "''");
                String script = "Add-Type -AssemblyName System.Windows.Forms; Add-Type -AssemblyName System.Drawing; "
                        + "$i=[System.Drawing.Image]::FromFile('" + path + "'); "
                        + "[System.Windows.Forms.Clipboard]::SetImage($i); $i.Dispose()";
                process = new ProcessBuilder("powershell.exe", "-NoProfile", "-STA", "-Command", script).redirectErrorStream(true).start();
            } else {
                Path png = file;
                if (!file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".png")) {
                    BufferedImage image = ImageIO.read(file.toFile());
                    if (image == null) {
                        return false;
                    }
                    png = Files.createTempFile("hearth-copy", ".png");
                    ImageIO.write(image, "png", png.toFile());
                    png.toFile().deleteOnExit();
                }
                String p = png.toAbsolutePath().toString().replace("'", "'\\''");
                String command = os.contains("mac")
                        ? "osascript -e 'set the clipboard to (read (POSIX file \"" + p + "\") as \u00abclass PNGf\u00bb)'"
                        : "(wl-copy --type image/png < '" + p + "') || (xclip -selection clipboard -t image/png -i '" + p + "')";
                process = new ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start();
            }
            if (!process.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return false;
            }
            return process.exitValue() == 0;
        } catch (IOException | InterruptedException | RuntimeException e) {
            return false;
        }
    }

    public static void showInFolder(Path file) throws IOException {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        String path = file.toAbsolutePath().normalize().toString();
        if (os.contains("win")) {
            new ProcessBuilder("explorer.exe", "/select,", path).start();
        } else if (os.contains("mac")) {
            new ProcessBuilder("open", "-R", path).start();
        } else {
            new ProcessBuilder("xdg-open", file.toAbsolutePath().getParent().toString()).start();
        }
    }

    private static final class ImageSelection implements Transferable {
        private final BufferedImage image;

        ImageSelection(BufferedImage image) {
            this.image = image;
        }

        @Override
        public DataFlavor[] getTransferDataFlavors() {
            return new DataFlavor[]{DataFlavor.imageFlavor};
        }

        @Override
        public boolean isDataFlavorSupported(DataFlavor flavor) {
            return DataFlavor.imageFlavor.equals(flavor);
        }

        @Override
        public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(flavor)) {
                throw new UnsupportedFlavorException(flavor);
            }
            return image;
        }
    }
}
