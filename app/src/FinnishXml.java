package fi.rembo.openmewtv;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

final class FinnishXml extends DefaultHandler {
    interface Sink {
        void accept(String channel, long start, long end, String title, String description) throws IOException;
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter
            .ofPattern("uuuuMMddHHmmss xx", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private final Sink sink;
    private final StringBuilder text = new StringBuilder();
    private String channel, start, stop, title, description;
    private int depth;
    private boolean collecting;

    private final String language;
    private FinnishXml(Sink sink, String language) {
        this.sink = sink;
        this.language = language;
    }

    static void parse(InputStream input, Sink sink) throws Exception {
        parse(input, "fi", sink);
    }

    static void parse(InputStream input, String language, Sink sink) throws Exception {
        // Force UTF-8 so an encoding declaration cannot bypass the byte check.
        InputStream guarded = new InputStream() {
            private static final String DTD = "<!DOCTYPE";
            private int remaining = 16 * 1024 * 1024, matched;

            @Override public int read(byte[] b, int off, int len) throws IOException {
                int n = input.read(b, off, Math.min(len, remaining + 1));
                if (n > remaining) throw new IOException("XMLTV exceeds 16 MiB");
                if (n < 0) return -1;
                remaining -= n;
                for (int i = off; i < off + n; i++) {
                    if (b[i] == DTD.charAt(matched)) {
                        if (++matched == DTD.length()) throw new IOException("DOCTYPE forbidden");
                    } else {
                        matched = b[i] == '<' ? 1 : 0;
                    }
                }
                return n;
            }

            @Override public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one) < 0 ? -1 : one[0] & 255;
            }
        };
        java.io.BufferedReader reader = new java.io.BufferedReader(
                new InputStreamReader(guarded, StandardCharsets.UTF_8.newDecoder()));
        reader.mark(1);
        if (reader.read() != 0xfeff) reader.reset();
        try {
            SAXParserFactory.newInstance().newSAXParser().parse(new InputSource(reader), new FinnishXml(sink, language));
        } catch (SAXException e) {
            if (e.getCause() instanceof IOException) throw (IOException) e.getCause();
            throw e;
        }
    }

    @Override public InputSource resolveEntity(String publicId, String systemId) throws SAXException {
        throw new SAXException("External entity forbidden");
    }

    @Override public void startElement(String uri, String local, String name, Attributes a) {
        depth++;
        if (depth == 2 && "programme".equals(name)) {
            channel = a.getValue("channel");
            start = a.getValue("start");
            stop = a.getValue("stop");
            title = description = "";
        } else if (depth == 3 && channel != null && ("title".equals(name) || "desc".equals(name))) {
            String lang = a.getValue("lang");
            collecting = language.isEmpty() ? lang == null || lang.isEmpty()
                    : language.equalsIgnoreCase(lang) || ("fi".equals(language) &&
                    ("fin".equalsIgnoreCase(lang) || "fi-FI".equalsIgnoreCase(lang)));
            text.setLength(0);
        }
    }

    @Override public void characters(char[] chars, int off, int len) {
        if (collecting && depth == 3) text.append(chars, off, Math.min(len, 8192 - text.length()));
    }

    @Override public void endElement(String uri, String local, String name) throws SAXException {
        if (depth == 3 && collecting) {
            if ("title".equals(name) && title.isEmpty()) title = text.toString().trim();
            if ("desc".equals(name) && description.isEmpty()) description = text.toString().trim();
            collecting = false;
        } else if (depth == 2 && channel != null) {
            try {
                if (!title.isEmpty() && start != null && stop != null) {
                    sink.accept(channel, millis(start), millis(stop), title, description);
                }
            } catch (DateTimeParseException ignored) {
                // Skip an invalid programme and continue with the schedule.
            } catch (IOException e) {
                throw new SAXException(e);
            }
            channel = null;
        }
        depth--;
    }

    private static long millis(String value) {
        return OffsetDateTime.parse(value, TIME).toInstant().toEpochMilli();
    }
}
