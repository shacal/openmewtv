package fi.rembo.openmewtv;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

// One arming per instance. The HTTP peer can only submit bytes for local review.
final class OneShot implements Closeable {
    static final int LIFETIME = 90000, LIMIT = 65536;
    private static final int MAX_ATTEMPTS = 6, MAX_CLIENTS = 2;
    private final ServerSocket server = new ServerSocket();
    private final ExecutorService readers = Executors.newFixedThreadPool(MAX_CLIENTS);
    private final Set<Socket> clients = new HashSet<>();
    private final long deadline;
    private final Consumer<byte[]> result;
    final String token, url;
    private boolean claimed, closed, started;

    OneShot(InetAddress address, int lifetime, Consumer<byte[]> result) throws IOException {
        this.result = result;
        deadline = after(lifetime);
        byte[] random = new byte[24];
        new SecureRandom().nextBytes(random);
        token = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        try {
            server.bind(new InetSocketAddress(address, 0), MAX_CLIENTS);
            url = "http://" + address.getHostAddress() + ":" + server.getLocalPort() + "/channels";
        } catch (IOException | RuntimeException error) {
            close();
            throw error;
        }
    }

    private static long after(int ms) { return System.nanoTime() + ms * 1000000L; }

    private int remaining(long until) throws IOException {
        long left = Math.min(until, deadline) - System.nanoTime();
        if (left <= 0) throw new IOException();
        return (int) Math.max(1, left / 1000000L);
    }

    void listen() {
        synchronized (this) {
            if (started || closed) return;
            started = true;
        }
        try {
            for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
                server.setSoTimeout(remaining(deadline));
                Socket client = server.accept();
                synchronized (this) {
                    if (closed || claimed || clients.size() >= MAX_CLIENTS) {
                        quiet(client);
                        continue;
                    }
                    clients.add(client);
                    readers.execute(() -> receive(client));
                }
            }
            // Let already accepted requests finish, but admit no more.
            synchronized (this) {
                quiet(server);
                if (clients.isEmpty()) finish(null);
            }
        } catch (IOException error) {
            synchronized (this) {
                if (!claimed) finish(null);
            }
        }
    }

    private synchronized boolean claim(Socket winner) {
        if (closed || claimed || System.nanoTime() >= deadline) return false;
        claimed = true;
        quiet(server);
        for (Socket other : clients) if (other != winner) quiet(other);
        return true;
    }

    private void receive(Socket socket) {
        boolean winner = false;
        byte[] body = null;
        try (Socket client = socket) {
            InputStream in = client.getInputStream();
            String[] lines = headers(client, in);
            if (lines.length == 0 || !"POST /channels HTTP/1.1".equals(lines[0])) return;
            String auth = null;
            boolean malformed = false;
            Map<String,String> headers = new HashMap<>();
            for (int i = 1; i < lines.length; i++) {
                int colon = lines[i].indexOf(':');
                if (colon < 1) { malformed = true; continue; }
                String key = lines[i].substring(0, colon).toLowerCase(Locale.ROOT);
                String value = lines[i].substring(colon + 1).trim();
                if (!key.matches("[a-z0-9-]+") || headers.put(key, value) != null) malformed = true;
                if ("authorization".equals(key) && MessageDigest.isEqual(
                        ("Bearer " + token).getBytes(StandardCharsets.US_ASCII),
                        value.getBytes(StandardCharsets.US_ASCII))) auth = value;
            }
            if (auth == null) { respond(client, "403 Forbidden"); return; }
            if (!claim(client)) return;
            winner = true;
            String length = headers.get("content-length");
            if (malformed || headers.containsKey("transfer-encoding") || headers.containsKey("expect")
                    || headers.containsKey("content-encoding") || !headers.containsKey("host")
                    || length == null || !length.matches("[1-9][0-9]{0,4}") || Integer.parseInt(length) > LIMIT) {
                respond(client, "400 Bad Request");
                return;
            }
            byte[] data = new byte[Integer.parseInt(length)];
            long until = after(8000);
            for (int at = 0; at < data.length;) {
                client.setSoTimeout(remaining(until));
                int read = in.read(data, at, data.length - at);
                if (read < 0) throw new IOException();
                at += read;
            }
            remaining(until);
            respond(client, "202 Accepted");
            body = data;
        } catch (IOException ignored) {
            // Incomplete authenticated requests consume the token too.
        } finally {
            synchronized (this) {
                clients.remove(socket);
                if (winner || (!claimed && server.isClosed() && clients.isEmpty())) finish(body);
            }
        }
    }

    // Do not buffer past CRLF CRLF. Even a prefetched body must wait for claim().
    private String[] headers(Socket client, InputStream in) throws IOException {
        long until = after(3000);
        StringBuilder text = new StringBuilder();
        int lines = 0, width = 0;
        while (text.length() < 4096) {
            client.setSoTimeout(remaining(until));
            int c = in.read();
            if (c < 0 || c > 126 || (c < 32 && c != 13 && c != 10) || ++width > 1024)
                throw new IOException();
            boolean cr = text.length() != 0 && text.charAt(text.length() - 1) == 13;
            if ((c == 10) != cr) throw new IOException();
            text.append((char)c);
            if (c == 10) {
                if (++lines > 34) throw new IOException();
                if (width == 2) return text.toString().split("\r\n");
                width = 0;
            }
        }
        throw new IOException();
    }

    private static void respond(Socket socket, String status) throws IOException {
        socket.getOutputStream().write(("HTTP/1.1 " + status +
                "\r\nConnection: close\r\nContent-Length: 0\r\nCache-Control: no-store\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
    }

    private synchronized void finish(byte[] data) {
        if (closed) return;
        close();
        result.accept(data);
    }

    private static void quiet(Closeable socket) {
        try { socket.close(); } catch (IOException ignored) {}
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        quiet(server);
        for (Socket socket : clients) quiet(socket);
        readers.shutdownNow();
    }
}
