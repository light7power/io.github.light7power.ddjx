# 东东电竞助手（东东电竞 / dddj.apk / cn.ddegame.ddapp 4.7.3 专用 Xposed 模块）

基于 **libxposed API 102**（`io.github.libxposed:api:102.0.0`）编写的现代 Xposed 模块，只对 `cn.ddegame.ddapp` 生效。

- 模块包名：`io.github.light7power.ddjx`（v1.5.0 起，为满足 Xposed Module Repository 的包名要求由 `com.ddjx.mod` 迁移而来）；模块名：东东电竞助手
- 产物：`东东电竞助手-v1.6.0.apk`（debug 签名，可直接安装）
- 工程：本目录（Gradle 9.5.1 + AGP 9.2.1 + JDK 21 + compileSdk 37）

## 一、功能

### 1. 身份与资产数值（本地改写）

目标应用的资料实体字段全是 `public`，UI 直接读字段，所以只能在实体「产出/转换/绑定」时改写：

| 展示项 | 字段 | 钩子点 |
|---|---|---|
| 粉丝 | `MTUserInfo.FansCount` | `manager.c#k()`、`#C/#D`、`UserApi` 全部返回/接收 `MTUserInfo` 的方法、`chatroom.r#d()` |
| 关注 | `MTUserInfo.FollowCount` | 同上 |
| 好友 | `MTUserInfo.FriendCount` | 同上 + **`UserHomeInfoKt#toPageUserInfo`** + `MineFragment#v1(MTUserInfo)` / `UserHomePageFragment#q2(MTUserInfo)` |
| 东友圈动态 | `MTUserInfo.TimeLineCount`（我的页）、`TimeLineImageTextCount`/`TimeLineVideoCount`（个人主页帖子/视频分栏） | 同上；图文数=设定值，视频数清零 |
| 钻石 | `DiamondBalanceBean.DiamondBalance` | 钱包单例 `manager.a#b/#d`、`UserApi` 返回 Bean 的方法 |
| 猫粮 | `DiamondBalanceBean.RevenueBalance` | 同上 |

**好友数/东友圈数之前为什么 0 或 1 不变（已修）**：个人主页的这两个数不是直接读 `MTUserInfo`，而是走
`UserHomeInfoKt#toPageUserInfo(UserHomeInfo) → 新的 MTUserInfo`，`UserHomePageFragment#q2`/`K1`/`R1` 再读这个新对象的
`FriendCount`/`TimeLineImageTextCount`/`TimeLineVideoCount`；「我的」页的东友圈数则由 `MineFragment#v1` 读 `TimeLineCount`。
原版只钩了 `UserApi`/单例，没覆盖这条「转换时 new 新实体」的链路，所以设置值被丢掉。
v1.1/v1.2 已补钩转换方法，并在两个 UI 绑定入口（`MineFragment#v1`、`UserHomePageFragment#q2`）做兜底改写。

### 2. 财富等级（输入东东值，自动换算）

设置项 `wealthExp` 填**财富值本身**（东东值，如 `20000`），程序按图片等级表反推等级：

| 等级 | 名称 | 东东值 | 等级 | 名称 | 东东值 |
|---|---|---|---|---|---|
| 0 | 普通用户 | 0 | 6 | 绮梦粉钻 | 2,500,000 |
| 1 | 坚韧白银 | 20,000 | 7 | 星辉蓝钻 | 3,750,000 |
| 2 | 闪耀黄金 | 50,000 | 8 | 幻彩绿钻 | 5,500,000 |
| 3 | 流光铂金 | 125,000 | 9 | 永恒星钻 | 7,500,000 |
| 4 | 璀璨钻石 | 625,000 | 10 | 至臻绯红 | 10,000,000 |
| 5 | 冰凝翡翠 | 1,250,000 | 11 | 星璨紫晶 | 20,000,000 |

写入字段（`MineFragment#v1` 实际读取的那一组）：

- `UserVipConfig.NobilityLevel` / `NobilityName` / `NobilityHighestLevel`
- `MTUserInfo.CurrentNobilityExp`（= 输入的东东值）、`NextLevelName`、`NextLevelTotalExp`、`NeedExpToNextLevel`、`ExpToNextLevelPercent`

进度条百分比按「(当前值 − 本等级下限) / (下一等级阈值 − 本等级下限)」计算；达到 20,000,000 时为满级（`NeedExpToNextLevel=0`、100%）。
「专享权益 x / 24」不动（服务端口径未知，避免乱写）。

### 3. VIP 身份（改为开关，不再叫“等级”）

本应用 VIP 只有**开通/未开通**（`PaidMembershipSummary.Entitled` + `VipIcon.TYPE_PAID_MEMBER`），没有等级概念。
设置项改为 `vipOn` 开关，开启时：

- `MTUserInfo.VipLevel = "1"`、`UserVipConfig.VipLevel = "1"`（`manager.c#l()` 就是把这个字符串转 int 供 UI 判断）
- 向 `UserVipConfig.VipIconList` 注入一个 `VipIcon{IconType="PAID_MEMBER", Text="VIP", imgRes=R.drawable.icon_vip_tag_home_page}`，
  使 `UserIconAdapter` / `RoomMessageConverter` / `PostUserBadgesKt` 这些读取 `VipIconList` 的地方显示 VIP 标识

注意：**VIP 权益页（「您暂未开通VIP权益」那一页）是服务端/网页内容**，APK 内只有 `ApiConstants$CDNStaticWeb.VipBenefits` 之类的静态页地址，
本地改不了开通状态；能改的是客户端身份标识的展示。

### 4. 消息防撤回（保持不变）

三处拦截：

- `IMMessageRevokeManager#revokeObserver$lambda$0(RevokeMsgNotification)`：不执行原逻辑，缓存 `uuid → [原文, msgType]`；
- `BaseChatListController$MsgItemEventListener#replaceWithRevokedTip(I)`：用缓存原文回填消息对象并原样返回；
  无缓存且内容完好则保持原样，两者都不成立才回落应用原逻辑（避免空白消息）；
- `BaseChatListController$MsgItemEventListener$confirmRevoke$1$1#onSuccess`：两个重载（`Void` / 桥接 `Object`）都拦，仅当开启「自己的撤回也拦截」。

可选 Toast 提示原文前 40 字；缓存上限 500 条。

### 5. 附加

- 隐藏「最近活跃 / 在线时间提示 / IP 归属」：清空 `ActiveTimeHint`、`UserLastActiveTime`、`IpRegion`。

### 未做（已核实无收益）

- 去广告：APK 内无第三方广告 SDK（`com/qq/e`、`pangle`、`kwad`、`mobads` 类数为 0）。
- 防截屏：全应用未使用 `FLAG_SECURE`。

## 二、设置项

| 键 | 说明 | 默认 |
|---|---|---|
| `enabled` | 总开关 | 开 |
| `diamond` / `maoliang` | 钻石 / 猫粮（收益）余额 | 空=不改 |
| `fans` / `follow` / `friend` | 粉丝 / 关注 / 好友 | 空=不改 |
| `timeline` | 东友圈动态数（我的页数字 + 个人主页帖子数，视频数清零） | 空=不改 |
| `wealthExp` | 财富值（东东值，自动换算等级） | 空=不改 |
| `vipOn` | 显示 VIP 身份 | 关 |
| `blockRevoke` | 拦截对方撤回 | 开 |
| `blockSelfRevoke` | 自己的撤回也拦截 | 关 |
| `toastRevoke` | 拦截时 Toast 原文 | 开 |
| `hideActive` | 隐藏最近活跃/在线/IP 归属 | 关 |

配置存放在 remote preferences 组 `dddj`：目标进程只读，模块 App 通过 `io.github.libxposed.service` 写入。

## 三、安装

1. 需要 **API ≥ 102 的 libxposed 框架**（新版 LSPosed 等）。模块声明 `minApiVersion=102`、`targetApiVersion=102`、`staticScope=true`。
2. 安装 `东东电竞助手-v1.6.0.apk`，启用模块，作用域勾选 `cn.ddegame.ddapp`（`scope.list` 已内置）。
3. 打开「东东电竞助手」填数值 / 开关 → 保存（页面底部显示是否连上 LSPosed 服务）。
4. 强制停止并重启 `cn.ddegame.ddapp`（或热重载模块）后生效。

## 四、构建

```powershell
$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"
gradle assembleRelease
# 产物：app\build\outputs\apk\release\app-release.apk
```

`local.properties` 的 `sdk.dir` 是本机路径，换机需改（该文件不入库）。release 复用 debug 签名，自用即可。

## 五、工程结构（libxposed 102 要点）

```
app/src/main/
├── java/com/ddjx/mod/
│   ├── ModEntry.java        # 入口：onPackageReady 校验包名后装钩子
│   ├── Config.java          # remote prefs 快照
│   ├── HookKit.java         # 定位方法；过滤 abstract/native；统一 setAccessible
│   ├── ReflectUtil.java     # 反射读写字段（按字段类型转换）+ 方法调用
│   ├── ProfileHooks.java    # 粉丝/关注/好友/财富等级/VIP
│   ├── WalletHooks.java     # 钻石/猫粮
│   ├── RevokeHooks.java     # 防撤回
│   ├── ToastKit.java        # 反射 ActivityThread#currentApplication
│   ├── ModApp.java          # Application + XposedServiceHelper
│   └── SettingsActivity.java
└── resources/META-INF/xposed/{java_init.list, module.prop, scope.list}
```

- API 102 没有字段 Hook、没有 `XposedHelpers`：只能钩方法 + 自行反射改字段；
- 私有 / synthetic 方法 hook 前必须 `setAccessible(true)`；接口 abstract / native 方法不可 hook，已统一过滤；
- `packaging.resources.merges += "META-INF/xposed/*"`，否则模块元数据会被 AGP 清掉。

## 六、已知限制

1. **纯本地展示**：服务端数据不变；重新进入页面若走了未覆盖的数据源，可能回到原值（已覆盖转换链路 + 两个 UI 绑定入口，仍非 100%）。
2. VIP 权益页是服务端页面，开通状态无法本地伪造；只影响客户端身份标识。
3. 拦截撤回后原观察者逻辑不执行，会话未读/列表预览可能不刷新。
4. 聊天室自定义 attachment 的撤回若不走 NIM `RevokeMsgNotification`，不在覆盖范围（未验证）。
5. 未真机验证：构建环境无已连接设备，仅完成编译、签名、模块元数据与目标方法存在性（DexSQL）校验。

## 七、钩子目标核对（DexSQL 实测）

| 类#方法 | 描述符 |
|---|---|
| `baselib.manager.c#k` | `()MTUserInfo` |
| `baselib.manager.c#C` / `#D` | `(MTUserInfo)V` |
| `baselib.manager.c#l` | `()I`（把 `VipLevel` 字符串转 int） |
| `baselib.manager.a#b` | `()DiamondBalanceBean` |
| `baselib.manager.a#d` | `(DiamondBalanceBean)V` |
| `chatroom.r#d` | `()MTUserInfo` |
| `core.entity.user.UserHomeInfoKt#toPageUserInfo` | `(UserHomeInfo)MTUserInfo` |
| `core.main.mine.MineFragment#v1` | `(MTUserInfo)V`（读粉丝/好友/财富卡字段） |
| `core.profile.home.UserHomePageFragment#q2` | `(MTUserInfo)V`（读好友/吃瓜字段） |
| `core.api.user.UserApi#a` | `(DiamondBalanceBean)DiamondBalanceBean` |
| `core.api.user.UserApi#d` / `#e` / `#keepUsingGoodsUntilFetched` | `(String,MTUserInfo)MTUserInfo` / `(MTUserInfo)MTUserInfo` / `(MTUserInfo)V` |
| `core.api.user.UserApi#lambda$getMySelfInfo$0` / `lambda$getUserDetail$2` / `lambda$getUserAccount$1` | 同上前三个 |
| `IMMessageRevokeManager#revokeObserver$lambda$0` | `(RevokeMsgNotification)V` |
| `BaseChatListController$MsgItemEventListener#replaceWithRevokedTip` | `(I)IMMessage` |
| `BaseChatListController$MsgItemEventListener$confirmRevoke$1$1#onSuccess` | `(Void)V` 与桥接 `(Object)V` |

字段类型核对：`FansCount/FollowCount/FriendCount/VipLevel/DiamondBalance/RevenueBalance` 均为 `String`；
`CurrentNobilityExp/NeedExpToNextLevel/NextLevelTotalExp/ExpToNextLevelPercent` 为 `int`；`UserVipConfig` 的 `NobilityLevel/NobilityName/NobilityHighestLevel` 均为 `String`。

## 八、设置页「未连接 LSPosed 服务」的原因与修复

现象：打开设置页经常显示「未连接」，把 App 切后台再回来（或点一次保存后切回来）就变成「已连接」。

原因不是 LSPosed 没启用，而是**连接本身是异步的**：

1. 模块 App 进程里的 `io.github.libxposed.service.XposedProvider`（AAR 自动合并进清单）会去 bind LSPosed 的 `IXposedService`，`XposedServiceHelper.onBinderReceived` 拿到 binder 后才回调 `onServiceBind`；
2. 设置页 `onCreate → onResume` 这两次查询都在这几百毫秒之前，`ModApp.service()` 还是 `null`，于是停在「未连接」；
3. 旧版只有 `onResume` 会再查一次，所以只有切后台回来才会刷新——看起来像“时好时坏”，实际是**只查了一次状态、没有监听绑定事件**。

修复（v1.5.1）：

- `ModApp` 维护一个 UI 回调列表，在 `onServiceBind` / `onServiceDied` 里主线程分发状态；
- 设置页 `onStart` 注册、`onStop` 注销；状态灯实时从「正在连接…」变「已连接 · API 102」；
- 连上后若还没读过配置，自动补读一次（`mLoaded` 保证不会反复覆盖用户正在输入的内容）；
- `onCreate/onStart` 时若仍未连接，主动再 `registerListener` 一次，让 helper 把缓存的 binder 补发出来（幂等）；
- 页面上不再因为“打开时没连上”就弹“保存会失败”，只有真正点保存时没连上才提示。

注：官方 `io.github.libxposed:service` 的 `XposedServiceHelper.registerListener()` 只接受**一个**监听者且是静态字段，
所以不要在 Activity 里再注册第二个 listener，否则会把 `ModApp` 的监听顶掉；正确做法是由 Application 统一持有并向 UI 分发。
