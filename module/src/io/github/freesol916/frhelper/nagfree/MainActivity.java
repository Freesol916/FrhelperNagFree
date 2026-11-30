package io.github.freesol916.frhelper.nagfree;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 模块说明页 + 开关。开关由目标进程通过 ConfigProvider 读取。 */
public class MainActivity extends Activity {

    private CheckBox nagFree;
    private CheckBox vip;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SharedPreferences sp = getSharedPreferences(ConfigProvider.PREFS, Context.MODE_PRIVATE);

        int pad = dp(20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("法语助手去弹窗 v" + NagFreeModule.VERSION);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("LSPosed · LibXposed API 102 · 作用域仅 com.eusoft.frhelper");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setPadding(0, dp(6), 0, dp(16));
        root.addView(sub);

        nagFree = new CheckBox(this);
        nagFree.setText("拦截会员推广弹窗");
        nagFree.setChecked(sp.getBoolean(ConfigProvider.PREF_NAG_FREE, true));
        nagFree.setOnCheckedChangeListener((b, v) -> sp.edit()
                .putBoolean(ConfigProvider.PREF_NAG_FREE, v).apply());
        root.addView(nagFree);

        vip = new CheckBox(this);
        vip.setText("解锁 VIP 功能（本地判定）");
        vip.setChecked(sp.getBoolean(ConfigProvider.PREF_VIP, true));
        vip.setOnCheckedChangeListener((b, v) -> sp.edit()
                .putBoolean(ConfigProvider.PREF_VIP, v).apply());
        root.addView(vip);

        TextView note = new TextView(this);
        note.setText("\n开关改动后需要重新打开（或强行停止）法语助手生效。\n\n"
                + "VIP 解锁只改本地判定：需要服务端授权的在线能力（AI 翻译、云同步等）仍以服务端返回为准。\n\n"
                + "日志验证：adb logcat -s NagFree");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        root.addView(note);

        Button open = new Button(this);
        open.setText("打开法语助手");
        open.setOnClickListener(v -> {
            Intent i = getPackageManager().getLaunchIntentForPackage(NagFreeModule.TARGET);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            }
        });
        root.addView(open, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
