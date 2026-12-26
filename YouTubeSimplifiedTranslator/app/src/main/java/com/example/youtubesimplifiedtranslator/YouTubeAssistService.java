package com.example.youtubesimplifiedtranslator;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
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

    @Override public void onServiceConnected() {
        super.onServiceConnected();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        languageIdentifier = LanguageIdentification.getClient();
        show("服务已启动。打开 YouTube 评论区或字幕，尝试读取可访问文本。");
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null ||
            !YOUTUBE_PACKAGE.contentEquals(event.getPackageName())) return;
        long now = System.currentTimeMillis();
        if (now - lastScan < 900) return;
        lastScan = now;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        LinkedHashSet<String> found = new LinkedHashSet<>();
        collect(root, found, 0);
        int added = 0;
        for (String s : found) {
            if (seen.add(s)) { queue.offer(s); added++; }
            if (added >= 8) break;
        }
        while (seen.size() > 120) seen.remove(seen.iterator().next());
        if (added > 0) processNext();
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

    private void add(Set<String> out, String raw) {
        if (raw == null) return;
        String s = raw.trim().replaceAll("\\s+", " ");
        if (s.length() < 4 || s.length() > 350 || s.matches("[0-9.,:%\\s]+")) return;
        String x = s.toLowerCase(Locale.ROOT);
        if (x.equals("like") || x.equals("reply") || x.equals("share") ||
            x.equals("subscribe") || x.equals("comments") || x.equals("more")) return;
        out.add(s);
    }

    private void processNext() {
        if (translating) return;
        String source = queue.poll();
        if (source == null) { render(); return; }
        translating = true;
        languageIdentifier.identifyLanguage(source).addOnSuccessListener(lang -> {
            if (lang == null || "und".equals(lang)) { addResult("无法识别：" + source); finishOne(); return; }
            if (lang.startsWith("zh")) { addResult(toSimplified(source)); finishOne(); return; }
            String from = TranslateLanguage.fromLanguageTag(lang);
            if (from == null) { addResult("暂不支持 " + lang + "：" + source); finishOne(); return; }
            Translator translator = Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(from).setTargetLanguage(TranslateLanguage.CHINESE).build());
            translator.downloadModelIfNeeded().addOnSuccessListener(v ->
                translator.translate(source).addOnSuccessListener(translated -> {
                    addResult(toSimplified(translated)); translator.close(); finishOne();
                }).addOnFailureListener(e -> {
                    addResult("翻译失败：" + source); translator.close(); finishOne();
                })
            ).addOnFailureListener(e -> {
                addResult("模型下载失败，请检查网络"); translator.close(); finishOne();
            });
        }).addOnFailureListener(e -> { addResult("识别失败：" + source); finishOne(); });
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
