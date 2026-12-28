package caldoris.hearth.net;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class JdkTransport implements Transport {
    private final Map<String, HttpClient> clients = new ConcurrentHashMap<>();

    private HttpClient client(Duration connectTimeout, boolean follow) {
        return clients.computeIfAbsent(connectTimeout.toMillis() + ":" + follow, k -> HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(follow ? HttpClient.Redirect.NORMAL : HttpClient.Redirect.NEVER)
                .build());
    }

    @Override
    public Raw exchange(caldoris.hearth.net.HttpRequest request, Duration connectTimeout, boolean followRedirects)
            throws IOException, InterruptedException {
        java.net.http.HttpRequest.Builder builder = java.net.http.HttpRequest.newBuilder(request.uri());
        if (request.timeout() != null) {
            builder.timeout(request.timeout());
        }
        for (Map.Entry<String, List<String>> header : request.headers().entrySet()) {
            for (String value : header.getValue()) {
                builder.header(header.getKey(), value);
            }
        }
        byte[] body = request.bodyBytes();
        builder.method(request.method(), body == null
                ? java.net.http.HttpRequest.BodyPublishers.noBody()
                : java.net.http.HttpRequest.BodyPublishers.ofByteArray(body));
        java.net.http.HttpResponse<java.io.InputStream> response = client(connectTimeout, followRedirects)
                .send(builder.build(), java.net.http.HttpResponse.BodyHandlers.ofInputStream());
        return new Raw(response.statusCode(), response.body());
    }
}
