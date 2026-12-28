package caldoris.hearth.net;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

public final class HttpResponse<T> {
    private final int status;
    private final T body;

    HttpResponse(int status, T body) {
        this.status = status;
        this.body = body;
    }

    public int statusCode() { return status; }

    public T body() { return body; }

    public interface BodyHandler<T> {
        T read(InputStream in) throws IOException;
    }

    public static final class BodyHandlers {
        private BodyHandlers() { }

        public static BodyHandler<String> ofString() {
            return new BodyHandler<String>() {
                @Override
                public String read(InputStream in) throws IOException {
                    return new String(readAll(in), StandardCharsets.UTF_8);
                }
            };
        }

        public static BodyHandler<byte[]> ofByteArray() {
            return new BodyHandler<byte[]>() {
                @Override
                public byte[] read(InputStream in) throws IOException {
                    return readAll(in);
                }
            };
        }

        public static BodyHandler<Stream<String>> ofLines() {
            return new BodyHandler<Stream<String>>() {
                @Override
                public Stream<String> read(final InputStream in) throws IOException {
                    final BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                    return reader.lines().onClose(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                reader.close();
                            } catch (IOException ignored) {
                            }
                        }
                    });
                }
            };
        }

        public static BodyHandler<Void> discarding() {
            return new BodyHandler<Void>() {
                @Override
                public Void read(InputStream in) {
                    try {
                        byte[] sink = new byte[4096];
                        while (in.read(sink) >= 0) {
                        }
                    } catch (IOException ignored) {
                    } finally {
                        try {
                            in.close();
                        } catch (IOException ignored) {
                        }
                    }
                    return null;
                }
            };
        }
    }

    static byte[] readAll(InputStream in) throws IOException {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) >= 0) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }
}
