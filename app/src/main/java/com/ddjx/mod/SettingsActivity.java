package com.ddjx.mod;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import io.github.libxposed.service.XposedService;

/**
 * 设置页（纯代码构建，不依赖 AppCompat / Material 库）。
 * <p>
 * 视觉上按「卡片 + 分区 + 底部主按钮」组织，颜色走资源（values / values-night），自动跟随深色模式。
 * 写入仍走 libxposed/service 的 remote preferences，组名与目标进程一致："dddj"。
 */
public class SettingsActivity extends Activity {

    private static final String[] NOBILITY_NAMES = {
            "普通用户", "坚韧白银", "闪耀黄金", "流光铂金", "璀璨钻石", "冰凝翡翠",
            "绮梦粉钻", "星辉蓝钻", "幻彩绿钻", "永恒星钻", "至臻绯红", "星璨紫晶"
    };
    private static final int[] NOBILITY_EXP = {
            0, 20000, 50000, 125000, 625000, 1250000,
            2500000, 3750000, 5500000, 7500000, 10000000, 20000000
    };

    private final Map<String, EditText> mFields = new LinkedHashMap<>();

    private LinearLayout mRoot;
    private Switch mEnabled;
    private Switch mVip;
    private Switch mBlockRevoke;
    private Switch mBlockSelf;
    private Switch mToast;
    private Switch mHideActive;
    private TextView mSummary;
    private TextView mStatus;
    private TextView mWealthPreview;

    /** 是否已经从 remote preferences 成功读过一次值（连接晚到时只自动补读一次，避免覆盖用户正在输入的内容）。 */
    private boolean mLoaded;

    /** 服务连接状态回调：连上就补读配置，断开就把状态灯切回去。 */
    private final ModApp.ServiceStateListener mServiceStateListener = connected -> {
        refreshStatus();
        if (connected) {
            if (!mLoaded) loadValues();
        } else {
            mLoaded = false;
            refreshSummary();
        }
    };

    private int cBg;
    private int cCard;
    private int cChip;
    private int cText;
    private int cSecondary;
    private int cStroke;
    private int cPrimary;
    private int cOnPrimary;
    private int cOk;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cBg = getColor(R.color.bg);
        cCard = getColor(R.color.card);
        cChip = getColor(R.color.chip);
        cText = getColor(R.color.text);
        cSecondary = getColor(R.color.secondary);
        cStroke = getColor(R.color.stroke);
        cPrimary = getColor(R.color.primary);
        cOnPrimary = getColor(R.color.on_primary);
        cOk = getColor(R.color.ok);

        getWindow().setStatusBarColor(cBg);
        getWindow().setNavigationBarColor(cBg);

        setContentView(buildUi());

        // 服务是异步绑定的，冷启动时多半还没到：先显示「正在连接」，等回调到了再补读配置
        refreshStatus();
        if (!ModApp.isConnected() && getApplication() instanceof ModApp) {
            ((ModApp) getApplication()).retryBind();
        }
        if (ModApp.isConnected()) loadValues();
    }

    @Override
    protected void onStart() {
        super.onStart();
        ModApp.addServiceStateListener(mServiceStateListener);
        if (!ModApp.isConnected() && getApplication() instanceof ModApp) {
            ((ModApp) getApplication()).retryBind();
        }
    }

    @Override
    protected void onStop() {
        ModApp.removeServiceStateListener(mServiceStateListener);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        if (ModApp.isConnected() && !mLoaded) loadValues();
        else refreshSummary();
    }

    // ---------------------------------------------------------------- 构建 UI

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(cBg);

        mRoot = new LinearLayout(this);
        mRoot.setOrientation(LinearLayout.VERTICAL);
        mRoot.setPadding(dp(16), dp(24), dp(16), dp(28));
        scroll.addView(mRoot, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        buildHeader();
        buildSummaryCard();
        buildBasicCard();
        buildIdentityCard();
        buildWealthCard();
        buildVipCard();
        buildRevokeCard();
        buildExtraCard();
        buildActions();

        return scroll;
    }

    private void buildHeader() {
        TextView title = new TextView(this);
        title.setText("DDDJ 助手");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(cText);
        mRoot.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("cn.ddegame.ddapp · 4.7.3 · libxposed API 102");
        subtitle.setTextSize(12);
        subtitle.setTextColor(cSecondary);
        subtitle.setPadding(0, dp(4), 0, dp(10));
        mRoot.addView(subtitle);

        mStatus = new TextView(this);
        mStatus.setTextSize(12);
        mStatus.setTextColor(cSecondary);
        mStatus.setPadding(dp(12), dp(7), dp(12), dp(7));
        mStatus.setBackground(round(cChip, dp(20), 0, 0));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.bottomMargin = dp(14);
        mRoot.addView(mStatus, sp);
    }

    private void buildSummaryCard() {
        LinearLayout card = card("当前已保存");
        mSummary = new TextView(this);
        mSummary.setTextSize(13);
        mSummary.setTextColor(cSecondary);
        mSummary.setLineSpacing(dp(3), 1f);
        card.addView(mSummary);
    }

    private void buildBasicCard() {
        LinearLayout card = card("基础");
        mEnabled = switchRow(card, "启用模块", "关闭后重启目标应用即完全不注入", true);
    }

    private void buildIdentityCard() {
        LinearLayout card = card("身份与资产");
        TextView note = cardNote("留空 = 保持服务端原值，不做任何改写");
        card.addView(note);

        card.addView(row2(
                field("diamond", "钻石", "999999"),
                field("maoliang", "猫粮", "88888")));
        card.addView(row2(
                field("fans", "粉丝", "6666"),
                field("follow", "关注", "9999")));
        card.addView(row2(
                field("friend", "好友", "1"),
                field("timeline", "东友圈", "留空 = 真实发布数")));
    }

    private void buildWealthCard() {
        LinearLayout card = card("财富等级");
        card.addView(cardNote("直接输入东东值，自动换算等级、下一级与进度"));

        LinearLayout cell = field("wealthExp", "财富值（东东值）", "例如 20000");
        card.addView(cell);
        EditText et = mFields.get("wealthExp");

        mWealthPreview = new TextView(this);
        mWealthPreview.setTextSize(12);
        mWealthPreview.setTextColor(cSecondary);
        mWealthPreview.setPadding(0, dp(8), 0, 0);
        card.addView(mWealthPreview);

        et.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateWealthPreview(s == null ? "" : s.toString());
            }
        });
    }

    private void buildVipCard() {
        LinearLayout card = card("VIP");
        mVip = switchRow(card, "显示 VIP 身份", "注入 VIP 图标；VIP 权益页属于服务端页面，本地改不了开通状态", false);
    }

    private void buildRevokeCard() {
        LinearLayout card = card("消息防撤回");
        mBlockRevoke = switchRow(card, "拦截对方撤回", null, true);
        mBlockSelf = switchRow(card, "自己的撤回也拦截", null, false);
        mToast = switchRow(card, "拦截时 Toast 提示原文", null, true);
    }

    private void buildExtraCard() {
        LinearLayout card = card("附加");
        mHideActive = switchRow(card, "隐藏最近活跃 / 在线提示 / IP 归属", null, false);
    }

    private void buildActions() {
        Button save = new Button(this);
        save.setText("保存");
        save.setTextSize(16);
        save.setAllCaps(false);
        save.setTextColor(cOnPrimary);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        save.setBackground(round(cPrimary, dp(16), 0, 0));
        save.setStateListAnimator(null);
        save.setOnClickListener(v -> save());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        lp.topMargin = dp(10);
        mRoot.addView(save, lp);

        TextView reset = new TextView(this);
        reset.setText("恢复默认");
        reset.setTextSize(14);
        reset.setTextColor(cPrimary);
        reset.setGravity(Gravity.CENTER);
        reset.setPadding(0, dp(16), 0, dp(16));
        reset.setOnClickListener(v -> reset());
        mRoot.addView(reset, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView footer = new TextView(this);
        footer.setText("保存后需要重启目标应用（或热重载模块）才会重新读取配置。");
        footer.setTextSize(11);
        footer.setTextColor(cSecondary);
        footer.setGravity(Gravity.CENTER);
        mRoot.addView(footer);
    }

    // ---------------------------------------------------------------- 组件小工具

    private LinearLayout card(String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(cCard, dp(18), dp(1), cStroke));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        mRoot.addView(c, lp);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(13);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(cText);
        t.setPadding(0, 0, 0, dp(6));
        c.addView(t);
        return c;
    }

    private TextView cardNote(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setTextColor(cSecondary);
        tv.setLineSpacing(dp(2), 1f);
        tv.setPadding(0, 0, 0, dp(8));
        return tv;
    }

    private LinearLayout field(String key, String label, String hint) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setPadding(0, dp(6), 0, dp(6));

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12);
        tv.setTextColor(cSecondary);
        tv.setPadding(dp(2), 0, 0, dp(6));
        cell.addView(tv);

        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(cSecondary);
        et.setTextColor(cText);
        et.setTextSize(16);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setPadding(dp(14), dp(11), dp(14), dp(11));
        et.setBackground(round(cChip, dp(12), dp(1), cStroke));
        cell.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mFields.put(key, et);
        return cell;
    }

    /** 两列并排的一行：每个 cell 各占一半宽度。 */
    private LinearLayout row2(View left, View right) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = dp(6);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = dp(6);
        row.addView(left, lp1);
        row.addView(right, lp2);
        return row;
    }

    private Switch switchRow(LinearLayout parent, String title, String subtitle, boolean def) {
        Switch sw = new Switch(this);
        sw.setText(title);
        sw.setTextSize(15);
        sw.setTextColor(cText);
        sw.setChecked(def);
        sw.setPadding(0, dp(4), 0, dp(4));
        parent.addView(sw);

        if (subtitle != null) {
            TextView tv = new TextView(this);
            tv.setText(subtitle);
            tv.setTextSize(12);
            tv.setTextColor(cSecondary);
            tv.setPadding(dp(2), 0, dp(2), dp(8));
            parent.addView(tv);
        }
        return sw;
    }

    private GradientDrawable round(int fill, int radius, int strokeWidth, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (strokeWidth > 0) g.setStroke(strokeWidth, strokeColor);
        return g;
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    // ---------------------------------------------------------------- 状态 / 预览

    private void refreshStatus() {
        if (mStatus == null) return;
        XposedService service = ModApp.service();
        if (service == null) {
            mStatus.setText("● 正在连接 LSPosed 服务…");
            mStatus.setTextColor(cSecondary);
        } else {
            mStatus.setText("● 已连接 LSPosed 服务 · API " + service.getApiVersion());
            mStatus.setTextColor(cOk);
        }
    }

    private void updateWealthPreview(String raw) {
        if (mWealthPreview == null) return;
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) {
            mWealthPreview.setText("留空：保持原值");
            return;
        }
        int exp;
        try {
            exp = Integer.parseInt(s);
        } catch (NumberFormatException e) {
            mWealthPreview.setText("请输入整数东东值");
            return;
        }
        if (exp < 0) {
            mWealthPreview.setText("请输入非负整数");
            return;
        }
        int level = 0;
        for (int i = NOBILITY_EXP.length - 1; i >= 0; i--) {
            if (exp >= NOBILITY_EXP[i]) {
                level = i;
                break;
            }
        }
        if (level >= NOBILITY_NAMES.length - 1) {
            mWealthPreview.setText("→ " + NOBILITY_NAMES[level] + " · 已满级");
        } else {
            int need = NOBILITY_EXP[level + 1] - exp;
            mWealthPreview.setText("→ " + NOBILITY_NAMES[level]
                    + " · 下一级 " + NOBILITY_NAMES[level + 1]
                    + "，还差 " + String.format(Locale.CHINA, "%,d", need));
        }
    }

    private void refreshSummary() {
        if (mSummary == null) return;
        SharedPreferences p = prefs();
        if (p == null) {
            mSummary.setText("等待 LSPosed 服务连接后显示已保存值…");
            return;
        }
        StringBuilder sb = new StringBuilder();
        append(sb, "钻石", p.getString("diamond", ""));
        append(sb, "猫粮", p.getString("maoliang", ""));
        append(sb, "粉丝", p.getString("fans", ""));
        append(sb, "关注", p.getString("follow", ""));
        append(sb, "好友", p.getString("friend", ""));
        append(sb, "东友圈", p.getString("timeline", ""));
        append(sb, "财富值", p.getString("wealthExp", ""));
        sb.append("VIP ").append(p.getBoolean("vipOn", false) ? "开" : "关");
        mSummary.setText(sb.toString());
    }

    private void append(StringBuilder sb, String label, String value) {
        sb.append(label).append(' ');
        sb.append(value == null || value.trim().isEmpty() ? "空" : value.trim());
        sb.append("   ·   ");
    }

    // ---------------------------------------------------------------- 读写配置

    private void loadValues() {
        SharedPreferences p = prefs();
        if (p == null) {
            // 还在绑定中：不打断用户，等 onServiceBind 回调到了再自动补读
            updateWealthPreview("");
            refreshSummary();
            return;
        }
        mLoaded = true;
        mEnabled.setChecked(p.getBoolean("enabled", true));
        set(mFields.get("diamond"), p.getString("diamond", ""));
        set(mFields.get("maoliang"), p.getString("maoliang", ""));
        set(mFields.get("fans"), p.getString("fans", ""));
        set(mFields.get("follow"), p.getString("follow", ""));
        set(mFields.get("friend"), p.getString("friend", ""));
        set(mFields.get("timeline"), p.getString("timeline", ""));
        set(mFields.get("wealthExp"), p.getString("wealthExp", ""));
        mVip.setChecked(p.getBoolean("vipOn", false));
        mBlockRevoke.setChecked(p.getBoolean("blockRevoke", true));
        mBlockSelf.setChecked(p.getBoolean("blockSelfRevoke", false));
        mToast.setChecked(p.getBoolean("toastRevoke", true));
        mHideActive.setChecked(p.getBoolean("hideActive", false));
        updateWealthPreview(p.getString("wealthExp", ""));
        refreshSummary();
        refreshStatus();
    }

    private void save() {
        SharedPreferences p = prefs();
        if (p == null) {
            toast("保存失败：没有连上 LSPosed 服务");
            return;
        }
        SharedPreferences.Editor e = p.edit();
        e.putBoolean("enabled", mEnabled.isChecked());
        for (Map.Entry<String, EditText> entry : mFields.entrySet()) {
            e.putString(entry.getKey(), entry.getValue().getText().toString().trim());
        }
        e.putBoolean("vipOn", mVip.isChecked());
        e.putBoolean("blockRevoke", mBlockRevoke.isChecked());
        e.putBoolean("blockSelfRevoke", mBlockSelf.isChecked());
        e.putBoolean("toastRevoke", mToast.isChecked());
        e.putBoolean("hideActive", mHideActive.isChecked());
        e.apply();
        mLoaded = true;
        refreshSummary();
        toast("已保存，重启目标应用后生效");
    }

    private void reset() {
        SharedPreferences p = prefs();
        if (p == null) return;
        p.edit().clear().apply();
        loadValues();
        toast("已恢复默认");
    }

    private SharedPreferences prefs() {
        XposedService service = ModApp.service();
        if (service == null) return null;
        try {
            return service.getRemotePreferences(ModEntry.PREF_GROUP);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void set(EditText et, String value) {
        if (et != null) et.setText(value == null ? "" : value);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}
