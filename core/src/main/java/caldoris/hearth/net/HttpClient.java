package caldoris.hearth.net;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

public final class HttpClient {
    public enum Redirect { NEVER, NORMAL, ALWAYS }

    private static final ExecutorService ASYNC = Executors.newCachedThreadPool(new ThreadFactory() {
        private final AtomicInteger count = new AtomicInteger();

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "hearth-http-" + count.incrementAndGet());
            t.setDaemon(true);
            return t;
        }
    });

    private static final long SLOW_MILLIS = 2500L;

    private final Duration connectTimeout;
    private final boolean followRedirects;
    private final Transport transport;

    private HttpClient(Builder b) {
        this.connectTimeout = b.connectTimeout == null ? Duration.ofSeconds(10) : b.connectTimeout;
        this.followRedirects = b.redirect != Redirect.NEVER;
        this.transport = Transports.get();
    }

    public static Builder newBuilder() { return new Builder(); }

    public static final class Builder {
        private Duration connectTimeout;
        private Redirect redirect = Redirect.NEVER;

        private Builder() { }

        public Builder connectTimeout(Duration d) { this.connectTimeout = d; return this; }

        public Builder followRedirects(Redirect r) { this.redirect = r; return this; }

        public HttpClient build() { return new HttpClient(this); }
    }

    public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler)
            throws IOException, InterruptedException {
        long started = System.nanoTime();
        int status = -1;
        try {
            Transport.Raw raw = transport.exchange(request, connectTimeout, followRedirects);
            status = raw.status;
            T body = handler.read(raw.body);
            return new HttpResponse<T>(raw.status, body);
        } finally {
            long millis = (System.nanoTime() - started) / 1000000L;
            if (millis >= SLOW_MILLIS) {
                System.err.println("[Hearth] slow request (" + millis + " ms, HTTP " + status + "): " + request.method() + " "
                        + request.uri().getHost() + request.uri().getPath());
            }
        }
    }

    public <T> CompletableFuture<HttpResponse<T>> sendAsync(final HttpRequest request,
                                                            final HttpResponse.BodyHandler<T> handler) {
        final CompletableFuture<HttpResponse<T>> future = new CompletableFuture<HttpResponse<T>>();
        ASYNC.submit(new Callable<Void>() {
            @Override
            public Void call() {
                try {
                    future.complete(send(request, handler));
                } catch (Throwable t) {
                    future.completeExceptionally(t);
                }
                return null;
            }
        });
        return future;
    }
}
