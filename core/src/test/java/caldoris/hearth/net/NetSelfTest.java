package caldoris.hearth.net;

import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class NetSelfTest {
    static int failures = 0;
    static void check(String name, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + name); if (!ok) failures++; }

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/echo", ex -> {
            byte[] in = ex.getRequestBody().readAllBytes();
            String override = ex.getRequestHeaders().getFirst("X-HTTP-Method-Override");
            String resp = ex.getRequestMethod() + "|" + (override == null ? "" : override) + "|" + new String(in, StandardCharsets.UTF_8)
                    + "|" + ex.getRequestHeaders().getFirst("X-Test");
            byte[] out = resp.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, out.length);
            ex.getResponseBody().write(out); ex.close();
        });
        server.createContext("/missing", ex -> {
            byte[] out = "{\"error\":\"nope\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(404, out.length);
            ex.getResponseBody().write(out); ex.close();
        });
        server.createContext("/bytes", ex -> {
            byte[] out = new byte[]{0, 1, 2, (byte) 250};
            ex.sendResponseHeaders(200, out.length);
            ex.getResponseBody().write(out); ex.close();
        });
        server.createContext("/sse", ex -> {
            ex.getResponseHeaders().add("Content-Type", "text/event-stream");
            ex.sendResponseHeaders(200, 0);
            OutputStream o = ex.getResponseBody();
            o.write("event: put\ndata: {\"a\":1}\n\n".getBytes()); o.flush();
            try { Thread.sleep(150); } catch (InterruptedException ie) { }
            o.write("event: keep-alive\ndata: null\n\n".getBytes()); o.flush();
            o.close();
        });
        server.start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort();

        for (String which : new String[]{"UrlConnectionTransport", "JdkTransport"}) {
            Transport t = which.equals("JdkTransport") ? new JdkTransport() : new UrlConnectionTransport();
            java.lang.reflect.Field f = Transports.class.getDeclaredField("instance");
            f.setAccessible(true); f.set(null, t);
            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

            for (String m : new String[]{"POST", "PUT"}) {
                HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + "/echo")).header("X-Test", "hi");
                b = m.equals("POST") ? b.POST(HttpRequest.BodyPublishers.ofString("héllo")) : b.PUT(HttpRequest.BodyPublishers.ofString("héllo"));
                HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
                check(which + " " + m, r.statusCode() == 200 && r.body().equals(m + "||héllo|hi"));
            }
            HttpResponse<String> g = http.send(HttpRequest.newBuilder(URI.create(base + "/echo")).GET().build(), HttpResponse.BodyHandlers.ofString());
            check(which + " GET", g.body().startsWith("GET|"));
            HttpResponse<String> d = http.send(HttpRequest.newBuilder(URI.create(base + "/echo")).DELETE().build(), HttpResponse.BodyHandlers.ofString());
            check(which + " DELETE", d.body().startsWith("DELETE|"));
            HttpResponse<String> p = http.send(HttpRequest.newBuilder(URI.create(base + "/echo")).method("PATCH", HttpRequest.BodyPublishers.ofString("{}")).build(), HttpResponse.BodyHandlers.ofString());
            System.out.println("     PATCH arrived as: " + p.body());
            check(which + " PATCH (real or override)", p.statusCode() == 200 && (p.body().startsWith("PATCH|") || p.body().startsWith("POST|PATCH|")));
            HttpResponse<String> nf = http.send(HttpRequest.newBuilder(URI.create(base + "/missing")).GET().build(), HttpResponse.BodyHandlers.ofString());
            check(which + " 404 body readable", nf.statusCode() == 404 && nf.body().contains("nope"));
            HttpResponse<byte[]> by = http.send(HttpRequest.newBuilder(URI.create(base + "/bytes")).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            check(which + " bytes", Arrays.equals(by.body(), new byte[]{0, 1, 2, (byte) 250}));
            HttpResponse<Stream<String>> sse = http.send(HttpRequest.newBuilder(URI.create(base + "/sse")).header("Accept", "text/event-stream").GET().build(), HttpResponse.BodyHandlers.ofLines());
            List<String> lines; try (Stream<String> s = sse.body()) { lines = s.collect(Collectors.toList()); }
            check(which + " SSE lines", lines.contains("event: put") && lines.contains("event: keep-alive"));
            HttpResponse<Void> dis = http.sendAsync(HttpRequest.newBuilder(URI.create(base + "/echo")).GET().build(), HttpResponse.BodyHandlers.discarding()).get();
            check(which + " async+discarding", dis.statusCode() == 200);
        }
        server.stop(0);
        System.out.println(failures == 0 ? "ALL PASSED" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
