package com.example.youtubesimplifiedtranslator;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(32, 48, 32, 32);
        page.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView title = new TextView(this);
        title.setText("YouTube 简体中文助手");
        title.setTextSize(22);
        page.addView(title);

        TextView info = new TextView(this);
        info.setText("\n启用无障碍服务后，助手会尝试读取 YouTube 当前屏幕中可访问的文本，并在悬浮面板中显示简体中文翻译。\n\n注意：YouTube 不一定向无障碍服务开放评论和播放器字幕文本。本应用不会修改 YouTube 原生字幕轨道。");
        info.setTextSize(16);
        page.addView(info);

        Button settings = new Button(this);
        settings.setText("打开无障碍设置");
        settings.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        page.addView(settings);

        TextView privacy = new TextView(this);
        privacy.setText("\n翻译使用 Google ML Kit 本地模型。首次使用某种语言时需要下载对应模型；模型下载后可离线翻译。应用不会主动上传屏幕文本。");
        privacy.setTextSize(14);
        page.addView(privacy);
        setContentView(page);
    }
}
