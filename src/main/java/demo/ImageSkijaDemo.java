package demo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.humbleui.skija.*;
import io.github.humbleui.types.Rect;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * 目标：
 * - 模板底图 + 多图层贴图（cover/contain） + 轻量标记富文本（粗体/颜色/字号/换行）
 * - 不依赖 paragraph 模块，避免不同版本 API 差异导致编译失败
 * <p>
 * 运行：
 * mvn -DskipTests package
 * java -jar target/image-skija-demo-1.0.2.jar --out out.png
 */
public class ImageSkijaDemo {

    // ---------------- CLI ----------------
    public static void main(String[] args) throws Exception {
        Map<String, String> kv = parseArgs(args);

        String templatePath = kv.getOrDefault("--template", "template_http.json"); // classpath
        String outPath = kv.getOrDefault("--out", "out" + System.currentTimeMillis() + ".png");
        Template tpl = Template.load(templatePath);
        for (int i = 0; i < 1; i++) {

            byte[] png = Renderer.renderToPng(tpl);

//            Files.write(Paths.get(outPath), png);
//            System.out.println("OK -> " + Paths.get(outPath).toAbsolutePath());
        }

        long start = System.currentTimeMillis();
        for (int i = 0; i < 10; i++) {
//            Template tpl = Template.load(templatePath);
            byte[] png = Renderer.renderToPng(tpl);

            Files.write(Paths.get(outPath), png);
            System.out.println("OK -> " + Paths.get(outPath).toAbsolutePath());
        }

        System.out.println("Done in " + (System.currentTimeMillis() - start) + " ms");

    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> kv = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            String k = args[i];
            if (k.startsWith("--")) {
                String v = (i + 1 < args.length && !args[i + 1].startsWith("--")) ? args[++i] : "true";
                kv.put(k, v);
            }
        }
        return kv;
    }

    // ---------------- Template model ----------------

    static byte[] readBytesMaybeClasspath(String pathOrClasspath) throws IOException {
        return readBytesMaybeClasspath(pathOrClasspath, false);
    }

    static byte[] readBytesMaybeClasspath(String pathOrClasspath, boolean preferImage) throws IOException {
        if (pathOrClasspath == null || pathOrClasspath.isBlank()) return null;
        String trimmed = pathOrClasspath.trim();
        if (isHttpUrl(trimmed)) return readBytesFromUrl(trimmed, preferImage);

        Path p = Paths.get(trimmed);
        if (Files.exists(p)) return Files.readAllBytes(p);

        String cp = trimmed.startsWith("/") ? trimmed : "/" + trimmed;
        try (InputStream in = ImageSkijaDemo.class.getResourceAsStream(cp)) {
            if (in == null) return null;
            return in.readAllBytes();
        }
    }

    private static boolean isHttpUrl(String value) {
        return value.regionMatches(true, 0, "http://", 0, 7)
                || value.regionMatches(true, 0, "https://", 0, 8);
    }

    static byte[] readBytesFromUrl(String url, boolean preferImage) throws IOException {
        URL cur = new URL(url);
        for (int i = 0; i < 5; i++) {
            URLConnection conn = cur.openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(10000);
            if (conn instanceof HttpURLConnection http) {
                http.setInstanceFollowRedirects(false);
                http.setRequestMethod("GET");
                http.setRequestProperty("User-Agent", "image-skija-demo");
                http.setRequestProperty("Accept-Encoding", "identity");
                if (preferImage) {
                    http.setRequestProperty("Accept", "image/*,*/*;q=0.8");
                }
                int code = http.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = http.getHeaderField("Location");
                    if (loc == null) return null;
                    cur = new URL(cur, loc);
                    continue;
                }
                if (code < 200 || code >= 300) return null;
                try (InputStream in = wrapContentEncoding(http.getInputStream(), http.getContentEncoding())) {
                    return in.readAllBytes();
                }
            } else {
                try (InputStream in = conn.getInputStream()) {
                    return in.readAllBytes();
                }
            }
        }
        return null;
    }

    private static InputStream wrapContentEncoding(InputStream in, String encoding) throws IOException {
        if (encoding == null) return in;
        String enc = encoding.toLowerCase(Locale.ROOT);
        if (enc.contains("gzip")) return new GZIPInputStream(in);
        if (enc.contains("deflate")) return new InflaterInputStream(in);
        return in;
    }

    static String readUtf8MaybeClasspath(String pathOrClasspath) throws IOException {
        byte[] b = readBytesMaybeClasspath(pathOrClasspath);
        if (b == null) throw new FileNotFoundException("Not found: " + pathOrClasspath);
        return new String(b, StandardCharsets.UTF_8);
    }

    enum Fit {COVER, CONTAIN}

    enum Align {LEFT, CENTER, RIGHT}

    static class Template {
        int width;
        int height;
        String background; // classpath resource
        List<ImageLayer> images = new ArrayList<>();
        List<TextLayer> texts = new ArrayList<>();

        static Template load(String templatePathOrClasspath) throws IOException {
            // 如果传入的是磁盘文件，直接读；否则按 classpath 读
            String json = readUtf8MaybeClasspath(templatePathOrClasspath);
            ObjectMapper mapper = new ObjectMapper();
            JsonNode root = mapper.readTree(json);

            Template t = new Template();
            JsonNode canvas = root.path("canvas");
            t.width = canvas.path("width").asInt();
            t.height = canvas.path("height").asInt();
            t.background = root.path("background").asText();

            JsonNode images = root.path("images");
            if (images.isArray()) {
                for (JsonNode m : images) {
                    ImageLayer l = new ImageLayer();
                    l.id = m.path("id").asText();
                    l.src = m.path("src").asText();
                    l.x = (float) m.path("x").asDouble();
                    l.y = (float) m.path("y").asDouble();
                    l.w = (float) m.path("w").asDouble();
                    l.h = (float) m.path("h").asDouble();
                    String fit = m.path("fit").asText("cover");
                    try {
                        l.fit = Fit.valueOf(fit.toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException e) {
                        l.fit = Fit.COVER;
                    }
                    t.images.add(l);
                }
            }

            JsonNode texts = root.path("texts");
            if (texts.isArray()) {
                for (JsonNode m : texts) {
                    TextLayer l = new TextLayer();
                    l.id = m.path("id").asText();
                    l.x = (float) m.path("x").asDouble();
                    l.y = (float) m.path("y").asDouble();
                    l.w = (float) m.path("w").asDouble();
                    l.h = (float) m.path("h").asDouble();
                    String align = m.path("align").asText("left");
                    try {
                        l.align = Align.valueOf(align.toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException e) {
                        l.align = Align.LEFT;
                    }
//                    l.fontFamily = m.path("fontFamily").asText("Microsoft YaHei");
                    l.fontFamily = m.path("fontFamily").asText("Noto Sans CJK SC");
                    l.fontSize = (float) m.path("fontSize").asDouble(36);
                    l.color = ColorUtil.parse(m.path("color").asText("#111111"));
                    l.text = m.path("text").asText();
                    JsonNode maxLines = m.get("maxLines");
                    l.maxLines = (maxLines == null || maxLines.isNull()) ? null : maxLines.asInt();
                    l.ellipsis = m.path("ellipsis").asBoolean(false);
                    t.texts.add(l);
                }
            }
            return t;
        }
    }

    // ---------------- Renderer ----------------

    static class ImageLayer {
        String id;
        String src;
        float x, y, w, h;
        Fit fit = Fit.COVER;
    }

    // ---------------- Rich text: Markup + Layout ----------------

    static class TextLayer {
        String id;
        float x, y, w, h;
        Align align = Align.LEFT;
        String fontFamily;
        float fontSize;
        int color;
        String text;
        Integer maxLines;
        boolean ellipsis;
    }

    static class Renderer {

        static byte[] renderToPng(Template t) throws IOException {
            // raster surface
            try (Surface surface = Surface.makeRasterN32Premul(t.width, t.height)) {
                Canvas canvas = surface.getCanvas();

                // 1) background
                Image bg = Assets.image(t.background);
                if (bg != null) {
                    drawImageFit(canvas, bg, Rect.makeXYWH(0, 0, t.width, t.height), Fit.COVER);
                } else {
                    canvas.clear(0xFFFFFFFF);
                }

                // 2) images
                for (ImageLayer l : t.images) {
                    Image img = Assets.image(l.src);
                    if (img == null) continue;
                    drawImageFit(canvas, img, Rect.makeXYWH(l.x, l.y, l.w, l.h), l.fit);
                }

                // 3) texts (rich markup)
                for (TextLayer l : t.texts) {
                    drawRichText(canvas, l);
                }

                // encode
                Image snapshot = surface.makeImageSnapshot();
                try (Data data = snapshot.encodeToData(EncodedImageFormat.PNG, 100)) {
//                try (Data data = snapshot.encodeToData(EncodedImageFormat.JPEG, 100)) {
                    return data.getBytes();
                }
            }
        }

        /**
         * 仅用 Canvas.drawImageRect 实现 cover/contain（不使用 paragraph / SamplingMode，规避版本差异）
         */
        static void drawImageFit(Canvas canvas, Image img, Rect dst, Fit fit) {
            float iw = img.getWidth();
            float ih = img.getHeight();

            float dw = dst.getWidth();
            float dh = dst.getHeight();

            float scale = (fit == Fit.COVER)
                    ? Math.max(dw / iw, dh / ih)
                    : Math.min(dw / iw, dh / ih);

            float sw = dw / scale;
            float sh = dh / scale;

            // src rect：以中心裁剪（cover）或完整（contain）
            float sx = (iw - sw) / 2f;
            float sy = (ih - sh) / 2f;
            if (fit == Fit.CONTAIN) {
                sx = 0;
                sy = 0;
                sw = iw;
                sh = ih;
                // contain 时，为了居中，需要调整 dst
                float outW = iw * scale;
                float outH = ih * scale;
                float dx = dst.getLeft() + (dw - outW) / 2f;
                float dy = dst.getTop() + (dh - outH) / 2f;
                dst = Rect.makeXYWH(dx, dy, outW, outH);
            }

            Rect src = Rect.makeXYWH(sx, sy, sw, sh);

            Paint paint = new Paint(); // 默认即可（需要更平滑可在生产中设置 FilterQuality）
            canvas.drawImageRect(img, src, dst, paint);
        }

        static void drawRichText(Canvas canvas, TextLayer layer) {
            // 基础样式
            Style base = new Style(layer.fontFamily, layer.fontSize, false, layer.color);

            // 解析轻量标记成 span 列表
            List<Span> spans = Markup.parse(layer.text, base);

            // 布局：按字符宽度做 wrap（demo 级实现，生产可做缓存/按词分割等优化）
            List<Line> lines = Layout.layout(spans, layer.w, layer.maxLines, layer.ellipsis);

            float lineHeight = layer.fontSize * 1.25f;
            float x0 = layer.x;
            float y0 = layer.y;

            float y = y0 + layer.fontSize; // baseline 粗略处理

            for (Line line : lines) {
                if (y > y0 + layer.h) break;

                float startX = switch (layer.align) {
                    case LEFT -> x0;
                    case CENTER -> x0 + (layer.w - line.width) / 2f;
                    case RIGHT -> x0 + (layer.w - line.width);
                };

                float x = startX;
                for (Span s : line.spans) {
                    Font font = Assets.font(s.style);
                    Paint p = new Paint().setAntiAlias(true).setColor(s.style.color);
                    canvas.drawString(s.text, x, y, font, p);
                    x += font.measureTextWidth(s.text);
                }

                y += lineHeight;
            }
        }
    }

    public static class Style {
        final String family;
        final float size;
        final boolean bold;
        final int color;

        Style(String family, float size, boolean bold, int color) {
            this.family = family;
            this.size = size;
            this.bold = bold;
            this.color = color;
        }

        Style withBold(boolean b) {
            return new Style(family, size, b, color);
        }

        Style withColor(int c) {
            return new Style(family, size, bold, c);
        }

        Style withSize(float s) {
            return new Style(family, s, bold, color);
        }
    }

    static class Span {
        final String text;
        final Style style;

        Span(String text, Style style) {
            this.text = text;
            this.style = style;
        }
    }

    static class Line {
        final List<Span> spans;
        final float width;

        Line(List<Span> spans, float width) {
            this.spans = spans;
            this.width = width;
        }
    }

    // ---------------- Assets: image/font cache ----------------

    static class Markup {
        // 支持：
        // <b>...</b>
        // <color=#RRGGBB>...</color>
        // <size=NN>...</size>
        // <br/> 或 \n
        static List<Span> parse(String input, Style base) {
            List<Span> out = new ArrayList<>();
            Deque<Style> stack = new ArrayDeque<>();
            Style cur = base;

            StringBuilder buf = new StringBuilder();
            int i = 0;
            while (i < input.length()) {
                if (input.charAt(i) == '<') {
                    int j = input.indexOf('>', i);
                    if (j > i) {
                        String tag = input.substring(i + 1, j).trim();
                        // flush buffer
                        if (buf.length() > 0) {
                            out.add(new Span(buf.toString(), cur));
                            buf.setLength(0);
                        }

                        if (tag.equalsIgnoreCase("br/") || tag.equalsIgnoreCase("br")) {
                            out.add(new Span("\n", cur));
                        } else if (tag.equalsIgnoreCase("b")) {
                            stack.push(cur);
                            cur = cur.withBold(true);
                        } else if (tag.equalsIgnoreCase("/b")) {
                            cur = stack.isEmpty() ? base : stack.pop();
                        } else if (tag.startsWith("color=")) {
                            stack.push(cur);
                            String v = tag.substring("color=".length()).replace("\"", "").replace("'", "");
                            cur = cur.withColor(ColorUtil.parse(v));
                        } else if (tag.equalsIgnoreCase("/color")) {
                            cur = stack.isEmpty() ? base : stack.pop();
                        } else if (tag.startsWith("size=")) {
                            stack.push(cur);
                            String v = tag.substring("size=".length()).replace("\"", "").replace("'", "");
                            try {
                                float sz = Float.parseFloat(v);
                                cur = cur.withSize(sz);
                            } catch (Exception ignored) {
                            }
                        } else if (tag.equalsIgnoreCase("/size")) {
                            cur = stack.isEmpty() ? base : stack.pop();
                        } else {
                            // 未识别的 tag：按原样输出
                            out.add(new Span("<" + tag + ">", cur));
                        }
                        i = j + 1;
                        continue;
                    }
                }

                char c = input.charAt(i);
                if (c == '\n') {
                    if (buf.length() > 0) {
                        out.add(new Span(buf.toString(), cur));
                        buf.setLength(0);
                    }
                    out.add(new Span("\n", cur));
                    i++;
                    continue;
                }

                buf.append(c);
                i++;
            }

            if (buf.length() > 0) out.add(new Span(buf.toString(), cur));
            return mergeSameStyle(out);
        }

        private static List<Span> mergeSameStyle(List<Span> spans) {
            List<Span> out = new ArrayList<>();
            Span prev = null;
            for (Span s : spans) {
                if (prev != null && prev.style.bold == s.style.bold
                        && prev.style.size == s.style.size
                        && prev.style.color == s.style.color
                        && Objects.equals(prev.style.family, s.style.family)
                        && !"\n".equals(prev.text) && !"\n".equals(s.text)) {
                    prev = new Span(prev.text + s.text, prev.style);
                    out.set(out.size() - 1, prev);
                } else {
                    out.add(s);
                    prev = s;
                }
            }
            return out;
        }
    }

    // ---------------- Color & IO ----------------

    static class Layout {
        static List<Line> layout(List<Span> spans, float maxWidth, Integer maxLines, boolean ellipsis) {
            List<Line> lines = new ArrayList<>();
            List<Span> curLine = new ArrayList<>();
            float curW = 0;

            for (Span span : spans) {
                if ("\n".equals(span.text)) {
                    lines.add(new Line(curLine, curW));
                    curLine = new ArrayList<>();
                    curW = 0;
                    continue;
                }

                Font font = Assets.font(span.style);
                // 简单按字符 wrap：中文/英文都能用；生产可优化成按词、缓存宽度等
                for (int i = 0; i < span.text.length(); i++) {
                    String ch = span.text.substring(i, i + 1);
                    float w = font.measureTextWidth(ch);

                    if (curW + w > maxWidth && curW > 0) {
                        lines.add(new Line(curLine, curW));
                        curLine = new ArrayList<>();
                        curW = 0;

                        if (maxLines != null && lines.size() >= maxLines) {
                            if (ellipsis) {
                                applyEllipsis(lines, maxWidth);
                            }
                            return lines;
                        }
                    }

                    appendChar(curLine, ch, span.style);
                    curW += w;
                }
            }

            if (!curLine.isEmpty() || lines.isEmpty()) {
                lines.add(new Line(curLine, curW));
            }

            if (maxLines != null && lines.size() > maxLines) {
                lines = new ArrayList<>(lines.subList(0, maxLines));
                if (ellipsis) applyEllipsis(lines, maxWidth);
            }
            return lines;
        }

        private static void appendChar(List<Span> line, String ch, Style style) {
            if (!line.isEmpty()) {
                Span last = line.get(line.size() - 1);
                if (sameStyle(last.style, style)) {
                    line.set(line.size() - 1, new Span(last.text + ch, last.style));
                    return;
                }
            }
            line.add(new Span(ch, style));
        }

        private static boolean sameStyle(Style a, Style b) {
            return a.bold == b.bold
                    && a.size == b.size
                    && a.color == b.color
                    && Objects.equals(a.family, b.family);
        }

        private static void applyEllipsis(List<Line> lines, float maxWidth) {
            if (lines.isEmpty()) return;
            Line last = lines.get(lines.size() - 1);

            String ell = "…";
            List<Span> spans = new ArrayList<>(last.spans);

            Style s = spans.isEmpty() ? new Style("Microsoft YaHei", 24, false, 0xFF333333) : spans.get(spans.size() - 1).style;
            Font font = Assets.font(s);
            float ellW = font.measureTextWidth(ell);

            while (!spans.isEmpty()) {
                float w = measureLineWidth(spans);
                if (w + ellW <= maxWidth) break;

                Span tail = spans.get(spans.size() - 1);
                if (tail.text.length() <= 1) spans.remove(spans.size() - 1);
                else spans.set(spans.size() - 1, new Span(tail.text.substring(0, tail.text.length() - 1), tail.style));
            }

            spans.add(new Span(ell, s));
            lines.set(lines.size() - 1, new Line(spans, measureLineWidth(spans)));
        }

        private static float measureLineWidth(List<Span> spans) {
            float w = 0;
            for (Span s : spans) {
                Font f = Assets.font(s.style);
                w += f.measureTextWidth(s.text);
            }
            return w;
        }
    }

//    static class Assets {
//        private static final Map<String, Image> IMG = new HashMap<>();
//        private static final Map<String, Font> FONT = new HashMap<>();
//
//        static Image image(String pathOrClasspath) {
//            return IMG.computeIfAbsent(pathOrClasspath, k -> {
//                try {
//                    byte[] bytes = readBytesMaybeClasspath(k);
//                    if (bytes == null) return null;
//                    return Image.makeFromEncoded(bytes);
//                } catch (Exception e) {
//                    return null;
//                }
//            });
//        }
//
//        static Font font(Style style) {
//            String key = style.family + "|" + style.size + "|" + style.bold;
//            return FONT.computeIfAbsent(key, k -> {
//                FontMgr fm = FontMgr.getDefault();
//                FontStyle fs = style.bold ? FontStyle.BOLD : FontStyle.NORMAL;
//                Typeface tf = fm.matchFamilyStyle(style.family, fs);
//                if (tf == null) tf = fm.matchFamilyStyle(null, fs);
//                return new Font(tf, style.size);
//            });
//        }
//    }

    static class ColorUtil {
        static int parse(String s) {
            String v = s.trim();
            if (v.startsWith("#")) v = v.substring(1);
            if (v.length() == 6) {
                int rgb = Integer.parseUnsignedInt(v, 16);
                return 0xFF000000 | rgb;
            }
            if (v.length() == 8) {
                long argb = Long.parseUnsignedLong(v, 16);
                return (int) argb;
            }
            return 0xFF000000;
        }
    }

}
