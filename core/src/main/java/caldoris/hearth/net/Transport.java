package caldoris.hearth.net;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;

public interface Transport {
    final class Raw {
        public final int status;
        public final InputStream body;

        public Raw(int status, InputStream body) {
            this.status = status;
            this.body = body;
        }
    }

    Raw exchange(HttpRequest request, Duration connectTimeout, boolean followRedirects)
            throws IOException, InterruptedException;
}
