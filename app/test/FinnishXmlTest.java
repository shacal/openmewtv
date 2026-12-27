package fi.rembo.openmewtv;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class FinnishXmlTest {
    private static final String P = "<programme channel='any' start='19700101020000 +0200'"
            + " stop='19691231193000 -0500'>";
    private static final FinnishXml.Sink NONE = (c, s, e, t, d) -> { throw new AssertionError(t); };

    private static ByteArrayInputStream chunks(String xml) {
        return new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)) {
            @Override public int read(byte[] b, int off, int len) {
                return super.read(b, off, Math.min(len, 2));
            }
        };
    }

    public static void main(String[] args) throws Exception {
        String xml = "<tv>" + P + "<title lang='sv'>Nej</title><title>Unknown</title></programme>"
                + P + "<title lang='sv'>Väder</title><desc lang='sv'>Idag</desc><title lang='fin'> Sä<![CDATA[ä]]> &amp; meri </title>"
                + "<desc lang='fi-FI'>Tänään</desc><desc lang='sv'>Idag</desc></programme>"
                + P.replace("19700101020000 +0200", "19700101000000 +0000")
                + "<title lang='fi'>Uutiset</title><desc>Unknown</desc></programme></tv>";
        List<String> rows = new ArrayList<>();
        FinnishXml.parse(chunks(xml), (c, s, e, t, d) -> rows.add(c + "/" + s + "/" + e + "/" + t + "/" + d));
        if (!rows.equals(Arrays.asList("any/0/1800000/Sää & meri/Tänään", "any/0/1800000/Uutiset/")))
            throw new AssertionError(rows);

        IOException failure = new IOException("sink");
        try {
            FinnishXml.parse(chunks(xml), (c, s, e, t, d) -> { throw failure; });
            throw new AssertionError("Lost sink failure");
        } catch (IOException e) {
            if (e != failure) throw e;
        }

        try {
            FinnishXml.parse(chunks("<!DOCTYPE tv [<!ENTITY x 'test'>]><tv>&x;</tv>"), NONE);
            throw new AssertionError("Accepted DOCTYPE");
        } catch (IOException e) {
            if (!e.getMessage().contains("DOCTYPE")) throw e;
        }

        byte[] bytes = new byte[16 * 1024 * 1024 + 1];
        Arrays.fill(bytes, (byte) ' ');
        byte[] prefix = ("<tv>" + P + "<title lang='fi'>").getBytes(StandardCharsets.UTF_8);
        byte[] suffix = "</title></programme></tv>".getBytes(StandardCharsets.UTF_8);
        System.arraycopy(prefix, 0, bytes, 0, prefix.length);
        Arrays.fill(bytes, prefix.length, 10000, (byte) 'x');
        System.arraycopy(suffix, 0, bytes, 10000, suffix.length);
        FinnishXml.parse(new ByteArrayInputStream(bytes, 0, bytes.length - 1), (c, s, e, t, d) -> {
            if (t.length() != 8192) throw new AssertionError("Text limit");
        });
        try {
            FinnishXml.parse(new ByteArrayInputStream(bytes), (c, s, e, t, d) -> {});
            throw new AssertionError("Accepted oversized input");
        } catch (IOException e) {
            if (!e.getMessage().contains("16 MiB")) throw e;
        }
    }
}
