package caldoris.hearth.net;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.Duration;
import java.util.List;
import java.util.Map;

public final class UrlConnectionTransport implements Transport {
    @Override
    public Raw exchange(HttpRequest request, Duration connectTimeout, boolean followRedirects) throws IOException {
        URL url = request.uri().toURL();
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setInstanceFollowRedirects(followRedirects);
        conn.setConnectTimeout((int) connectTimeout.toMillis());
        Duration timeout = request.timeout();
        conn.setReadTimeout(timeout == null ? 0 : (int) timeout.toMillis());

        String method = request.method();
        boolean overridePatch = false;
        if ("PATCH".equals(method)) {
            if (!forcePatch(conn)) {
                conn.setRequestMethod("POST");
                conn.setRequestProperty("X-HTTP-Method-Override", "PATCH");
                overridePatch = true;
            }
        } else {
            conn.setRequestMethod(method);
        }

        for (Map.Entry<String, List<String>> header : request.headers().entrySet()) {
            for (String value : header.getValue()) {
                conn.addRequestProperty(header.getKey(), value);
            }
        }

        byte[] body = request.bodyBytes();
        if (body != null) {
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(body.length);
            OutputStream out = conn.getOutputStream();
            try {
                out.write(body);
            } finally {
                out.close();
            }
        } else if (overridePatch || "POST".equals(method) || "PUT".equals(method)) {
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(0);
            conn.getOutputStream().close();
        }

        int status = conn.getResponseCode();
        InputStream in = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (in == null) {
            in = new ByteArrayInputStream(new byte[0]);
        }
        return new Raw(status, in);
    }

    private static boolean forcePatch(HttpURLConnection conn) {
        try {
            setMethodField(HttpURLConnection.class, conn);
            try {
                Field delegate = conn.getClass().getDeclaredField("delegate");
                delegate.setAccessible(true);
                Object inner = delegate.get(conn);
                if (inner != null) {
                    setMethodField(HttpURLConnection.class, inner);
                }
            } catch (NoSuchFieldException plainHttp) {
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void setMethodField(Class<?> type, Object target) throws Exception {
        Field f = type.getDeclaredField("method");
        f.setAccessible(true);
        f.set(target, "PATCH");
    }
}
