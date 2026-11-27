package com.ddjx.mod;

import android.content.SharedPreferences;

import io.github.libxposed.api.XposedModule;

/**
 * 设置快照。空字符串 / 0 = 不修改该项。
 * <p>
 * 目标进程里 remote preferences 是只读的；写入由模块 App 通过 libxposed/service 完成。
 */
public class Config {

    public boolean enabled = true;

    // ---- 身份/资料数值 ----
    public String fans = "";         // MTUserInfo.FansCount      粉丝
    public String follow = "";       // MTUserInfo.FollowCount    关注
    public String friend = "";       // MTUserInfo.FriendCount    好友
    public String timeline = "";     // MTUserInfo.TimeLineCount / TimeLineImageTextCount 东友圈动态数

    // ---- 资产 ----
    public String diamond = "";      // DiamondBalanceBean.DiamondBalance  钻石
    public String maoliang = "";     // DiamondBalanceBean.RevenueBalance  猫粮（收益）

    // ---- 财富等级：直接输入东东值（财富值），按等级表自动换算等级 ----
    public String wealthExp = "";

    // ---- VIP 身份（本应用 VIP 只有「开通/未开通」，没有等级）----
    public boolean vipOn = false;

    // ---- 消息防撤回 ----
    public boolean blockRevoke = true;       // 拦截对方撤回
    public boolean blockSelfRevoke = false;  // 连带拦截自己发出的消息被撤回后的本地改写
    public boolean toastRevoke = true;       // 拦截时 Toast 出原文

    // ---- 附加 ----
    public boolean hideActive = false;       // 隐藏“最近活跃/在线时间”

    public static Config read(XposedModule module) {
        Config c = new Config();
        SharedPreferences p = null;
        try {
            p = module.getRemotePreferences(ModEntry.PREF_GROUP);
        } catch (UnsupportedOperationException e) {
            module.log(android.util.Log.WARN, ModEntry.TAG,
                    "框架未提供 remote preferences，使用默认配置");
        }
        if (p == null) {
            return c;
        }
        c.enabled = p.getBoolean("enabled", true);
        c.fans = p.getString("fans", "");
        c.follow = p.getString("follow", "");
        c.friend = p.getString("friend", "");
        c.timeline = p.getString("timeline", "");
        c.diamond = p.getString("diamond", "");
        c.maoliang = p.getString("maoliang", "");
        c.wealthExp = p.getString("wealthExp", "");
        c.vipOn = p.getBoolean("vipOn", false);
        c.blockRevoke = p.getBoolean("blockRevoke", true);
        c.blockSelfRevoke = p.getBoolean("blockSelfRevoke", false);
        c.toastRevoke = p.getBoolean("toastRevoke", true);
        c.hideActive = p.getBoolean("hideActive", false);
        return c;
    }
}
