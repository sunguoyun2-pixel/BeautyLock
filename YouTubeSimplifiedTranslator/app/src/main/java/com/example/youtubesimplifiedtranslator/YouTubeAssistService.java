package com.example.youtubesimplifiedtranslator;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import com.ibm.icu.text.Transliterator;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.nl.languageid.LanguageIdentifier;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.Set;

public class YouTubeAssistService extends AccessibilityService {
    private static final String YOUTUBE_PACKAGE = "com.google.android.youtube";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> seen = new LinkedHashSet<>();
    private final Queue<String> queue = new ArrayDeque<>();
    private final List<String> results = new ArrayList<>();
    private WindowManager wm;
    private TextView panel;
    private LanguageIdentifier languageIdentifier;
    private boolean translating;
    private long lastScan;
    private String lastCaption = "";

    @Override public void onServiceConnected() {
        super.onServiceConnected();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        languageIdentifier = LanguageIdentification.getClient();
        show("YouTube 简体中文助手\n打开视频并开启 YouTube 字幕；检测到字幕后会尝试翻译。");
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null ||
            !YOUTUBE_PACKAGE.contentEquals(event.getPackageName())) return;
        long now = System.currentTimeMillis();
        if (now - lastScan < 350) return;
        lastScan = now;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;

        // Dedicated caption pass: prefer YouTube caption/subtitle view IDs.
        String caption = findCaption(root, 0);
        if (caption != null && !caption.equals(lastCaption)) {
            lastCaption = caption;
            queue.offer("\u0001" + caption);
        }

        // Keep the original general text pass for comments and other readable text.
        LinkedHashSet<String> found = new LinkedHashSet<>();
        collect(root, found, 0);
        int added = 0;
        for (String s : found) {
            if (seen.add(s)) { queue.offer(s); added++; }
            if (added >= 5) break;
        }
        while (seen.size() > 120) seen.remove(seen.iterator().next());
        if (!queue.isEmpty()) processNext();
    }

    private String findCaption(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 22) return null;
        if (node.isVisibleToUser()) {
            CharSequence cs = node.getText();
            if (cs != null) {
                String value = normalize(cs.toString());
                if (isCaptionCandidate(node, value)) return value;
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            String value = findCaption(node.getChild(i), depth + 1);
            if (value != null) return value;
        }
        return null;
    }

    private boolean isCaptionCandidate(AccessibilityNodeInfo node, String value) {
        if (value.length() < 2 || value.length() > 180 || isUiText(value)) return false;
        String id = node.getViewIdResourceName();
        String lowerId = id == null ? "" : id.toLowerCase(Locale.ROOT);
        if (lowerId.contains("caption") || lowerId.contains("subtitle") ||
            lowerId.contains("subtitles")) return true;

        // Fallback for YouTube builds that expose captions without a useful resource ID.
        // Captions normally appear over the lower portion of the video player.
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        String className = String.valueOf(node.getClassName()).toLowerCase(Locale.ROOT);
        return className.contains("textview") &&
            bounds.width() > screenWidth * 0.28 &&
            bounds.centerY() > screenHeight * 0.52 &&
            bounds.centerY() < screenHeight * 0.94;
    }

    private void collect(AccessibilityNodeInfo node, Set<String> out, int depth) {
        if (node == null || depth > 18 || out.size() >= 24) return;
        if (node.isVisibleToUser()) {
            CharSequence t = node.getText();
            if (t != null) add(out, t.toString());
            else {
                CharSequence d = node.getContentDescription();
                if (d != null) add(out, d.toString());
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) collect(node.getChild(i), out, depth + 1);
    }

    private String normalize(String raw) {
        return raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
    }

    private boolean isUiText(String s) {
        String x = s.toLowerCase(Locale.ROOT);
        return x.matches("[0-9.,:%\\s]+") ||
            x.equals("like") || x.equals("reply") || x.equals("share") ||
            x.equals("subscribe") || x.equals("comments") || x.equals("more") ||
            x.equals("播放") || x.equals("暂停") || x.equals("设置");
    }

    private void add(Set<String> out, String raw) {
        String s = normalize(raw);
        if (s.length() < 4 || s.length() > 350 || isUiText(s)) return;
        out.add(s);
    }

    private void processNext() {
        if (translating) return;
        String item = queue.poll();
        if (item == null) { render(); return; }
        boolean isCaption = item.startsWith("\u0001");
        String source = isCaption ? item.substring(1) : item;
        translating = true;
        languageIdentifier.identifyLanguage(source).addOnSuccessListener(lang -> {
            if (lang == null || "und".equals(lang)) {
                addResult((isCaption ? "字幕识别失败：" : "无法识别：") + source);
                finishOne(); return;
            }
            if (lang.startsWith("zh")) {
                addResult((isCaption ? "字幕：" : "") + toSimplified(source));
                finishOne(); return;
            }
            String from = TranslateLanguage.fromLanguageTag(lang);
            if (from == null) {
                addResult((isCaption ? "字幕暂不支持 " : "暂不支持 ") + lang + "：" + source);
                finishOne(); return;
            }
            Translator translator = Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(from).setTargetLanguage(TranslateLanguage.CHINESE).build());
            translator.downloadModelIfNeeded().addOnSuccessListener(v ->
                translator.translate(source).addOnSuccessListener(translated -> {
                    addResult((isCaption ? "字幕：" : "") + toSimplified(translated));
                    translator.close(); finishOne();
                }).addOnFailureListener(e -> {
                    addResult((isCaption ? "字幕翻译失败：" : "翻译失败：") + source);
                    translator.close(); finishOne();
                })
            ).addOnFailureListener(e -> {
                addResult("模型下载失败，请检查网络");
                translator.close(); finishOne();
            });
        }).addOnFailureListener(e -> {
            addResult((isCaption ? "字幕识别失败：" : "识别失败：") + source);
            finishOne();
        });
    }

    private void finishOne() { translating = false; render(); processNext(); }
    private void addResult(String s) {
        results.add(0, s);
        while (results.size() > 8) results.remove(results.size() - 1);
    }
    private String toSimplified(String s) {
        try { return Transliterator.getInstance("Traditional-Simplified").transliterate(s); }
        catch (Exception e) { return s; }
    }
    private void render() {
        StringBuilder b = new StringBuilder("YouTube 简体中文助手");
        for (String s : results) b.append("\\n\\n").append(s);
        if (!queue.isEmpty()) b.append("\\n待翻译：").append(queue.size()).append(" 条");
        show(b.toString());
    }
    private void show(String s) {
        handler.post(() -> {
            if (wm == null) return;
            if (panel == null) {
                panel = new TextView(this);
                panel.setTextSize(14); panel.setTextColor(0xFF202124);
                panel.setBackgroundColor(0xF2F5F5F5); panel.setPadding(20, 16, 20, 16);
                panel.setMaxLines(18);
                WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL |
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT);
                p.gravity = Gravity.TOP; p.y = 80; wm.addView(panel, p);
            }
            panel.setText(s);
        });
    }
    @Override public void onInterrupt() { }
    @Override public void onDestroy() {
        if (panel != null && wm != null) wm.removeView(panel);
        if (languageIdentifier != null) languageIdentifier.close();
        super.onDestroy();
    }
}