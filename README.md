<div align="center">
  <img src="res/mipmap-xxxhdpi/ic_launcher.png" width="88" height="88" alt="Pulp" />
  <h1>Pulp</h1>
  <p>Pulp 6.3 · versionCode 148 · 番茄免费小说 LSPosed 模块</p>
  <p>
    <a href="docs/CHANGELOG.md">更新日志</a> ·
    <a href="docs/PRIVACY.md">隐私说明</a> ·
    <a href="LICENSE">GPL-3.0</a> ·
    <a href="docs/THIRD_PARTY_NOTICES.md">第三方声明</a>
  </p>
</div>

轻量、可按需开关的番茄免费小说美化与精简模块：玻璃底栏与卡片模糊、界面精简、广告/弹窗净化、书架批量下载与离线导出。

共提供 **132 项独立可调设置**（97 个布尔开关 + 35 个整型参数）。

## 📱 支持环境

| 项目 | 说明 |
|---|---|
| 目标应用 | `com.dragon.read` / `com.dragon.read.oversea.gp` |
| 适配版本 | 国内 `7.3.9.32` / `7.4.1.32` / `7.4.3.32` / `7.4.5.32` / `7.4.7.32` / `7.4.9.32` / `7.5.1.17`；谷歌 `7.3.9.32` / `7.4.1.33` / `7.4.3.32` |
| 系统要求 | Android 9 及以上（全局玻璃需 Android 12+，液态玻璃需 Android 13+） |
| 框架要求 | LSPosed（libxposed API 102） |

> 本版主要在平板（国内 `7.5.1.17`）完成实机验证；免 Root 内嵌框架尚未在本版验证。

## 🚀 安装与使用

1. 安装 Pulp，在 LSPosed 中启用模块并勾选番茄小说。
2. 强行停止并重新打开番茄小说。
3. 打开 Pulp，在「功能」（共 15 个分类）与「主题」中按需开关；涉及启动页、弹窗或入口增减的改动需重启番茄生效。

## ✨ 主要功能

| 分类 | 功能 |
|---|---|
| 🫧 玻璃与底栏 | 磨砂悬浮 / 贴底玻璃 / 液态玻璃 / 经典胶囊四种样式，支持老版官方图标、仅显示图标、图标大小与参数试调 |
| 🪟 全局视觉 | 书籍卡片封面氛围模糊、搜索与弹窗分级玻璃、推荐榜固定毛玻璃（可换自定义底图）、顶部羽化与沉浸状态栏 |
| 🏠 书城与导航 | 隐藏底栏入口、隐藏 11 个书城频道、自定义默认启动页、隐藏搜索栏/福利浮标/发帖按钮、刷新二次确认、修复推荐流回滑空白 |
| 📚 书架与下载 | 自动展开全部、隐藏金币控件、多选编辑自动隐藏底栏；支持书架批量下载（断点续传）与阅读页离线导出 TXT / EPUB（Android 10+ 默认「下载 / Pulp」） |
| 👤 我的页面 | 独立隐藏收益记录、常玩游戏及 20 项功能入口（手机与平板 `sw >= 600dp` 分别设置） |
| 🧹 净化与工具 | 开屏/阅读/短剧推广广告与直播弹窗拦截、章末免广告/听书入口隐藏、本地书在线音色与字幕、自动更新弹窗屏蔽、本地 VIP 与书籍编号工具、隐藏桌面图标 |

## 🧭 常用开关路径

- **弹窗与通知**（`功能 → 广告与弹窗 → 弹窗与通知`）：「隐藏电商惊喜券弹窗」「伪装已开启消息通知」「伪装已开启创建卡片权限」（仅影响应用内提示，不修改系统权限）。
- **关闭书籍下载**（`功能 → 书架与书籍 → 书架与下载`）：可在此关闭「书籍下载」入口。
- **隐藏我的催更**：手机位于 `功能 → 我的与账户 → 「我的」功能入口`，平板位于 `功能 → 我的与账户 → 平板专属入口`，重启后同步隐藏下方「继续阅读」卡片。

## 🔒 隐私与限制

- 设置页不申请联网权限，Android 9 下保存图片/导出使用旧版存储权限，Android 10+ 不申请存储权限；详情见 [PRIVACY.md](docs/PRIVACY.md)。
- 首页统计「功能」和「主题」中的 89 个开关；另有总开关、5 个启动页选项、2 个日志开关和 35 个整数参数，共 132 项。全部 **132 项设置**均通过白名单校验同步（优先 `XposedService`，为空时按 `SettingsProvider` → 有序广播 → 文件回退）。
- 广告隐藏仅覆盖已适配位点；本地 VIP 不开通服务端会员；下架书籍能否阅读取决于服务端与本地缓存。

<details>
<summary><b>🛠️ 构建与测试（开发者）</b></summary>

| 依赖 | 版本 |
|---|---|
| Android Gradle Plugin | 9.1.1 |
| Gradle | 9.3.1 |
| compileSdk | 37 |
| Kotlin | 2.4.21 |
| Compose BOM | 2026.09.00 |
| miuix-ui、miuix-preference | 0.9.4 |

```powershell
# 构建调试包 / 正式包（签名配置从本地 local.properties 读取，勿提交密钥）
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:assembleRelease :app:lintRelease --no-daemon

# 运行测试与打包校验
.\test.ps1 -SdkRoot $env:ANDROID_HOME -JdkRoot $env:JAVA_HOME
python -B tools/check.py --packaged release
```

</details>

## 📄 协议与致谢

- Pulp 本体采用 **GNU GPL-3.0** 协议，见 [LICENSE](LICENSE)。
- 去广告被动广告位过滤与闸门逻辑参考自 [afwfv/FanqieHook](https://github.com/afwfv/FanqieHook)（MIT），见 [LICENSE-MIT-FANQIEHOOK.txt](docs/licenses/LICENSE-MIT-FANQIEHOOK.txt)。
- 其余第三方依赖与着色器说明见 [THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md) 与 [LICENSE-APACHE-2.0.txt](docs/licenses/LICENSE-APACHE-2.0.txt)。

## 💝 赞赏

觉得好用的话，欢迎请我喝杯奶茶(＾∇＾)🧋

<img src="app/src/main/res/drawable/qr_wechat.png" width="200" alt="微信赞赏码" />
