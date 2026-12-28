package caldoris.hearth.net;

final class Transports {
    private static volatile Transport instance;

    private Transports() { }

    static Transport get() {
        Transport t = instance;
        if (t == null) {
            synchronized (Transports.class) {
                t = instance;
                if (t == null) {
                    t = create();
                    instance = t;
                }
            }
        }
        return t;
    }

    private static Transport create() {
        try {
            Class.forName("java.net.http.HttpClient");
            return (Transport) Class.forName("caldoris.hearth.net.JdkTransport").getDeclaredConstructor().newInstance();
        } catch (Throwable notAvailable) {
            return new UrlConnectionTransport();
        }
    }
}
