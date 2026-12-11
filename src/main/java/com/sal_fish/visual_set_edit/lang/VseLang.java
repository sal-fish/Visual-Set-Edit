package com.sal_fish.visual_set_edit.lang;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.sal_fish.visual_set_edit.VisualSetEdit;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * VSE 自己的语言表。
 * <p>
 * 与原版 LanguageManager 无关：原版只认资源包里的 assets/&lt;ns&gt;/lang/*.json，
 * config 目录下的文件不会自动加载，所以这里自己读，写盘即生效。
 * <p>
 * 编辑期的译文先进 pending 缓冲，点「保存到服务器」时统一 flush 到磁盘；
 * 这样一次输入不会写一次文件，切屏也不会丢内容。
 */
public final class VseLang {

    public static final String EN = "en_us";
    public static final String ZH = "zh_cn";

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();
    private static final Type MAP_TYPE = new TypeToken<LinkedHashMap<String, String>>() {}.getType();

    private static final Path DIR = FMLPaths.CONFIGDIR.get().resolve("visual_set_edit/lang");

    /** 磁盘内容的缓存，key = 语言名（不含 .json） */
    private static final Map<String, Map<String, String>> FILE_CACHE = new ConcurrentHashMap<>();
    /** 编辑期缓冲：语言名 -> 键 -> 译文（空串表示删除该键） */
    private static final Map<String, Map<String, String>> PENDING = new ConcurrentHashMap<>();

    private static volatile boolean defaultsChecked;

    private VseLang() {}

    // ---------------------------------------------------------------- 目录

    /** 保证 config/visual_set_edit/lang 与 en_us.json / zh_cn.json 存在；其余语言由用户自己建 */
    public static void ensureDefaults() {
        if (defaultsChecked) return;
        defaultsChecked = true;
        try {
            Files.createDirectories(DIR);
            for (String locale : new String[]{EN, ZH}) {
                Path file = DIR.resolve(locale + ".json");
                if (!Files.exists(file)) {
                    Files.writeString(file, "{\n}\n", StandardCharsets.UTF_8);
                }
            }
        } catch (Exception e) {
            VisualSetEdit.LOGGER.warn("[VSE] 语言目录初始化失败: {}", DIR, e);
        }
    }

    /** 可选语言列表：目录下所有 *.json，en_us / zh_cn 排在最前 */
    public static List<String> locales() {
        ensureDefaults();
        List<String> out = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(DIR, "*.json")) {
            for (Path p : stream) {
                String name = p.getFileName().toString();
                String locale = name.substring(0, name.length() - ".json".length());
                if (!locale.isEmpty() && !out.contains(locale)) out.add(locale);
            }
        } catch (Exception ignored) {
            // 目录不可读时只用默认两项
        }
        if (!out.contains(EN)) out.add(EN);
        if (!out.contains(ZH)) out.add(ZH);
        out.sort(Comparator.comparingInt(VseLang::localeOrder).thenComparing(Comparator.naturalOrder()));
        return out;
    }

    private static int localeOrder(String locale) {
        if (EN.equals(locale)) return 0;
        if (ZH.equals(locale)) return 1;
        return 2;
    }

    // ---------------------------------------------------------------- 读取

    /** 当前游戏语言；专用服务器没有客户端语言，按英文兜底 */
    public static String currentLocale() {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            String selected = ClientLocale.selected();
            if (selected != null && !selected.isEmpty()) return selected;
        }
        return EN;
    }

    /** 取某语言下某个键的译文；没有则返回 null */
    public static String get(String locale, String key) {
        if (locale == null || locale.isEmpty() || key == null || key.isEmpty()) return null;

        Map<String, String> pending = PENDING.get(locale);
        if (pending != null) {
            String value = pending.get(key);
            // 显式清空按「没有译文」处理，避免空串盖住文件里的旧值
            if (value != null) return value.isEmpty() ? null : value;
        }
        String value = fileMap(locale).get(key);
        return (value == null || value.isEmpty()) ? null : value;
    }

    /**
     * 解析一个键：当前语言 -> 英文 -> fallback。
     * 译文里含 %s 时用 fallback 填充，兼容原来 "&lt;键&gt;": "%s 套装" 这类写法。
     */
    public static String resolve(String key, String fallback) {
        String safeFallback = fallback == null ? "" : fallback;
        if (key == null || key.isEmpty()) return safeFallback;

        String text = get(currentLocale(), key);
        if (text == null) text = get(EN, key);
        if (text == null) return safeFallback;

        if (!safeFallback.isEmpty() && text.contains("%s")) {
            return text.replace("%s", safeFallback);
        }
        return text;
    }

    /** 一个 Localizable 当前的显示文本 */
    public static String text(Localizable value) {
        if (value == null) return "";
        String plain = value.getPlainText();
        String safePlain = plain == null ? "" : plain;
        if (!value.isLocalized()) return safePlain;

        String key = value.getTranslationKey();
        if (key == null || key.isEmpty()) return safePlain;
        return resolve(key, safePlain);
    }

    private static Map<String, String> fileMap(String locale) {
        return FILE_CACHE.computeIfAbsent(locale, VseLang::readFile);
    }

    private static Map<String, String> readFile(String locale) {
        Path file = DIR.resolve(locale + ".json");
        if (!Files.exists(file)) return Collections.emptyMap();
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            if (json.isBlank()) return Collections.emptyMap();
            Map<String, String> map = GSON.fromJson(json, MAP_TYPE);
            return map == null ? Collections.emptyMap() : map;
        } catch (Exception e) {
            // 配置被手改坏时不让整个界面炸掉，按空表处理
            VisualSetEdit.LOGGER.warn("[VSE] 语言文件读取失败: {}", file, e);
            return Collections.emptyMap();
        }
    }

    // ---------------------------------------------------------------- 写入

    /** 编辑期写入（只进缓冲，不落盘） */
    public static void set(String locale, String key, String value) {
        if (locale == null || locale.isEmpty() || key == null || key.isEmpty()) return;
        PENDING.computeIfAbsent(locale, k -> new ConcurrentHashMap<>()).put(key, value == null ? "" : value);
    }

    public static boolean hasPending() {
        return !PENDING.isEmpty();
    }

    /** 落盘：重新读一次磁盘再合并 pending，避免覆盖用户手改的内容 */
    public static synchronized void flush() {
        if (PENDING.isEmpty()) return;
        ensureDefaults();

        for (Map.Entry<String, Map<String, String>> entry : PENDING.entrySet()) {
            String locale = entry.getKey();
            Map<String, String> merged = new TreeMap<>(readFile(locale));
            for (Map.Entry<String, String> kv : entry.getValue().entrySet()) {
                String value = kv.getValue();
                if (value == null || value.isEmpty()) {
                    merged.remove(kv.getKey());
                } else {
                    merged.put(kv.getKey(), value);
                }
            }
            Path file = DIR.resolve(locale + ".json");
            try {
                Files.createDirectories(DIR);
                Files.writeString(file, GSON.toJson(merged) + System.lineSeparator(), StandardCharsets.UTF_8);
            } catch (Exception e) {
                VisualSetEdit.LOGGER.warn("[VSE] 语言文件写入失败: {}", file, e);
                continue;
            }
            FILE_CACHE.put(locale, merged);
        }
        PENDING.clear();
    }

    /** 丢弃磁盘缓存（外部手改了文件后想立刻生效时用） */
    public static void invalidateFiles() {
        FILE_CACHE.clear();
    }

    /** 编辑某条文本时拍的 pending 快照，用于「取消」回滚 */
    public static Map<String, Map<String, String>> snapshotPending() {
        Map<String, Map<String, String>> copy = new HashMap<>();
        for (Map.Entry<String, Map<String, String>> entry : PENDING.entrySet()) {
            copy.put(entry.getKey(), new HashMap<>(entry.getValue()));
        }
        return copy;
    }

    public static void restorePending(Map<String, Map<String, String>> snapshot) {
        PENDING.clear();
        if (snapshot == null) return;
        for (Map.Entry<String, Map<String, String>> entry : snapshot.entrySet()) {
            PENDING.put(entry.getKey(), new ConcurrentHashMap<>(entry.getValue()));
        }
    }

    // ---------------------------------------------------------------- 键

    /**
     * 没填键时自动生成一个：vse.&lt;类型&gt;.&lt;8 位十六进制&gt;。
     * 生成后存进数据对象，之后一直沿用。
     */
    public static String generateKey(String kind) {
        String prefix = "vse." + (kind == null || kind.isEmpty() ? "text" : kind) + ".";
        for (int i = 0; i < 64; i++) {
            String key = prefix + Long.toHexString(ThreadLocalRandom.current().nextLong() & 0xFFFFFFFFL);
            if (!exists(key)) return key;
        }
        return prefix + Long.toHexString(System.nanoTime());
    }

    private static boolean exists(String key) {
        for (Map<String, String> map : PENDING.values()) {
            if (map.containsKey(key)) return true;
        }
        for (String locale : locales()) {
            if (fileMap(locale).containsKey(key)) return true;
        }
        return false;
    }

    /** 客户端语言单独一层：避免在专用服务器上加载 Minecraft 类 */
    private static final class ClientLocale {
        static String selected() {
            try {
                var mc = net.minecraft.client.Minecraft.getInstance();
                if (mc == null || mc.getLanguageManager() == null) return null;
                return mc.getLanguageManager().getSelected();
            } catch (Throwable t) {
                return null;
            }
        }
    }
}
