package demo;

import io.github.humbleui.skija.*;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class Assets {
    private static final Map<String, Image> IMG = new HashMap<>();
    private static final Map<String, Font> FONT = new HashMap<>();
    private static final Map<String, Typeface> TF = new HashMap<>();

    // 资源字体（classpath）
    private static final String NOTO_REG = "fonts/NotoSansCJKsc-Regular.otf";
    private static final String NOTO_BOLD = "fonts/NotoSansCJKsc-Bold.otf";

    static Image image(String pathOrClasspath) {
        return IMG.computeIfAbsent(pathOrClasspath, k -> {
            try {
                byte[] bytes = ImageSkijaDemo.readBytesMaybeClasspath(k, true);
                if (bytes == null) return null;
                return Image.makeFromEncoded(bytes);
            } catch (Exception e) {
                e.printStackTrace();
                return null;
            }
        });
    }

    static Font font(ImageSkijaDemo.Style style) {
        // key 里别只放 family；因为我们会把某些 family 映射到“资源字体”
        String key = normalizeFamily(style.family) + "|" + style.size + "|" + style.bold;
        return FONT.computeIfAbsent(key, k -> {
            Typeface tf = resolveTypeface(style.family, style.bold);
            if (tf == null) {
                // 极端情况：啥都没有
                tf = FontMgr.getDefault().matchFamilyStyle(null, style.bold ? FontStyle.BOLD : FontStyle.NORMAL);
            }
            return new Font(tf, style.size);
        });
    }

    private static String normalizeFamily(String family) {
        if (family == null || family.isBlank()) return "Noto Sans CJK SC";
        return family.trim();
    }

    /**
     * 规则：
     * - 如果 fontFamily 写的是 "Noto Sans CJK SC"（或包含 "noto"），就强制用 resources/fonts 下的 OTF
     * - 否则：尝试系统字体 family
     */
    private static Typeface resolveTypeface(String family, boolean bold) {
        String fam = normalizeFamily(family);
        String famLower = fam.toLowerCase(Locale.ROOT);

        boolean useBundledNoto =
                fam.equalsIgnoreCase("Noto Sans CJK SC")
                        || fam.equalsIgnoreCase("NotoSansCJKsc")
                        || famLower.contains("noto");

        if (useBundledNoto) {
            String path = bold ? NOTO_BOLD : NOTO_REG;
            String tfKey = "cp:" + path;
            return TF.computeIfAbsent(tfKey, k -> {
                try {
                    byte[] bytes = ImageSkijaDemo.readBytesMaybeClasspath(path);
                    if (bytes == null) {
                        // 资源没打进 jar / 路径写错
                        return null;
                    }
                    try (Data data = Data.makeFromBytes(bytes)) {
                        return FontMgr.getDefault().makeFromData(data);
                    }
                } catch (Exception e) {
                    return null;
                }
            });
        }

        // fallback：系统字体
        FontMgr fm = FontMgr.getDefault();
        FontStyle fs = bold ? FontStyle.BOLD : FontStyle.NORMAL;
        Typeface tf = fm.matchFamilyStyle(fam, fs);
        if (tf == null) tf = fm.matchFamilyStyle(null, fs);
        return tf;
    }
}
