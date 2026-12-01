package co.radar.ia;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.TreeMap;
import java.util.Map;

/** Reverses known, complete byte sequences in previously saved Spanish prose. */
final class SpanishText {
    private static final Map<String, String> REPAIRS = new TreeMap<>(
        Comparator.comparingInt(String::length).reversed().thenComparing(Comparator.naturalOrder()));
    static {
        Charset windows = Charset.forName("windows-1252");
        String symbols = "áéíóúüñÁÉÍÓÚÜÑ¿¡·…“”‘’—–";
        for (int i = 0; i < symbols.length(); i++) {
            String symbol = symbols.substring(i, i + 1);
            byte[] bytes = symbol.getBytes(StandardCharsets.UTF_8);
            for (Charset charset : new Charset[]{windows, StandardCharsets.ISO_8859_1}) {
                String broken = new String(bytes, charset);
                if (broken.indexOf('\ufffd') >= 0) continue;
                REPAIRS.put(broken, symbol);
                byte[] twice = broken.getBytes(StandardCharsets.UTF_8);
                String doubled = new String(twice, charset);
                if (doubled.indexOf('\ufffd') < 0) REPAIRS.put(doubled, symbol);
            }
        }
    }

    static String readable(String text) {
        if (text.indexOf('\u00c3') < 0 && text.indexOf('\u00c2') < 0 && text.indexOf('\u00e2') < 0)
            return text;
        for (Map.Entry<String,String> entry : REPAIRS.entrySet())
            text = text.replace(entry.getKey(), entry.getValue());
        return text;
    }
}
