package caldoris.hearth.net;

import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class HttpRequest {
    private final URI uri;
    private final Duration timeout;
    private final String method;
    private final byte[] body;
    private final Map<String, List<String>> headers;

    private HttpRequest(Builder b) {
        this.uri = b.uri;
        this.timeout = b.timeout;
        this.method = b.method;
        this.body = b.body;
        this.headers = Collections.unmodifiableMap(new LinkedHashMap<String, List<String>>(b.headers));
    }

    public URI uri() { return uri; }
    public Duration timeout() { return timeout; }
    public String method() { return method; }
    public byte[] bodyBytes() { return body; }
    public Map<String, List<String>> headers() { return headers; }

    public static Builder newBuilder() { return new Builder(); }

    public static Builder newBuilder(URI uri) { return new Builder().uri(uri); }

    public static final class Builder {
        private URI uri;
        private Duration timeout;
        private String method = "GET";
        private byte[] body;
        private final Map<String, List<String>> headers = new LinkedHashMap<String, List<String>>();

        private Builder() { }

        public Builder uri(URI uri) { this.uri = uri; return this; }
        public Builder timeout(Duration timeout) { this.timeout = timeout; return this; }

        public Builder header(String name, String value) {
            List<String> values = headers.get(name);
            if (values == null) {
                values = new ArrayList<String>();
                headers.put(name, values);
            }
            values.add(value);
            return this;
        }

        public Builder GET() { this.method = "GET"; this.body = null; return this; }
        public Builder DELETE() { this.method = "DELETE"; this.body = null; return this; }
        public Builder POST(BodyPublisher p) { this.method = "POST"; this.body = p.bytes; return this; }
        public Builder PUT(BodyPublisher p) { this.method = "PUT"; this.body = p.bytes; return this; }

        public Builder method(String method, BodyPublisher p) {
            this.method = method;
            this.body = p == null ? null : p.bytes;
            return this;
        }

        public HttpRequest build() {
            if (uri == null) {
                throw new IllegalStateException("No URI");
            }
            return new HttpRequest(this);
        }
    }

    public static final class BodyPublisher {
        final byte[] bytes;

        BodyPublisher(byte[] bytes) { this.bytes = bytes; }
    }

    public static final class BodyPublishers {
        private BodyPublishers() { }

        public static BodyPublisher ofString(String s) { return ofString(s, StandardCharsets.UTF_8); }

        public static BodyPublisher ofString(String s, Charset cs) { return new BodyPublisher(s.getBytes(cs)); }

        public static BodyPublisher ofByteArray(byte[] b) { return new BodyPublisher(b); }

        public static BodyPublisher noBody() { return new BodyPublisher(new byte[0]); }
    }
}
