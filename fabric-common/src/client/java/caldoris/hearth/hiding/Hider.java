package caldoris.hearth.hiding;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class Hider {
    public static final Logger LOGGER = LoggerFactory.getLogger("hearth-hiding");

    private static final ExecutorService LOG_EXECUTOR = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1024),
            r -> {
                Thread t = new Thread(r, "Hiding-Log-Worker");
                t.setDaemon(true);
                return t;
            },
            new ThreadPoolExecutor.DiscardPolicy());

    private Hider() {
    }

    public static void logInfoAsync(String format, Object... args) {
        LOG_EXECUTOR.execute(() -> LOGGER.info(format, args));
    }
}
