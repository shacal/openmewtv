package fi.rembo.openmewtv;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

// Run inside the target emulator. No TV Provider, production listener or Internet access needed.
public final class OneShotTest {

    private static final class Test implements AutoCloseable {
        final BlockingQueue<String> results = new LinkedBlockingQueue<>();
        final AtomicInteger count = new AtomicInteger();
        final OneShot server;
        final Thread listener;
        final int port;
        Test(int lifetime) throws Exception {
            server = new OneShot(InetAddress.getByName("127.0.0.1"), lifetime, data -> {
                count.incrementAndGet();
                results.add(data == null ? "failed" : new String(data, StandardCharsets.UTF_8));
            });
            port = URI.create(server.url).getPort();
            listener = new Thread(server::listen);
            listener.start();
        }
        Socket connect() throws Exception {
            Socket s = new Socket();
            s.connect(new InetSocketAddress("127.0.0.1", port), 1000);
            s.setSoTimeout(2000);
            return s;
        }
        String headers() {
            return "POST /channels HTTP/1.1\r\nHost: localhost\r\nAuthorization: Bearer "
                    + server.token + "\r\nContent-Length: 3\r\n\r\n";
        }
        void refused() throws Exception {
            listener.join(1200);
            check(!listener.isAlive());
            try (Socket ignored = connect()) { throw new AssertionError(); }
            catch (IOException expected) {}
        }
        void result(String expected) throws Exception {
            check(expected.equals(results.poll(2, TimeUnit.SECONDS)));
            refused();
            check(count.get() == 1);
        }
        public void close() { server.close(); }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void send(Socket s, String text) throws IOException {
        s.getOutputStream().write(text.getBytes(StandardCharsets.US_ASCII));
    }

    private static String response(Socket s) throws IOException {
        return new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII)).readLine();
    }

    public static void main(String[] args) throws Exception {
        try (Test t = new Test(5000); Socket slow = t.connect(); Socket first = t.connect()) {
            send(slow, "POST /channels HTTP/1.1\r\n");
            send(first, t.headers());
            t.refused(); // The port must close even with the whole body withheld.
            check(t.results.isEmpty());
            send(first, "one");
            check(response(first).contains("202"));
            t.result("one");
        }
        try (Test t = new Test(5000); Socket a = t.connect(); Socket b = t.connect()) {
            CountDownLatch gate = new CountDownLatch(1);
            Thread other = new Thread(() -> {
                try { gate.await(); send(a, t.headers() + "aaa"); }
                catch (Exception lost) {}
            });
            other.start();
            gate.countDown();
            try { send(b, t.headers() + "bbb"); } catch (IOException lost) {}
            other.join();
            String winner = t.results.poll(2, TimeUnit.SECONDS);
            check("aaa".equals(winner) || "bbb".equals(winner));
            t.refused();
            check(t.count.get() == 1);
        }
        try (Test t = new Test(5000)) {
            for (int i = 0; i < 6; i++) try (Socket s = t.connect()) {
                send(s, t.headers().replace(t.server.token, "bad"));
                check(response(s).contains("403"));
            }
            t.result("failed");
        }
        for (String invalid : new String[]{"65537", "0", "3\r\nContent-Length: 3",
                "3\r\nTransfer-Encoding: chunked", "3\r\nExpect: 100-continue"}) {
            try (Test t = new Test(3000); Socket s = t.connect()) {
                send(s, t.headers().replace("Length: 3", "Length: " + invalid));
                check(response(s).contains("400"));
                t.result("failed");
            }
        }
        try (Test t = new Test(3000); Socket s = t.connect()) {
            send(s, t.headers() + "x");
            s.shutdownOutput();
            t.result("failed");
        }
        try (Test t = new Test(3000); Socket s = t.connect()) {
            send(s, t.headers());
            t.refused();
            t.server.close();
            check(t.results.poll(100, TimeUnit.MILLISECONDS) == null);
        }
        try (Test t = new Test(150)) { t.result("failed"); }
        try (Test t = new Test(300); Socket s = t.connect()) {
            send(s, t.headers());
            t.result("failed");
        }
        System.out.println("OneShotTest passed");
    }
}
