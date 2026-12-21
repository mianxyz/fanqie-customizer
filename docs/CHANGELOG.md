# 更新日志

版本号倒序排列。每条只记录可核对的改动，不把静态检查写成设备已验证。

## 6.3 · 正式版，versionCode 148

- **正式发布包（`6.3`，`versionCode 148`）：** 同步更新 `app/build.gradle.kts`、`README.md` 与本文件；产出 `pulp-6.3-148-release.apk`（`24,453,925` 字节，SHA-256 `D4BBB3EA2387EF6119161491A054081F00CA42E786222824C4390433A116B65B`，与 `6.2` 同签名证书 `d7768354ecc6ee3bd05a50950faf48aa5bd227a47a799d5f9f4579d6979ac833`），通过 `test.ps1`（88/88 Java + 11/11 Python）、`tools/check.py`、`check_selftest.py`（40/40）与 `check.py --packaged release`。
- **补齐全部 10 个宿主版本适配（`LocalTtsHooks.kt`、`HostThemeHooks.kt`）：**
  - `LocalTtsHooks.kt` 改为按签名与特征动态解析并补齐国内 `7.3.9.32–7.5.1.17` 与谷歌 `7.3.9.32–7.4.3.32` 候选类，平板 `HA2J3LSM` 谷歌 `7.4.3.32` 实测在线音色与实时字幕正常推进（无报错）。
  - `HostThemeHooks.kt` 补齐全部 10 个版本的 KMP 配色表入口，并兼容 `7.5.1.17` 与国内 `7.4.1–7.4.9`／谷歌 `7.4.1–7.4.3` 两种颜色 SPI 包装结构（`7.3.9` 无独立 SPI 类，直接走配色表 Hook）。

- **新增「本地书在线音色与字幕」开关（`功能 → 阅读与听书 → 自动阅读与听书`，默认关闭）：**
  - 新增设置键 `local_book_online_tts`（默认 `false`，总计 **132 项**可见设置 = `97` 开关 + `35` 整型，导出同步键 **135** 项），开启后重启番茄生效；设置说明明确提示由番茄服务器联网合成。
  - 新增 `LocalTtsHooks.kt`（接入 `ModuleHook.kt`）：
    - 解锁宿主内置的本地书在线音色开关（`local_book_offline_tts_v573.showAiTone`、`local_book_tts_server_voice_config_683.isEnable` 与静态标志 `b`、`LocalBookSyncHelper` 判定），无需登录或手动云同步即可复用番茄自带的本地章节上传与流式在线 TTS 链路；离线音色列表完整保留。
    - 放行本地书字幕界面检查（`CommonSubtitleProvider.d`、`KmpSubtitleListProvider.i`、`AudioMultiLineTtsSubtitleViewModel.e3`、`header.p0` 与字幕卡片状态），同时在请求入口保留离线音色判断。
    - 拦截 `AndroidSubtitleDataSource.b` 直接从宿主 `obtainAudioTtsDepend().o(bookId, chapterId)`（兜底 `j27.w.c`）读取本地章节段落拼装 HTML（修复云端接口报错 `-4007 使用本地书的bookId或者chapterId加载章节内容`），并将 `AndroidSubtitleDataSource.e` 生成的 `df6.o.e` 标为 `true`（走宿主 `AudioTimePointReqType.local_book_tts` 与自带 ID 映射）；纯数字 ID 的在线书籍不受影响。
  - 静态与打包校验：`.\test.ps1`（88/88 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`（`24,453,933` 字节，SHA-256 `57D0D65DF33CE0DDBFD75C4C23719A4CA7221F9F903D8573E4FE1C151EB1FF3D`）与 `check.py --packaged release` 全部通过；9 个非混淆目标类已核对国内 `7.3.9.32` 与 `7.5.1.17` 均存在。
  - **修复本地书切音色后字幕同步慢／高亮强调色卡住及离线音色残留旧字幕（`LocalTtsHooks.kt`）：**
    - 根因：① `PlayerSubtitleController#invokeSyncHighlight` 等入口未标 `isLocalBook=true`，导致向服务器发 `tts` 请求并返回 `101003 PARAM_INVALID`，随后宿主将该「章节＋音色」永久拉黑至重启；② 流式 TTS 偶发返回空句或 `0..0` 时间戳导致高亮卡死；③ 字幕面板 `PlayerSubtitlePanelCardViewModel$1$a.emit` 未检查离线音色，切回离线音色会残留上一音色的字幕与高亮。
    - 修复：在 `ReaderTtsSyncServiceImpl.d`、旧版 `AudioSyncReaderCacheMgr.c`、`cache.e.call` 与 KMP `AudioSyncReaderCacheMgr.d/a/g/j` 统一补标 `isLocalBook=true`；对本地书 `cache.e$a.accept` 与 KMP 拉黑集合改用指数退避重试（`3s → 6s → 12s → 20s`）避免永久拉黑且不频繁刷接口；当流式返回空句或 `endTime <= startTime` 且内存已有整章时间轴时，按当前播放进度取对应单句兜底；在字幕卡片 `emit` 通过 `AudioConfigApi.getOfflineTtsConfig().offlineToneList` 识别离线音色，切到离线音色时清空旧字幕与高亮并显示「离线音色暂不支持字幕」。已移除全部临时诊断代码。
  - 实机验证（`HA2J3LSM`，国内 `7.5.1.17`，未登录状态，`本地书 清冷少女的奈克瑟斯之旅` 第 1／2 章）：
    - 诊断轮抓获修复后第 2 章 `满超音`（`tone=106`）`128ms`、`娇俏少女音`（`tone=100`）`238ms`、`第3章 满超音` `137ms` 均返回 `code=SUCCESS`（`120–139` 条时间轴），零拉黑、零 `PARAM_INVALID`；`成熟大叔音升级版`（`tone=74`）与 `王明军音`（`tone=105`）流式模式均正常按分句推进。
    - 洁净最终包双帧对比复核（第 2 章）：`王明军音`（`03:35 → 03:42`）、`满超音`（`03:45 → 03:51`）高亮均随播放推进；切至 `成熟大叔离线版`（`03:22/09:24`）正确显示「离线音色暂不支持字幕」且无旧高亮残留；再切回 `满超音`（`03:26 → 03:33`）字幕正常恢复并推进；无临时诊断输出、无崩溃。
  - 已知限制与未测范围：流式 TTS 刚切换或尚未合成完整音频时仍会按番茄服务器返回的短句节奏更新（约 1–2 秒切换延迟、单分句约 2–4 秒一跳）；未在阅读器里打开过的本地 `.epub` 章节因宿主 `j27.w.b` 仅支持 TXT 解析，暂会提示「字幕加载失败，请点击重试」；尚未实机复测 `ReaderActivity` 边听边读、下一章自动切换、GP 及旧版国内版实机。

- **修复开启「自动阅读不中断（免广告）」后仍出现广告的问题（保留 `PrivilegeHooks.java` 基线锁与全部 10 份 `HostSymbolData` 指纹不变）：**
  - 新增 `PrivilegeRules.kt` 与 `PrivilegeCompatHooks.kt`，将 `ModuleHook.kt` 的 `privilege` 组切换至 `PrivilegeCompatHooks`（`PrivilegeHooks.java` 原文件保留不动）。
  - 修复旧 `PrivilegeHooks.java` 调用 `HostSymbols.matches(...)` 在全部 9 个非基线版本（国内 `7.4.1.32`~`7.5.1.17`、Play `7.3.9.32`~`7.4.3.32`）上注册数为 0 的缺陷（实机 LSPosed 日志曾记录 `Privilege hooks registered: 0`）。
  - 修复 `PrivilegeManager.isBookAdFree(String)` 返回类型不匹配问题（该方法返回 `int`，非 0 表示免广告，现返回 `1` 而非 `Boolean.TRUE`）。
  - 覆盖宿主直接查询自动阅读权益 ID 的链路：拦截 `PrivilegeManager.hasPrivilege(String)` / `getPrivilege(String)`（仅针对 `"6836977122288866051"` 返回 `isForever=1`、`leftTime=10年` 的 `PrivilegeInfoModel`）、`NsAdImpl.inspireAdDisable()`、`AutoReadingShowAd.get()`（构造 `(true, false)` 并校验字段顺序，对常见调用方执行 `deoptimize`）以及 `AdAutoReadPreAccumulateViewProvider.e()`。
  - 新增 `tests/PrivilegeRulesTest.java`，覆盖开关矩阵、ID 边界、时间戳计算与源码安全守卫（禁止 `HostSymbols.matches` 回归、禁止挂钩 VIP／下载／离线／付费书权益）。
  - 实机初测（`HA2J3LSM`，`com.dragon.read 7.5.1.17`）：冷启动 `2071ms`，`All hooks installed in 180ms`，`Hook group 'privilege' done in 9ms`，无异常报错；第 1 章开启自动阅读并翻至第 1 章末与第 3 章（`17/3217`），无广告弹窗、预攒时长条或插页广告。
- **修复 GP `7.4.3.32` 书城下拉刷新后书卡文字区变纯白（磨砂玻璃模糊失效）的问题：**
  - 根因：刷新时宿主复用同一 `AndroidComposeView` 与未带键的 `DrawablePainter`，新书卡重绘前旧书卡先截走新封面位图，新书卡首次绘制仅见到透明占位图且后续不再重新触发 `DrawablePainter.j`。
  - 修复（`CardGlassHooks.java`）：为 `resolvePainterCard` 补充复用宿主下的活体卡片重定向、在封面源缺失时于 `drawCover` 订阅 `drawVersion`，并新增基于绘制序号的 `ownerPainters` 交接机制（仅在 `DrawablePainter.j` 实际接收新非占位封面时更新序号，确保新书卡当帧即可接管刚被旧卡截走的封面），同时更新 `tests/CardGlass616Test.java` 与 `tests/fixtures/baseline/CardGlassHooks.tsv`（原始基线指纹校验通过）。
  - 校验与实机复测：`test.ps1`（86/86 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`（含 `lintVitalRelease`）与 `check.py --packaged release` 全部通过。平板 `HA2J3LSM` 覆盖安装实测：GP `7.4.3.32` 冷启动 `1262ms`、连续 6 次书城下拉刷新（共 21 张顶排书卡 + 滑屏后下排书卡）及国内版 `7.5.1.17` 冷启动 `1928ms` + 连续 2 次刷新均保持对应封面色彩的磨砂玻璃模糊，零纯白失效、零 `card error` 报错；测完已关闭「输出命中日志」。
- **加固手机版书架「批量下载」按钮查找与重挂逻辑（`ShelfPanel.kt`）：**
  - 修复原 `root.findViewById(filter)` 只取整窗首个 `dz2`/`full_genre_filter_entrance` 的缺陷：改为遍历全部匹配节点，优先选取可见节点，再检查其同级横向筛选栏及包裹型容器（覆盖 `res/h/d4i.xml` 的 `dmn`、`d4f.xml` 包裹层，避免被其他隐藏标签页里的同名节点截断；注：全部 7 个国内版 APK 中 `filter_layout` 均已混淆，原 `getIdentifier("filter_layout")` 返回 `0`）。
  - 仅在书架专用容器（`NoInterceptCoordinatorLayout` / `BSFilterPanelLayout`）且跳过书单列表（`RecyclerView` / `RecyclerBookLayout`）范围内兜底匹配含「筛选」的横向 `LinearLayout`；同时在目标控件卸载时重新挂回布局监听，防止关闭全局玻璃时切回书架不再刷新挂载。
  - 新增 `ShelfQueueTest` 断言覆盖容器白名单、书单排除与源码防回归；因当前无手机连接 ADB，手机端实机显示仍待用户复测确认。
- **新增「自定义阅读页间距」与行距／段距调节（`功能 → 阅读与听书 → 阅读界面`）：**
  - 新增 5 项设置（`reader_custom_layout` 开关默认关，`reader_margin_horizontal`／`reader_margin_vertical` 范围 `0–48dp` 默认 `0`，`reader_line_space` 范围 `70–220%` 默认 `100`，`reader_para_space` 范围 `0–300%` 默认 `100`），并附「恢复默认间距」按钮；全部 110 项设置（含历史旧键共 111 项同步键）均通过白名单校验与契约测试。
  - 实现 `ReaderLayoutHooks.kt`：通过 `ReaderClient.getRectProvider()` 沿继承链查找并去重挂钩 `DefaultRectProvider` 的 `(int, int, int, h, h) -> h` 方法（无需硬编码混淆名，已核对国内 `7.3.9.32`／`7.5.1.17` 与 GP `7.4.3.32`），对称内缩页边距并保留最小宽高；上下滚动模式（`top == 0 && bottom == pageHeight`）跳过上下边距以防裁切。行距与段距通过 `TTEpubLayoutManager$Config.UpdateConfig` 按比例缩放并在 `finally` 中恢复原值防止复用叠加。暂不支持字距（宿主 `TTEpubLayoutConfig` 未开放该字段）。
  - 校验与实机实测（`HA2J3LSM`，国内 `7.5.1.17`）：`test.ps1`（87/87 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`（含 `lintVitalRelease`）与 `check.py --packaged release` 全部通过；冷启动 `1616ms`。设置 `+37dp` 左右、`+29dp` 上下、`140%` 行距、`184%` 段距后像素实测（`2000×3200` 分页模式）：左边距 `128px → 224px`（`+96px`）、右边距 `129px → 226px`（`+97px`）、上边距 `117px → 203px`、下边距 `276px → 308px`、行距 `80–83px → 100–101px`、段距 `132–138px → 196px`，无裁切或重叠；「恢复默认间距」一键回到 `0dp / 0dp / 100% / 100%` 并已恢复默认关闭。上下滚动模式、双栏模式、曲面屏手机实机、GP 与旧版国内版实机尚未复测。
- **新增「番茄主题色」调节（`主题 → 配色与主题 → 番茄主题色`）：**
  - 原创 Pulp Miuix 界面（不照抄参考图）：`日间配色 / 夜间配色` 双段切换、实时微缩书城预览卡片（主色调／强调色／背景色／底栏色联动）、日间 6 组／夜间 5 组一键预设（含 4 圆点色卡）、四色圆角方块色块行，以及弹窗式调色工坊（原色→新色对比条、HEX 输入校验、`精选色板` 与 `自由调色` HSV 画布＋色相条、`恢复默认`）。
  - 新增 9 项同步设置（`host_theme_enabled` 默认关 + 8 个 `-1..0xFFFFFF` 色彩键，共 119 项设置／120 项同步键），通过 `HostThemeRules.kt` 与 `HostThemeHooks.kt` 拦截番茄 `Resources`／`ColorStateList`／`ColorDrawable`、`SkinManager.changeSkinType`、`BottomTabBarLayout` 与 `Activity` 窗口状态栏／导航条／根底色（按亮度自动切换状态栏图标深浅，跳过阅读页纸张底色，开启玻璃底栏时保留透明玻璃质感）。
  - 校验与实机实测（`HA2J3LSM`，国内 `7.5.1.17`）：`test.ps1`（88/88 Java + 11/11 Python）、`check.py`、`check_selftest.py`（40/40）、`assembleRelease` 与 `check.py --packaged release` 全部通过；冷启动 `1698ms`。应用日间「护眼青竹」（`#E7F0E9 / #2F7D5B / #F2F7F3 / #E8F1EA`）后像素实测：书城／书架／我的状态栏均变为 `[231, 240, 233]`，书城与书架背景均变为 `[242, 247, 243]`，书架「去登录 >」等原生强调文字转为 `#2F7D5B`，玻璃底栏保持透明质感，阅读页纸张底色保持原样。已知限制：「我的」页底部流底色与部分 Compose／网页卡片内橙字（如「书荒广场 >」「更新」角标）仍跟随番茄自带硬编码颜色；夜间模式实机切换、未开玻璃底栏时的实体底栏着色、GP 与旧版国内版实机尚未复测。
- **扩展「番茄主题色」至「我的」／「赚钱」并新增「书荒广场」独立配色：**
  - 新增 4 项可选色值设置（`host_theme_day_square_accent`／`bg` 与 `host_theme_night_square_accent`／`bg`，默认 `-1` 跟随主强调色／背景色；共 123 项设置／124 项同步键），在 `番茄主题色` 页增加「书荒广场独立配色（可选）」卡片并在微缩预览卡片左上直接联动预览。
  - 在 `HostThemeHooks.kt` 补充两层拦截（零逐帧 `Paint` 挂钩）：① **KMP Compose 调色板代理**（`z56.c`／`x56.b`／`lu5.c`／`bt5.c` 与 SPI `a66.a#u()`，按 `sRGB` 打包色值安全重映射）；② **Lynx 节点与渐变拦截**（`LynxBaseUI.setBackgroundColor`、`BackgroundDrawable.setColor`、`BackgroundGradientLayer.setColorAndStop`、`UIText`／`FlattenUIText.setColor`），保留渐变明暗层次并避开错误红与金币黄；对 `BulletActivity`／`KmpCommunitySquareActivity` 与匹配 URL 的 `LynxView` 独立应用书荒广场配色。
  - 校验与实机实测（`HA2J3LSM`，国内 `7.5.1.17`）：`test.ps1`（88/88 Java + 11/11 Python）、`check.py`、`check_selftest.py`（40/40）、`assembleRelease`（`23.24 MB`）与 `check.py --packaged release` 全部通过；冷启动 `1736ms`。以主色「护眼青竹」（`#2F7D5B`／`#F2F7F3`）搭配书荒广场独立蓝色（`#2D6EB5`／`#F3F6FA`）实测：
    - **我的页**：整页背景由 `[246, 246, 246]` 变为 `[242, 247, 243]`（`#F2F7F3`），状态栏同步着色。
    - **赚钱页**：背景变为 `[242, 247, 243]`，「去签到」「去领取」「领红包」「点击领 1909」等按钮与「去查看」文字均变为 `#2F7D5B`。
    - **书荒广场独立页**：背景变为 `[243, 246, 250]`（`#F3F6FA`），「去发表」渐变按钮变为蓝色 `[55, 116, 183]`（与主界面绿色独立生效）。
  - 已知局限：赚钱页顶部「登录后现金红包天天领」渐变横幅图与书城／我的卡片中由服务端／DSL 直传的小号橙字（如「拯救了 X 万人的书荒」「书荒广场 >」「更新」角标）仍保持原色；夜间模式、关闭玻璃底栏后的实体底栏着色、GP 与旧版国内版实机尚未复测。
- **所有预设「主色调」默认改用透明状态栏（与原版默认一致）：**
  - 日间 6 组与夜间 5 组预设的 `primary` 均设为 `COLOR_UNSET`（`-1`），并在「主色调」行、预设缩略圆点与调色弹窗中提供棋盘格「透明状态栏（与原版默认一致）」显式选项（同时修复透明主色调下微缩预览第二张封面变黑的细节）。
  - `HostThemeHooks.kt` 在 `primary` 未设时直接保留 `Color.TRANSPARENT` 并关闭 `isStatusBarContrastEnforced`（不再回退为不透明 `bgRgb`），按页面底色亮度自动维持状态栏图标深浅。
  - 平板实测（`HA2J3LSM`，国内 `7.5.1.17`，冷启动 `1626ms`）：启用「护眼青竹」后书城顶部状态栏与页面背景无缝融为 `[242, 247, 243]`（不再出现旧版 `[231, 240, 233]` 实色顶条），赚钱页状态栏完全透明透出顶部横幅；测完已恢复默认并关闭总开关。
- **优化「番茄主题色」启动与滑动流畅度（`HostThemeHooks.kt`）：**
  - 启动时将全部 13 项配置快照进基础类型字段并在未启用／无自定义色时直接早退；以事件驱动的 `refreshNightState()` 替代高频 `SkinManager.isNightMode()` 反射；改为直接替换 `a66.a.b` 静态字段并在 KMP `Proxy` 中按方法缓存返回值；玻璃底栏启用或未设底栏色时不再挂钩全局 `View.setBackgroundDrawable`；为 `remapBrandOrange` 增加有界缓存。
  - 针对 `Resources` 热路径增加 `IntArray(4096)` 直接映射负缓存（消除非主题资源的装箱、`ConcurrentHashMap` 与 `ThreadLocal` 开销）；窗口背景不再在透明窗口上强制叠加多余的全屏 `ColorDrawable` 也不再重复调用 `decorView.setBackgroundColor`。
  - 校验与实机前后对比（`HA2J3LSM`，国内 `7.5.1.17`，樱粉柔光 + 透明状态栏，`全局玻璃` 5/5 开启）：`test.ps1`（88/88 Java + 11/11 Python）、`check.py`、`check_selftest.py`（40/40）、`assembleRelease`（`24,372,003` 字节，SHA-256 `F80265C62F66FC44948C89F896C0E44F11F195D3DCCC770F2F1878465F7530E2`）与 `check.py --packaged release` 全部通过。
    - **冷启动**：优化前 `1626ms` → 优化后稳态 `1335–1411ms`（关闭主题色基准 `1347–1498ms`）。
    - **书城滑动掉帧（Android 汇总）**：优化前 `23.03%`（`35/152`，`p99=105ms`）→ 优化后 `5.14%–8.29%`（`p50=13–14ms`，`p90=18–20ms`，`GPU=12.75ms`），与同批关闭主题色连测 3 轮基准（`3.36%–6.34%`，`p50=14ms`，`p90=19ms`，`GPU=12.21–13.23ms`）接近。
    - **我的页／赚钱页滑动**：开启后分别为 `7.29%`（`p50=11ms`，`p90=19ms`；关闭基准 `7.31%`，`p50=10ms`，`p90=19ms`）与 `1.59%`（`p50=9ms`，`p90=12ms`；关闭基准 `0.87%`，`p50=9ms`，`p90=11ms`）。
    - 三页视觉效果（樱粉柔光 + 透明状态栏）复核正常，测完已恢复开关为关闭。未实机复测：夜间模式切换、未开玻璃底栏时的实体底栏、书荒广场独立页性能对比、GP 与旧版国内版。
- **修复书城论坛文字海报帖子文字区未生效（纯白无磨砂模糊）的问题（`PostCardGlass.kt`）：**
  - 根因（国内 `7.5.1.17` 实测布局 `res/h/b7n.xml`／`Le54/m2`／`Lo54/i`）：① 使用文字海报模板的帖子会隐藏原 `SimpleDraweeView` 封面图，改为在同级 `FrameLayout` 中异步挂载 `ComposeView` 海报，`PostCardGlass` 仅采样 `ImageView` 而忽略了该容器；② 此类卡片无左上角角标时 `StaggeredTagView` 监听节点为 `View.GONE`，原 `anchor.isShown` 判断会直接跳过整张卡片。
  - 修复：在 `PostCardGlass.kt` 为 `single && cover != null` 卡片改为检查 `currentCard.isShown`，并在封面 `ImageView` 隐藏时回退采样同级全尺寸海报 `FrameLayout`（仅录制其底部 35% 到既有 `RenderNode` 缓存，附单次 `+220ms` 延迟补采以等待异步 `ComposeView` 首帧落绘，无持续重录）；`tests/PostCardGlassTest.java` 新增 `posterChildFits` 边界用例。
  - 校验与实机前后对比（`HA2J3LSM`，国内 `7.5.1.17`）：`test.ps1`（88/88 Java + 11/11 Python）、`check.py`、`check_selftest.py`（40/40）、`assembleRelease`（`24,388,391` 字节，SHA-256 `8AD2710BD25A4F8AFCC5F8D8A8254DE51F1177F20936E053345A6EFBB5931134`）与 `check.py --packaged release` 全部通过；冷启动 `1491ms`，书城滑动掉帧 `7.01%`（`p50=14ms`，`p90=21ms`，`p99=44ms`）。修复前文字海报卡片（「对日本篇的想法」／「我比秦宪他爹还着急他结婚秦宪」）文字区为纯白 `(255, 255, 255)`；修复后（「关于新马甲思考2.0——依俺之见」，底图暖米 `(239, 227, 206)`）文字区呈暖米色磨砂模糊 `(243, 235, 225) → (247, 241, 232)`，无报错日志。夜间模式、GP 及旧版国内版实机尚未复测。
- **修复 Compose 书卡／漫剧卡被纯灰加载占位底截胡导致文字区泛白灰的问题（`CardGlassHooks.java`）：**
  - 根因（`HA2J3LSM`，国内 `7.5.1.17` 实测复现「亲妈改嫁厂长，妈宝女跟着享福啦2」）：2px 接缝像素分析显示顶部存在 `CardGlassHooks` 的 `0.75dp` 白色高光线 `(253, 253, 253)`，其下为 `(249, 249, 249) → (250, 250, 250)`（与 `0x52FFFFFF → 0x72FFFFFF` 叠在 `#F6F6F6` 纯灰底上完全吻合）；旧 `placeholderPixels` 仅拒绝 `RGB ≥ 248`，导致 `#F6F6F6`（`246`）纯灰占位图漏网并写入 `sourceCache`，覆盖不到真封面色。
  - 修复：在不改动 `placeholderPixels` 契约的前提下新增 `neutralPlaceholderPixels(int[])`（拦截极低对比度且无彩度的浅灰/深灰占位图，覆盖 `#F6F6F6`／`#EBEBEB`／`#222222` 等加载占位底，不误伤浅色图文海报或彩色封面），同步更新 `tests/CardGlass616Test.java` 与 `tests/fixtures/baseline/CardGlassHooks.tsv`（原始历史指纹校验通过）。
  - 校验与实机复测（`HA2J3LSM`，国内 `7.5.1.17`）：`test.ps1`（88/88 Java + 11/11 Python）、`check.py`、`check_selftest.py`（40/40）、`assembleRelease`（`24,388,388` 字节，SHA-256 `C59979A1ABB63F55FFE69C198B7CE033A13B886034042A0B9B54AED603D34A62`）与 `check.py --packaged release` 全部通过；冷启动 `1825ms`（装包后首次）；连滑及刷新后共扫描 25 屏零纯灰/纯白占位误锁，无报错日志。夜间模式与 GP 刷新复测尚未进行。
- **根治 Compose 书卡／漫剧卡刷新后偶发丢失模糊底图（露出 `#F6F6F6` 灰底）并顺带降低书城滚动 GPU 开销（`CardGlassHooks.java`）：**
  - 根因（`HA2J3LSM`，国内 `7.5.1.17` 实测复现「仙界归来」「三年后，我含泪继承了一千亿」）：1px 接缝像素均为 `0.75dp` 白色高光线 `(253, 253, 253) → (252, 252, 252)`，其下为 `(249, 249, 249) → (250, 250, 250)`（与 `0x52FFFFFF → 0x72FFFFFF` 直接叠在 `#F6F6F6` 页面灰底上完全吻合），且打开命中日志连刷 40 余屏未见接受 `#F6F6F6` 源图——说明嵌套在 `ComposeView` 内的 `RenderNode + RenderEffect` 偶发空绘；同时顺带补拦底部 35% 透明的封面（`(average >>> 24) < 96`）并放宽纯灰水印占位容差（`maxV - minV <= 48`、`minV >= 180 || maxV <= 88`）。
  - 修复：将 `CardGlassHooks.java` 的文字区模糊底图改为复用既有高斯模糊算法生成紧凑缓存位图（`≤64×24`）并以 `canvas.drawBitmap` 直接绘制，避免嵌套 `RenderNode` 丢图层并免除每帧 GPU 模糊着色开销；同步更新 `tests/CardGlass616Test.java` 与 `tests/fixtures/baseline/CardGlassHooks.tsv`（原始历史指纹校验通过）。
  - 校验与实机复测（`HA2J3LSM`，国内 `7.5.1.17`）：`test.ps1`（88/88 Java + 11/11 Python）、`check.py`、`check_selftest.py`（40/40）、`assembleRelease`（`24,388,400` 字节，SHA-256 `D8FCFA51CD6042E28E8BE60156B4A2A982425EACF0309D0B8E3363B09AE8B549`）与 `check.py --packaged release` 全部通过；冷启动 `1676ms`；已关回「输出命中日志」。连续 3 次「确认刷新」＋ 12 屏快滑扫描 **`0/12`** 屏出现纯灰底，无报错日志；书城滚动帧率明显改善：掉帧 `4.24%`（原 `5.14%–8.29%`）、`p50=11ms`（原 `14ms`）、`p99=23ms`（原 `31–46ms`）、`GPU p50=4ms`（原 `6–7ms`）。未实机复测：夜间模式与 GP 版刷新复测。
- **补全书城带播放量视频帖子卡片（`res/h/b8v.xml`）文字区磨砂模糊（`PostCardGlass.kt`）：**
  - 根因（`HA2J3LSM`，国内 `7.5.1.17` 实测复现「一位穿越者，成了律者打败了『神』重塑世界，却又失去了一切」／`1.6万播放`）：该布局中 `StaggeredTagView` 监听节点直接挂在根 `ImpressionConstraintLayout` 下（不在封面 `FrameLayout` 内），原 `bindSingleCard()` 的 `box → root → list` 层级判断直接跳过。
  - 修复：在 `PostCardGlass.kt` 新增 `bindVideoCard()` 与 `videoShape(...)`（匹配根 `ImpressionConstraintLayout` 下含单个 `SimpleDraweeView` 的封面 `FrameLayout`、`ScaleTextView`/`ScaleBDTextView` 标题与 `NameWithQualityLayout` 作者行，零混淆名依赖），`tests/PostCardGlassTest.java` 新增 4 条边界用例。
  - 校验与实机前后对比（`HA2J3LSM`，国内 `7.5.1.17`）：`test.ps1`（88/88 Java + 11/11 Python）、`check.py`、`check_selftest.py`（40/40）、`assembleRelease`（`24,388,387` 字节，SHA-256 `D8815EF5FB059A9171E8C8426A3ECF961E05818A3FFDC59C7F2BB8BB6B712F97`）与 `check.py --packaged release` 全部通过；冷启动 `1642ms`。复测命中的同一视频帖卡片（「一位穿越者……」，`27万播放`）：文字区由修复前纯白 `(255, 255, 255)` 变为随封面着色的深灰磨砂模糊 `(146, 135, 133) → (160, 146, 139) → (148, 148, 148)`，无报错日志。夜间模式、GP 及旧版国内版实机尚未复测。
- **升级「推荐榜外观」三风格玻璃与调试参数，并重构解耦「全局玻璃」选项（`RankGlassStyle.kt`、`NativeCoverGlass.java`、`GlobalGlassSurfaces.java`、`BookmallBusinessConfig.kt`、`Spec.kt`、`Pages.kt`、`ConfigBridge.kt`）：**
  - **推荐榜三种玻璃风格与调试项**：将 `极光氛围`／`书封取色`（默认）／`晶透液态` 做成「推荐榜外观 → 玻璃风格」实时切换选项（不重启番茄即生效），并新增 `圆角大小`（`0–32dp`，默认 `16`）、`白雾遮罩浓度`（`0–95%`，默认 `55`）、`书封晕染强度`（`12–64dp`，默认 `40`，仅书封取色）、`书封色彩饱和度`（`60–220%`，默认 `160`，仅书封取色）、`高光描边强度`（`0–100%`，默认 `65`）、`顶部光泽亮度`（`0–100%`，默认 `60`）与「恢复默认外观参数」，同时将自定义底图独立归入「自定义底图」分组。修复从后台切回番茄时 `RenderNode` 离屏缓存被回收可能导致「书封取色」短暂退回素底的问题。
  - **「全局玻璃」解耦、精简与新增参数**：彻底解耦 `glass_global_panels` 对推荐榜的影响（关闭「页面面板与弹窗玻璃」不影响推荐榜玻璃，关闭「启用推荐榜玻璃背景」干净恢复原版白底）；将原有重复的「书城液态」「我的液态」两个开关从界面移除（保留为隐藏旧键以便自动迁移与备份兼容）并合并为统一的「组件材质」（`磨砂 / 液态`），开关由 5 项精简为 3 项，同时新增「面板雾面浓度」（`10–95%`，默认 `55`）、「面板模糊强度」（`轻 / 标准 / 强`，默认 `标准`）及「恢复默认玻璃参数」。全模块共 **131 项可见设置**（`96` 布尔开关 + `35` 整型参数；含 `3` 个隐藏兼容旧键共 `134` 项同步键），`README.md` 与全部契约测试已同步更新，两份基线锁 `.tsv` 原始历史指纹校验通过。
  - **校验与实机复测（`HA2J3LSM`，国内 `7.5.1.17`）**：`test.ps1`（88/88 Java + 11/11 Python）、`check.py`、`check_selftest.py`（40/40）与 `check.py --packaged release` 全部通过；最新测试包 `D:\FQMK\release\pulp-6.2.1-147-release.apk`（`23.29 MB`，SHA-256 `6D061C0F54FA75D7B02D808FABCC824F5E04E1A14C3F620E6F1F023E2CF8F837`）。实测确认旧「液态」偏好已自动迁移至 `组件材质 = 液态`，三种风格不重启番茄实时切换生效，关闭「页面面板与弹窗玻璃」时推荐榜玻璃完整保留（pixel 采样一致），关闭「启用推荐榜玻璃背景」可干净恢复白底；冷启动 `1564–1734ms`，连续 3 次在设置与番茄间往返切换「书封取色」零退回素底（RGB 色差值恒为 `54`）。未实机复测：夜间模式、自定义推荐榜底图、各调试滑块极值截图、连续滚动帧率及 GP 版。
- **修复打开搜索框后书城上方颜色异常，以及「我的」页 KMP 搜索框玻璃未生效（`GlobalGlassSurfaces.java`）：**
  - **书城上方颜色异常**：`CN 7.5.1.17` 的 `BookstoreHeaderBgView` 位于 `fa_`（`ffr`）父容器外侧同级节点，原 `discoveryCandidates` 未遍历该同级分支导致 `hookNativeTop` 未接管，显示搜索框后暴露出暖桃 `(247,241,234)` 至浅绿 `(237,248,238)` 原生顶部背景；现于命中 `fa_` 时向上两层扫描同级 `BookstoreHeaderBgView` 与 `e3e`，恢复统一 `#F6F6F6` 底色。
  - **「我的」页搜索框玻璃未生效**：`CN 7.5.1.17` 的 `KmpFanqieMineFragment` 改为纯 KMP Compose（移除旧 `g64` 包装视图），`SearchWordDisplayViewKMP` 的 `on3.e.j` 绘制钩子因 `searchOwnerSurfaces` / `searchScope` 为空而退回纯白底；现于 `AndroidComposeView.dispatchDraw` 记录宿主并在命中时按尺寸自动绑定并缓存独立 `mine` 搜索玻璃表面（`8dp` 圆角，跟随「组件材质／雾面／模糊」），并抽出 `rebuildNode` 让静态搜索框首帧在切页触控后立即完成录制（保留非搜索面板的 `ScrollWorkGate` 保护与 `ClosingPerformanceTest` 契约）。
  - **校验与实机复测（`HA2J3LSM`，国内 `7.5.1.17`）**：`test.ps1`（88/88 Java + 11/11 Python）、`check.py`、`check_selftest.py`（40/40）、`assembleRelease`、`check.py --packaged release` 及 `GlobalGlassSurfaces.tsv` 原始指纹校验全部通过；测试包 `D:\FQMK\release\pulp-6.2.1-147-release.apk`（`23.29 MB`，SHA-256 `4C9E133301C8A48113340F9938831270F2AAE958C124160A718501B30A9BCDF3`）。实测修复后书城顶部统一为 `#F6F6F6`（`y=10/80` 全列均为 `(246,246,246)`），「我的」页搜索框呈现与书城搜索框一致的液态玻璃描边与高光（`y=92: (219,220,220)`、`y=94: (254,254,254)`、`y=140: (246,246,247)`、`y=191: (220,220,220)`）。未实机复测：夜间模式、磨砂材质切换、GP 版及旧版国内版。

## 6.2 · 正式版，versionCode 146

- **性能优化（不改动任何 `baseline/*.tsv` 历史校验文件，零符号表变更）：**
  - `HostSymbols.java`：新增 `State.types` 已校验类缓存与 `ClassSpec` 预切分集合，避免每帧重复 `Class.forName` 与 `HashSet`/`split(",")` 分配；为 `publicMethodName(owner, original, types)` 补齐按参数签名的线程安全缓存；为 `Profile` 预建 `methodActualNames` / `fieldActualNames` 索引，在 `matches()` 遇到非目标方法/字段名时直接短路返回，消除启动阶段对 `MainFragmentActivity` 等类枚举造成的大量描述符拼接与 `skip` 日志刷屏；`stableClass()` 移除正则 `split("\\$", -1)`。
  - `KmpMineSquareGlass.java`：在 `install()` 一次性解析并缓存全部反射类、方法、字段与混淆名（热路径零反射查找），复用修饰符方法名常量数组，按 `View` 缓存 `isStandaloneSquareOwner` 结果，并在引用未变时跳过重复 `WeakReference` 分配；移除未使用的 `exactField()`。
  - `PostCardGlass.java`：缓存 `RecyclerView` / `AndroidViewHolder` 类继承判定与书籍卡片封面 `ImageView` 引用，避免滑动期间每帧递归遍历封面子树；在 `onPreDraw()` 中早退不可见或零尺寸卡片并缓存 `Glass` 的屏幕密度。
  - `ModuleHook.java`：复用单一 `Handler` 实例、`Controller.queue` 遍历队列与资源名缓存（`Resources -> Map<Integer, String>`，上限 4096），当 `mineRoots` 为空时直接短路 `inMine()`，并将活动名与开关判断提到 5,000 节点 BFS 循环外。
  - `KmpMineOrderHooks.java`：按状态类线程安全缓存 `label`/`visible` 字段与 11 参拷贝方法；`LegacyTabIcons.java`：缓存 `Resources.getIdentifier()` 图标 ID 查找结果；`ControlCatalog.java`：用单一守护 `ScheduledExecutorService` 取代每次批量上报新建线程。
- **测试与校验**：扩展 `tests/LookupCacheTest.java` 覆盖带参方法缓存、类缓存、`matches()` 静默快路径与 6,000 次并发查询；`test.ps1`、`assembleRelease`、`lintRelease`（`0 Error / 50 Warning`）与 `python -B tools/check.py --packaged release` 全部通过。
- **版本号升至 `6.2`（`versionCode 146`）**：同步更新 `app/build.gradle.kts`、`AndroidManifest.xml` 与 `README.md`，生成发布候选包 `pulp-6.2-146-release.apk`（`23,962,414` 字节 / `22.85 MB`，SHA-256 `EF10DF5D258AA3C8D86BF511E21BEAFFC19F74C401C507658D5537BABED80452`）。
- **平板 `HA2J3LSM`（`com.dragon.read 7.5.1.17`）对比实测**：
  - 启动日志刷屏与队列溢出消除：R47 `PID 14848` 触发 `AsyncLog` 256 槽溢出（`e0-5`→`e0-3ee`，日志中残留 `251` 条 `method/field skip`）；6.2 `PID 19401` 启动共 `76` 条日志（仅 `3` 条 skip、无队列溢出），`All hooks installed in 161ms`（首次安装后 `351ms`，第 2 次 `221ms`，第 3 次 `161ms`）。
  - 冷启动（`am start -W`）：R47 为 `1695 / 2405 / 2257 ms`；6.2 安装后首启 `3575ms`，稳态 `2263 / 1643 ms`。
  - 内存占用（`dumpsys meminfo`）：`TOTAL PSS` `1,506,291 → 1,247,523 KB`（`-17.2%`），`Java Heap` `269,420 → 202,576 KB`（`-24.8%`），`Native Heap` `398,820 → 352,376 KB`（`-11.6%`），`Graphics` `196,072 → 120,612 KB`（`-38.5%`）。
  - 滑动帧率（`dumpsys gfxinfo framestats`）：书城滑动掉帧率 `10.89%`（`11/101`）→ `7.41%`（`4/54`）；「我的」页切页后首次滑动 `25.37%`（`17/67`）→ `25.83%`（`31/120`，含切页冷图解码），图片就绪后反向稳态滑动为 `13.45%`（`16/119`，`p90=27.55ms` / `p99=48.42ms` / `max=53.04ms`）。
  - 实机截图确认：`v62-store.png` 与 `v62-mine.png` 中书城与「我的」页卡片及「书荒广场」均维持完整圆角模糊玻璃、顶部「商城」保持隐藏、底部 `y=3180` 无白块（`white_ratio=0.052`）。
- **移除传统纯 Java 界面构建并推进 Java → Kotlin 迁移**：
  - 删除 `legacy-java/`（旧纯 Java `SettingsActivity.java`）、`build.ps1` 及仓库根目录旧版 `AndroidManifest.xml`，并同步清理 `app/build.gradle.kts`、`app/src/main/res/values/strings.xml`、`README.md`、`tools/check.py`（改直接读取 `app/build.gradle.kts` 元数据）、`tools/check_selftest.py`、`tests/HostNetworkStateTest.java` 中的旧构建引用。
  - 将 `src/io/github/mianxyz/fanqiecustomizer/` 下全部可迁移的 **53** 个 Java 文件分 4 批迁为 Kotlin（含 `ModuleHook.kt`、`HostSymbols.kt`、`Legacy60832Hooks.kt`、`OfflinePanel.kt`、`KmpMineSquareGlass.kt`、`Rules.kt`、`LegacyTabIcons.kt`、`PostCardGlass.kt`、`HostAutoAdapter.kt`、`LiquidGlassRenderer.kt`、`SettingsBackup.kt`、`FanqieAdHooks.kt`、`ControlCatalog.kt`、`BookExport.kt`、`BookWriter.kt` 等），并保留 6.2 全部性能优化与 `data`/`tool` 卡片隔离修复；`test.ps1` 接入本地缓存的 `K2JVMCompiler` 2.4.21 与 `javac` 联合编译。
  - `src/` 下仅保留 **25** 个 `.java` 文件（23 个受 `tests/fixtures/baseline/*.tsv` SHA 锁定的历史基线文件 + 受 `GlobalGlassIsolationTest` 字节锁定的 `RefreshConfirm.java` + 自动生成的混淆符号表 `HostSymbolData.java`），手写 Java 由 **77** 减至 **24**（**-68.8%**），全仓 Kotlin 文件共 **67** 个（`src/` 53 + `app/src/main/kotlin/` 14）。
  - 校验与真机复测：`test.ps1` 通过 **83/83** Java 测试、**11/11** Python 测试、`check.py` 及 `check_selftest.py`（40 项故意错误全部检出）；`assembleRelease`、`lintRelease`（`0 Error / 76 Warning`，新增主要是 `UseKtx` 风格建议）及 `check.py --packaged release` 通过；产出新发布包 `pulp-6.2-146-release.apk`（`24,077,110` 字节，SHA-256 `5B77035EE68A4A7445FBF7AE997B70EE7C899B65FF30D8B5D4121C4ED88B8339`）。覆盖安装到 `HA2J3LSM`（`com.dragon.read 7.5.1.17`）后冷启动 `3132ms`，`All hooks installed in 345ms`（零 `FAILED`/溢出，66 条模块日志），`SettingsActivity` 冷启动 `651ms`（显示已同步 `70 / 88` 项）；实机截图 `D:\FQMK\_work\pulp-kt-verify\store.png`、`mine.png`、`settings.png` 确认书城/「我的」卡片与「书荒广场」模糊正常、「商城」已隐藏、悬浮底栏居中且底部无白块。
- **漏洞排查与性能优化（不改动任何基线校验文件）**：
  - 安全与稳定性修复：`SettingsProvider.kt` 新增 `callerAllowed()`（仅放行自身与目标宿主包）与 `openFile()` `canonicalFile` 目录校验；`SettingsBackup.kt` 严格校验 `\uXXXX` 十六进制并拒绝未转义控制字符；`BookPictures.kt` 增加 `account`/`id` 校验与本地缓存 `16MB` 上限；`RankImageStore.kt` 限制 `revision` 文件读取上限 `128B`；`ChapterStore.kt` 与 `EmbeddedPrefs.kt` 改为唯一临时文件并补齐 `AtomicMoveNotSupportedException` 回退；`ShelfQueue.kt` 安全跳过损坏/空 ID；`ModuleHook.kt` 补齐 `installed` `@Volatile` 与 `updateCounts()` 行数防越界；`ScrollWorkGate.kt` 防护空 `window`。
  - 并发与性能修复：`LegacyTabIcons.kt`、`PostCardGlass.kt`、`KmpMineSquareGlass.kt`、`ShelfPanel.kt` 全部 `WeakHashMap` 改为线程安全；`BookmallBusinessConfig.kt`、`RankImageClient.kt`、`SettingsApp.kt` 改用单一守护线程池（不再在每次切页新建线程，且设置页外部备份文件写盘移出主线程）；`ShelfPanel.kt`、`ShelfQueue.kt` 线程改守护并修复 `ShelfPanel` 全局布局监听常驻泄漏；`FanqieAdHooks.kt` 按类嵌套计数并限制 `256` 槽消除热路径字符串拼接；`KmpMineSquareGlass.kt` 节流 `IdentityWeakMap.clean()` 并复用 `ThreadLocal` 采样数组与惰性 `Rect`；`BookWriter.kt` 重写无 Stream 快路径 `clean()`；`RankImageStore.kt`/`RankImageClient.kt` 共享查表 `sha256Hex` 消除 `String.format` 开销；`BookPictures.kt` 缓存 Fresco 反射句柄；`RankImageActions.kt` 移除主线程重复磁盘读取。
  - 验证与真机复测：新增回归断言后 `test.ps1`（83/83 Java + 11/11 Python）、`check.py`、`check_selftest.py`（40/40）、`assembleRelease`、`lintRelease`（`0 Error / 76 Warning`）及 `--packaged release` 全部通过；新发布包 `pulp-6.2-146-release.apk`（`24,093,489` 字节，SHA-256 `0DD9BA9CB88B63092B6CDE42D6EBFCE3E741328A3309A388CD7698EDD9AC4A42`）。平板 `HA2J3LSM` 实测非授权方（`adb shell`）调用 `SettingsProvider` 的 `settings` 与 `record_hits` 均返回 `Result: null`；稳态 `All hooks installed` 由 `190ms` 降至 `141ms`（零 `FAILED`）；书城累计掉帧 `14.66%`（`45/307`, `p99=97ms`）→ `9.09%`（`35/385`, `p99=48ms`），「我的」末 120 帧窗口掉帧 `9.17%`（`11/120`）→ `5.00%`（`6/120`）；`after-store.png`、`after-mine.png` 视觉无回退。
- **第二轮深度漏洞排查与 UI/热路径优化（覆盖 `app/src/main/kotlin/` 与剩余工具类，并只读扫描 24 个保留非数据 Java 文件）：**
  - 主线程防 ANR 与防重入：`SettingsApp.kt` 暴露 `runIo(Runnable)` 复用单一 FIFO 守护线程池；`SettingsActivity.kt` 将 SAF 导入/导出流读写（导入上限 `64 KB`）移出主线程并增加 `isFinishing || isDestroyed` 回调防护，同时用 `remember` 缓存 `Panel.Health`（健康自检）与 `Panel.Changes`（差异计算）避免重组反复读取系统状态；`AppreciationDialog.kt` 将赞赏码保存（解码/压缩/写 `MediaStore`）移至后台线程并加入 `saving` 状态防重复点击。
  - 缺陷与边界修复：`FanqieAdPositionRules.kt` 修复 `adConfigImpl`、`seriesFlowMethod`、`landscapeInsertMethod` 对 64 位 `versionCode` 使用 `.toInt()` 截断的缺陷（改为 `Long` 匹配 `73932L`/`74732L`/`74932L`/`75117L`）；`ModuleHook.kt` 为 `6.0.8.32` 隐藏视图补齐主线程检测与 `mainHandler.post` 调度，防止子线程触发 `CalledFromWrongThreadException`；`ShelfBooks.kt` 对 `getChapterItemList` 返回值补齐空 `Map` 类型判断。
  - 绘制热路径降分配：`BarPreview.kt` 复用 `Path`、`CanvasDrawScope`、`Paint` 与 `PorterDuffXfermode`；`Pages.kt` 将 `BarSettings` 预设表提升为顶层 `BAR_PRESETS` 避免拖动滑块时重复创建嵌套 `Map`。
  - 只读扫描 24 个保留的非数据 `.java` 文件（23 个基线锁定文件 + `RefreshConfirm.java`）：未发现 `HttpURLConnection`/`URL`/`Runtime.exec`/`MODE_WORLD_*` 风险调用；`PixelCopy` 仅出现在受 `GlobalGlassIsolationTest` 约束的 `GlobalGlassSurfaces.java` 弹窗截图中；16 个文件内的 `new WeakHashMap` 属于主线程视图缓存（受基线 SHA 锁定保持不动）。
  - 验证与真机复测：`tests/FanqieAdPositionRulesTest.java` 新增 `(1L << 32) | 75117L` 高位防截断回归断言；`test.ps1`（83/83 Java + 11/11 Python）、`check.py`、`check_selftest.py`（40/40）、`assembleRelease`、`lintRelease`（`0 Error / 76 Warning`）及 `--packaged release` 全部通过；最终包 `pulp-6.2-146-release.apk`（`24,093,481` 字节，SHA-256 `0BE4ECDC4C9D57D9708C3591DE798AD44EE9E99A3312B0AAE4B5F6769CA098B0`）。平板 `HA2J3LSM`（`com.dragon.read 7.5.1.17`）覆盖安装后，番茄冷启动 `1269ms`、`All hooks installed in 121ms`（零 `FAILED`），`SettingsActivity` 与 `BarPreview` 运行零异常；`pulp-bar-preview.png` 与 `after2-store.png` 视觉确认底栏经典胶囊预览、官方图标（`32dp`）、卡片玻璃模糊与底部无白块均正常。
- **第三轮漏洞排查与性能优化（覆盖导出、离线下载、广播/IPC、遗留适配与渲染/存储工具类）：**
  - 安全修复：`SettingsResponder.kt` 新增 `isOrderedBroadcast` 与 Android 14+（API 34+）`sentFromPackage` 调用方白名单校验，并在 `ModuleHook.kt` 的 `requestByBroadcast()` 中通过 `BroadcastOptions#setShareIdentityEnabled(true)` 传递可信身份、`getResultExtras(false)` 避免空包误判（`HA2J3LSM` 实测修复前未授权 `adb shell` 广播读取到 `3536` 字节配置，修复后无返回值）；`SettingsProvider.kt` 将 `caller == null` 放行改为 `Binder.getCallingUid() == Process.myUid()`，封堵跨进程空包名绕过。
  - 稳定性、防丢失与边界修复：`EmbeddedPrefs.kt` 改为先原子 `renameTo` 再回退删旧拷贝，避免覆写中断丢失 `settings.txt`；`SettingsApp.kt` 将内嵌模式 `EmbeddedPrefs.writeHost` 移至后台守护队列；`BookWriter.kt` 修复 `part.images[image++]` 越界风险（先判 `image >= part.images.size` 抛 `IOException`）、调整 `fileName()` 顺序消除 `".hidden"` 前导点残留，并在无 `\ufffc` 章节跳过 `replace`；`BookExport.kt` 移除 `createDocument`/`insert` 非空断言 `!!` 并保护游标空列；`OfflinePanel.kt` 修复导出失败时进度条误显示 `100%` / 「继续阅读」的问题、弹出新弹窗前关闭旧 `secondary`，并拆分 `batchTimeout` 避免持有已销毁 `Activity` 18.2 秒；`QrSaver.kt` 校验 `MediaStore.update == 1` 并在旧版写入失败时清理半成品文件；`LiquidGlassRenderer.kt` 保护 `Spring.step` 拒绝非有限/非正刚度与越界阻尼防止 `NaN`；`LocalPrefs.kt` 过滤搜索词里的分隔符 `\u001F`/换行并清理未使用导入；`ControlCatalog.kt` 在调度异常时重置 `FLUSH_SCHEDULED` 并跳过空行。
  - 性能与线程安全：`HostAutoAdapter.kt` 修复 `versionCode` 距离计算 `Long` 溢出并在 `registerFromCandidates()` 内按类缓存 `declaredMethods` 索引避免重复克隆 `Method[]`；`Legacy60832Hooks.kt` 缓存反射 `Field`/频道 `Method`（`synchronized(FIELD_CACHE)` 加锁）且仅在尺寸/边距/对齐变化时重设 `bar.layoutParams`；`LegacyTabIcons.kt` 将 `CUSTOM_*` 四个 `WeakHashMap` 同步化；`SettingsBackup.kt` 在 UTF-8 编码前先按 `json.length > MAX_BYTES` 快速拒绝超长输入。
  - 验证与真机复测：在 `SettingsCatalogTest.java`、`BookWriterTest.java`、`LiquidGlassRendererTest.java`、`HostAutoAdapterTest.java` 补充回归断言；`test.ps1`（83/83 Java + 11/11 Python）、`check.py`、`check_selftest.py`（40/40）、`assembleRelease`、`lintRelease`（`0 Error / 76 Warning`）与 `--packaged release` 全部通过；最终包 `pulp-6.2-146-release.apk`（`24,093,487` 字节，SHA-256 `AE1F850AB7A68CD816857A9C2FBB679037B478EAE8C983159909D2984F1FE301`）。平板 `HA2J3LSM` 复测确认未授权 `REQUEST_SETTINGS` 广播不再返回 `extras`、`SettingsProvider` 两接口均返回 `Result: null`；番茄冷启动 `1582ms`、`All hooks installed in 140ms`（零 `FAILED`），`SettingsActivity` 热启动 `130ms` 零异常；`after3-store.png` 视觉确认书城榜单/卡片/「书荒广场」模糊、悬浮经典胶囊底栏与底部无白块均正常。
- **全仓一次清仓审计与永久防回归固化（100% 覆盖 67/67 Kotlin、24/24 手写 Java 只读盘点、`AndroidManifest.xml`、`app/build.gradle.kts` 与 `tools/check.py`）：**
  - 存储/队列/规则修复：`ShelfQueue.kt` 在 `work()` 入口与 `finally` 清除遗留中断位 `Thread.interrupted()`（修复暂停后再次继续误报失败）、显式透传中断异常并改用 `apply()`；`BookPictures.kt` 按类缓存 `getUnderlyingBitmap`、分离 `ref.close()` 与 `closeSource` 的 `finally`、消除 `!!` 并对 `jpeg()` 补齐 `2400px` 缩放与 `16 MiB` 上限、在二次解码前判 `outWidth/outHeight > 0`；`ChapterStore.kt` 单次读取 `len = f.length()` 消除 TOCTOU 并在 `put()` 校验 `32 MiB` 上限；`BookmallBusinessConfig.kt` 改用 `AtomicBoolean` 并复用 `prefs.all`；`RankImageClient.kt` 增加 `postedRevision` 消除重复解码；`RankImageStore.kt` 对 `save()`/`clear()` 加 `@Synchronized` 并在 `atomic()` 用 `finally` 覆盖非 `IOException` 回滚；`ScrollWorkGate.kt` 增加 `recyclerInstalled` 幂等保护并在窗口挂载/卸载时动态增删滚动监听；`ShelfBooks.kt` 循环外缓存反射成员并移除 `!!`；`ShelfPanel.kt` 补齐 `isFinishing/isDestroyed` 检查并在 `decorView` 卸载时关闭主弹窗与确认框；`BarInteractionRules.kt` 全面防护 `NaN`/`Infinity` 与整数越界。
  - 核心 Hook 与玻璃热路径修复：`HostSymbols.kt` 将 `map[key]` 查找提前至 `uniqueValue` 全表扫描前，并为缺失/歧义公共成员缓存 `MISSING` 哨兵；`KmpMineSquareGlass.kt` 在 4 个全局 Hook 入口短路 `!enabled()`、`IdentityWeakMap` 引入无 `WeakReference` 分配的 `ProbeKey` 与空表无锁早退、`getOrPut()` 原子化、`aq6.s` 反射句柄缓存并复用匹配结果、`capture()` 增加 `BitmapDrawable` 快路径/占位图负缓存/异常 `copy.recycle()`、`imgA` 延后参数拷贝；`LegacyTabIcons.kt` 将方法缓存键改为 `Class<*>` 并使用 `WeakReference<Method>`、以 `Int` 位字段取代每帧 `stateKey` 字符串拼接、复用不持有 `labelView` 的 `align` 回调并去重 `post`、`SilhouetteDrawable` 仅在需镂空图标处 `saveLayer` 并配 `try/finally`；`ModuleHook.kt` 在 BFS 中自顶向下传递 `inMine` 消除 `O(N×depth)` 加锁回溯、`logged` 限额 `1024`、循环外复用 `xy` 并跳过未变更 `badge` 监听重建；`FanqieAdHooks.kt` 仅在 `debug` 开启时拼接命中日志。
  - Compose UI 与构建修复：`SettingsActivity.kt` 改用 `application as? SettingsApp` 安全转换、`LaunchedEffect` 清理重建后失效的 `ImportPreview`、导出流使用 `"wt"` 截断模式（回退 `"w"`）、后台回调改用 `applicationContext` 防泄漏并修复 `n < 0` EOF 判定与 `ActivityNotFoundException`、`displayName(k)`、`versionName ?: "未知"` 及旧 `glass_bottom_bar_docked` 状态显示；`BarPreview.kt` 修复 `backdropCache` 遗漏 `classic` 样式位与 `density` 的陈旧模糊缺陷、补充 `DisposableEffect` 释放 `RenderNode`/`LiquidGlassRenderer`、限定 `saveLayer` 与记忆化渐变笔刷；`LiquidGlassRenderer.kt` 按实例复用 `RuntimeShader` 与同半径模糊 `RenderEffect`；`Navigation.kt` 修复 RTL 拖拽方向并保护零宽与图标索引；`Pages.kt` 仅在 `glassEnabled` 时录制 `contentLayer`、提升预设与原型文案列表至顶层并捕获 `getPackageInfo` 异常；`RankImageActions.kt` 改用后台守护串行队列消除泄漏与并发竞态、异常时同步刷新 `custom` 状态；`AppreciationDialog.kt` 改为点击时检查 API 28 存储权限；`app/build.gradle.kts` 流式计算归档 APK SHA-256 避免整包读入内存。
  - 永久静态检查与回归测试：`tools/check.py` 扩展清单元数据检查（禁止明文流量/旧版外置存储/正式包 `testOnly`）、将隐私/安全规则扩至全部模块自有 `src/` Kotlin 文件（禁 `WebView`/`ProcessBuilder`/`Runtime.exec`/`MODE_WORLD_*`/`application as SettingsApp`）、固化 `SettingsProvider` UID 校验/`SettingsResponder` 发送方校验/`"wt"` 覆写/禁止关键 IPC 处 `!!`/`ShelfQueue` 中断清理/`ChapterStore` 长度校验，并扩充 Git 忽略黑名单；`BarInteractionRulesTest.java` 新增非有限值回归断言。
  - 只读基线盘点说明：24 个手写 `.java` 文件（23 个受 `baseline/*.tsv` 锁定 + `RefreshConfirm.java`）**未发现可利用安全漏洞**；内部非安全类问题（如部分日志集合无上限、未同步 `WeakHashMap`、全局 Draw/反射热点）因受 SHA 基线锁定未擅自修改，已在汇总报告中完整列明。
  - 验证与真机复测：`test.ps1`（83/83 Java + 11/11 Python）、`check.py`、`check_selftest.py`（40/40）、`assembleRelease`、`lintRelease`（**`0 errors, 75 warnings`**，再降 1 条警告）与 `--packaged release` 全部通过；最终包 `pulp-6.2-146-release.apk`（`24,126,261` 字节，SHA-256 `B91E58BD9072B38C2C0391918BDA1A2CE899746E850A074B5EF0467C3C3F3915`）。平板 `HA2J3LSM` 实测：`REQUEST_SETTINGS` 广播无 `extras` 返回、`SettingsProvider` 两接口均返回 `Result: null`；番茄冷启动 `1298ms`、`All hooks installed in 120ms`（零 `FAILED`/异常）；`final-store.png` 与 `final-bar-preview.png` 视觉验收通过。
- **修复 `7.5.1.17` 电商惊喜券弹窗仍弹出（不改动基线锁定的 `UpdatePopupHooks.java`）：**
  - 根因定位（定向 DEX 索引 + 单类反编译实证）：实机截图中的「番茄送你电商惊喜券 / 抖音授权领取」弹窗为 `SmallPromoCouponDialog`（`wi4.j0`），由 `NsUgDependImpl.initPopReceivers()` 注册的 `CouponPopReceiver#e` 直接 `show()`，并通过 `av6.a.f -> PopProxy.enqueue$utils_release(...)` 入队；原 `UpdatePopupHooks.java` 仅拦截 5 参 `PopProxy.enqueue`，遗漏了 6 参 `enqueue$utils_release` 与 Receiver 入口，且 `UpdatePopupRules.kt` 缺少已核验归属 `CouponPopReceiver` 的 `bookmall_ecom_auth_guidance` 与 `ECCouponBanner` 的 `expend_ec_coupon_bottom_banner`。
  - 修复实现：新增 `CouponPopupHooks.kt`（在 `ModuleHook.kt` 中紧随 `UpdatePopupHooks` 注册），直接拦截 `PopProxy.enqueue$utils_release`（6 参）、`PopProxy.popup`（6 参，不依赖缺失的 `HostSymbolData` 行）、`PopProxy.injectPopReceiver` 动态挂载的优惠券接收器及直调 `CouponPopReceiver#e`，命中 `hide_coupon_popup` 时调用 `IListener.intercept()` 或 `callback.onFailed("pulp_coupon_blocked")` 释放弹窗队列锁（不匹配界面文字、不领取优惠券、不触发抖音授权）；`UpdatePopupRules.kt` 补入 `bookmall_ecom_auth_guidance` 与 `expend_ec_coupon_bottom_banner` 并保持 `bookmall_caijing_popup` / `bookmall_douyin_auth_guide` / `tt_ecom_marketing_popup` 原样放行；`UpdatePopupRulesTest.java` 补充规则与接收器签名匹配断言。
  - 顺带实机修复：`KmpMineSquareGlass.kt:770` 的 `Key.equals()` 原 `when (other) { this -> true }` 会编译为 `Intrinsics.areEqual(other, this)` 触发 `StackOverflowError`，改为 `if (other === this) return true`（全仓检索确认无第二处同类写法）。
  - 验证：`test.ps1`（83/83 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 75 warnings`）与 `--packaged release` 全部通过；产出 `pulp-6.2-146-release.apk`（`24,126,261` 字节，SHA-256 `51C6785D0829B327297EBB85C590DCB1D66E013EB7954C81547C1B3567611FA8`）。
- **修复手机系统暗黑模式下浅色番茄主题错配 & 书城下滑状态栏处实心遮挡条：**
  - 根因定位：
    1. 主题错配：核验 `7.5.1.17` 的 `SkinManager.isNightMode()` 实际读取番茄自身皮肤（`curSkin == Skin.DARK`），但 `NativeCoverGlass.java`、`SquareGlassHooks.java`、`KmpMineSquareGlass.kt`、`PostCardGlass.kt`（回退分支）、`BottomNavigationHooks.java` 与 `Legacy60832Hooks.kt` 仍直接读取系统 `configuration.uiMode`，导致系统暗黑模式开启而番茄保持浅色时，榜单与书荒广场叠出深色玻璃遮盖黑字。
    2. 状态栏遮挡：`BookmallBusinessViews.java` 在搜索栏和频道栏均隐藏（`allHidden`）时仍给 `ar`（`DetectTouchEventFrameLayout`）写入 `paddingTop = status_bar_height`（平板实测 `0,84-2000,3200`），使内容下滑到 `y=status` 处被硬裁切，在浅色页面露出一整条白块、深色页面露出黑块。
  - 修复实现：新增 `HostTheme.kt`（由 `ModuleHook.kt` 注入宿主 `ClassLoader` 缓存 `SkinManager.isNightMode()`，仅在缺失/异常时回退系统 `uiMode`），统一替换上述 6 处判定并为 `SquareGlassHooks` 补充 `t.gradNight != night` 缓存失效条件；`BookmallBusinessViews.java` 在 `allHidden` 时将 `ar.paddingTop` 归零并关闭 `clipToPadding`，把状态栏留白移到垂直 `RecyclerView`（`clipToPadding=false`）且在首帧增长时自动下移首项避免与状态栏重叠，同时在 API `< 35` 将状态栏背景置透明（退出 `allHidden` 自动还原）；同步重算 `NativeCoverGlass.tsv`、`SquareGlassHooks.tsv`、`BottomNavigationHooks.tsv`、`BookmallBusinessViews.tsv` 反补丁（原始历史 SHA-256 全部逐字节一致），新增 `tests/HostThemeTest.java`。
  - 验证：`test.ps1`（84/84 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 75 warnings`）与 `--packaged release` 全部通过；产出 `pulp-6.2-146-release.apk`（`24,126,252` 字节，SHA-256 `C2E3393CEDC5AB36B900AA1749BF33A71A6F44DA2AF181908743F5A5130D8A9F`）。
- **修复书城多书堆叠求书帖卡片文字区漏糊（`PostCardGlass.kt`）：**
  - 根因定位：平板浅色实机截图（`live-blur-issue.png` / `crop-mid.png`）中「有没有好看的西幻和橘子」（`NonTouchRecyclerView` + `SimpleBookCover` 叠层卡片）文字区为纯白无模糊。`PostCardGlass.kt` 原先只匹配与卡片等宽的直系封面 `ImageView` 并按 `view.width` 绘制模糊，且 `!single` 路径只接受 `ColorDrawable` 背景，导致叠层卡片直接跳过。
  - 修复实现：`PostCardGlass.kt` 在未命中等宽直系封面时，回退选取 `page` 内面积最大的可见 `SimpleBookCover` 主封面并读取整页底色（如浅紫 `#ECE3FA`）垫底防透角；`Glass.update()` 改为接收整卡宽度 `cardWidth` 并按 `view.width`/`view.height * 0.35f` 铺满整卡文字区；放开 `!single` 的 `currentCard.background != null` 包装；新增 `stackedCoverFits()` 与 `tests/PostCardGlassTest.java` 回归断言。
  - 验证：`test.ps1`（84/84 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 75 warnings`）与 `--packaged release` 全部通过；产出 `pulp-6.2-146-release.apk`（`24,142,638` 字节，SHA-256 `0A9A29BC59A58AA349BEB54602A155C1467DC77FA839C49ABF2E12F45FC5A23D`）。
- **修复多书堆叠推荐卡下滚再滚回后玻璃模糊失效（`PostCardGlass.kt`）：**
  - 根因定位（定向 DEX 核验 `g54/q`、`g54/o` 与 Fresco `GenericDraweeHierarchy`/`FadeDrawable`）：`SimpleBookCover` 经 `l2.e` 异步加载图片，其 `SimpleDraweeView.getDrawable()` 恒为同一 `RootDrawable` 实例，且 `g54/q.g` 底色（`colorDominate`）为高亮度浅色（`HSV S=0.09, V=0.98`）；滑出再滑回时，首帧 `onPreDraw()` 往往在 Fresco 尚未填图或 `FadeDrawable` 淡入期间录制了近白底色，此后 `image === next` 且 `view.isDirty` 已清零，导致 `Glass.update()` 长期命中陈旧缓存（点进详情再返回触发 `RenderNode` 失效重建后模糊才恢复）。
  - 修复实现：`PostCardGlass.kt` 增加按类缓存的 Fresco/Drawable 内容签名（`readDrawableState` 读取 `mActualImageWrapper` 叶子 `Drawable`、`Bitmap.generationId`、`alpha`、`mFadeDrawable` 的 `mTransitionState`/`mAlphas`/`mIsLayerOn` 与 `bounds`/矩阵），抽出 `canReuseCache()` 在淡入中或空边界时不锁定缓存，并在重录后同时调用 `card.invalidate()` 确保背景刷新；`onViewAttachedToWindow` 注册前先移除旧监听防止重复挂载；新增 `tests/PostCardGlassTest.java` 的 6 条 `canReuseCache` 回归断言。
  - 验证：`test.ps1`（84/84 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 75 warnings`）与 `--packaged release` 全部通过；产出 `pulp-6.2-146-release.apk`（`24,142,639` 字节，SHA-256 `B0B9E900486707D2D2BBAE634ECBE8CBC81EA4FF19CF933A5415EC9DFE82A5A6`）。
- **修复暗色模式下推荐榜左右边线被遮挡（`RankEdgeGlass.kt`）：**
  - 根因定位：平板暗色模式截图（`rank-dark-now.png`）与像素/层级实测确认，推荐榜外框顶部 `y=84`、底部 `y=1062` 与 `y=230` 以上的左右 `0.75dp` 描边均正常绘制（`(81,82,87)`），但从 `y=233` 起左右边缘 `42px` 宽的 `fpt`（`left_shadow_slide_page`）/ `hix`（`right_shadow_slide_page`）暗色渐变遮罩（`#1C1C1C` -> 透明）盖住了左右边线。原 `RankEdgeGlass.kt` 仅调用 `NativeCoverGlass.whiteFade()` 识别白色（`r/g/b >= 230`）遮罩，导致暗色遮罩未清除，且 `discover()` 仅记录初态命中的视图。
  - 修复实现：在不修改基线锁定的 `NativeCoverGlass.java` 前提下，于 `RankEdgeGlass.kt` 新增 `neutralFade()`（匹配浅色与暗色低彩度 `spread <= 16` 的不透明到透明渐变遮罩）并改用 `edgeViews` 持续跟踪全部 `rankEdge` 视图，确保切换深浅色后也能即时清除新遮罩；`tests/RankRepair600Test.java` 新增 6 条 `neutralFade` 断言。
  - 验证：`test.ps1`（84/84 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 75 warnings`）与 `--packaged release` 全部通过；产出 `pulp-6.2-146-release.apk`（`24,142,642` 字节，SHA-256 `880293891043D61A34385219C080192908A5BF77DF03E9DDEF768395F2221EB2`）。
- **优化底栏切换卡顿与异常风险（两轮实测优化，零功能裁剪）：**
  - 第 1 轮热路径与重入防护：`RankEdgeGlass.kt` 增加 `NO_ID`/`0` 拦截与资源名缓存；`LegacyTabIcons.kt` 缓存图标/文字引用与 `Drawable.ConstantState` 并跳过未变化时的重复对齐；`BottomNavigationHooks.java` 缓存按钮列表与选中/可见掩码；`ModuleHook.kt` 不再在每次切页重置 `resumedAt` 并延后书城 `scan()`；`GlobalGlassSurfaces.java` 用按 ID 查找替换 `discoverNativeTop` 全树遍历并为 `sampleTopBackdrop` 增设 512 上限去重；`GlassSurfaces.java` 合并 `setCurrentItem` 延迟任务、为 `src.draw(rc)` 加 `ThreadLocal` 重入防护、复用 `RenderEffect`/位置数组并缓存底栏图层与资源名查找、`isDark()` 改走 `selectedTab()` 快路径。
  - 第 2 轮事件驱动重绘与消除 `No package ID ff` 异常风暴：
    - 为剩余 6 处未守卫资源名查询（`SquareGlassHooks.java`、`NativeCoverGlass.java`、`KmpMineSquareGlass.kt`、`RankLayoutFix.java`、`RankDiagnostics.java`、`DramaSearchVisibility.java`）补齐 `NO_ID`/`0` 快退与 `WeakHashMap<Resources, Map<Integer, String>>` 缓存，消除 `AndroidComposeView.dispatchDraw` 等热路径每帧抛 `Resources$NotFoundException` 的开销。
    - `GlobalGlassSurfaces.java` 停止 `tick` 每 `500ms` 无条件 `invalidate()` 全部 `nativeTopLayers`，改为仅在 `panels()` 切换、配置变更或首次发现 `headerTree` 时失效。
    - `GlassSurfaces.java` 将 `bindBarRedraw` 改为事件驱动（仅在滚动监听、切页/过渡窗口、尺寸/位置/主题/Tab 变化或液态动画期间重绘 `GlassBackdropView`，不再每 `32ms` 无条件 `postInvalidateOnAnimation()` 刷新胶囊或调用 `logBarTrack`）；缓存 `visibleTabIndices(bar, measured)` 与 `watchTargetPages` 的 `fragMethodCache`；给 `src.draw(rc)` 补齐精确 `rc.clipRect(...)` 裁剪区。
    - `ModuleHook.kt` 在 `pageShown()` 通知 `glassSurfaces?.markTransition()`，仅在 `debug` 开启时重置 `diagnosed`，并将切页触发的 5,000 节点扫描冷却拉长至 `1200ms`。
    - 同步重算 `GlassSurfaces.tsv`、`GlobalGlassSurfaces.tsv`、`BottomNavigationHooks.tsv`、`SquareGlassHooks.tsv`、`NativeCoverGlass.tsv`、`RankLayoutFix.tsv`、`RankDiagnostics.tsv`、`DramaSearchVisibility.tsv` 反补丁（原始历史 SHA-256 全部逐字节校验一致）。
  - 验证与平板 `HA2J3LSM`（`com.dragon.read 7.5.1.17` 暗色模式，暂无手机接入 ADB）实测对比：
    - 测试与构建：`test.ps1`（84/84 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 77 warnings`）与 `--packaged release` 全部通过；产出 `pulp-6.2-146-release.apk`（`24,159,023` 字节，SHA-256 `36C84E57B9F7D3BE767DE3488C763F7E9CAE29DBE3CAC1B68A420D5797BAA84C`）。
    - 性能对比（`Baseline → 第 1 轮 → 第 2 轮`）：冷启动 `TotalTime` `2736ms → 1891ms`（`-31%`），`All hooks installed` `288ms → 329ms → 164ms`；切回书城 `No package ID ff` 报错 `58 → 68 → 0`（6 连击快切 `0`）；`Mine -> Store` `p95` `150ms → 150ms → 34~57ms`、`p99` `350ms → 250ms → 38~57ms`；6 连击快切 `frames` `241 → 201 → 155`、`p95` `36ms → 129ms → 57ms`、`p99` `133ms → 450ms → 69ms`、`Slow UI` `25 → 34 → 21`、`Missed Vsync` `12 → 20 → 6`；静置书架 5s `frames=0, no_pkg_ff=0`；`r2-initial.png`、`r2-shelf.png`、`r2-mine.png`、`r2-store-scrolled.png`、`r2-store-back.png` 确认悬浮玻璃、实时滚动模糊与暗色榜单左右边线全部正常，LSPosed 日志无异常/崩溃。
- **重绘刷新书城二次确认弹窗 UI（`RefreshConfirm.java`）：**
  - 问题确认：实机截图 `refresh-dialog-before2.png` 显示原弹窗为左对齐文字、硬圆角 `14dp` 按钮与高亮橙红实色主按钮 `#FF5F38` / 不透明深灰取消按钮 `#2C303A`，与悬浮毛玻璃底栏和「书荒广场」卡片风格割裂。
  - 修复实现：在不改变手势触发、宿主 `b(String)` 复位、`450ms` 回放与 `GlobalGlassSurfaces.decorateDialog()` 玻璃装饰逻辑的前提下，改用 `28dp` 圆角居中布局（宽 `min(296dp, 屏幕宽 - 48dp)`），顶部增加 `48dp` 圆形毛玻璃徽章与自绘等角圆头刷新箭头，底部改为一对 `44dp` 全胶囊按钮（`取消` 为半透细描边玻璃胶囊、`确认刷新` 在暗色用银白毛玻璃高对比胶囊、浅色用深炭灰高对比胶囊），调低背景压暗至 `0.26`/`0.20`，并切换至 `HostTheme.isNight(a)` 跟随宿主深浅色；同步将 `tests/GlobalGlassIsolationTest.java` 中针对旧版橙色按钮字节的硬锁改为结构契约校验（保留唯一 `decorateDialog`、`fromGesture`、`isBookmall`、`b(String)` 复位与 `HostTheme` 约束）。
  - 验证：`test.ps1`（84/84 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 77 warnings`）与 `--packaged release` 全部通过；产出 `pulp-6.2-146-release.apk`（`24,159,022` 字节，SHA-256 `CC7B2FA8B9CDD90794361B1E17C302FDD7001E1A0F947BC9B72B816C370FA2EC`）。平板 `HA2J3LSM` 暗色实机验收（`refresh-dialog-after.png`）确认毛玻璃背景、居中圆形图标、胶囊按钮层次与视觉统一性正常，点击「取消」日志记录 `Refresh dialog: cancelled` 且无报错（浅色配色已配齐对比度，未在当前暗色状态单独截图）。
- **补齐点击底栏「书城」重复刷新二次确认（`RefreshConfirm.java`）：**
  - 根因定位（定向 `dexsql` 核验 `7.3.9.32` / `7.4.7.32` / `7.4.9.32` / `7.5.1.17`）：在书城页再次点击底栏「书城」不会经过下拉控件 `SuperSwipeRefreshLayout`，而是由 `MainFragmentActivity` 唯一签名的 `(BottomTabBarItemType, BottomTabBarItemType, View) -> void` 方法（`7.5.1.17` 为 `f2`、`7.4.9.32` 为 `d2`、`7.4.7.32` 为 `T1`、`7.3.9.32` 为 `Z1`）发出 `xm5.d` 事件，由 `StaggeredFeedKmpTabFragment#onBottomStateIconClick` 直接触发刷新（实机截图 `tab-refresh-before.png` → `tab-refresh-after.png` 复现）。
  - 修复实现：`RefreshConfirm.java` 在 `install()` 中按唯一参数签名拦截该方法，仅在总开关与 `refresh_confirm` 开启、且 `target == prev == BookStore`（在书城重复点击）时复用同一毛玻璃确认框并按 `activity` 去重防止与下拉弹窗叠加；确认后通过 `ThreadLocal` 标记放行原方法回放，切页至书城或点击其他标签均直接放行；`tests/GlobalGlassIsolationTest.java` 新增 6 条 `isBookStoreRepeatClick()` 断言。
  - 验证：`test.ps1`（84/84 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 77 warnings`）与 `--packaged release` 全部通过；产出 `pulp-6.2-146-release.apk`（`24,159,022` 字节，SHA-256 `47FF2A32B420A456366C7D1E1951BE4F1A919CD3E5F1C35213ADE91D706764AB8`）。平板 `HA2J3LSM` 实测日志确认 `Refresh dialog hooks: 1 gesture=d->i reset=b(String) tab=1`，重复点底栏「书城」弹出新版确认框（`tab-confirm-dialog.png`），点「取消」记录 `cancelled`，点「确认刷新」记录 `confirmed` 且出现刷新转圈并加载新内容（`tab-confirm-refreshed.png`），从书架切回书城不弹窗（`tab-switch-back-nodialog.png`）。
- **重绘书籍下载全套 UI 并修复手机版书架不显示「批量下载」：**
  - 根因确认（`7.5.1.17` / `7.4.9.32` 布局 XML 核验 + 实机截图）：
    1. 手机版书架布局 `res/h/d4i.xml` 中 `dz2`（`full_genre_filter_entrance`）默认 `GONE`，实际可见的是同级横向 `LinearLayout` `filter_layout`（`id/dmn`，显示「筛选 |」），且 `Barrier` 约束左侧阅读时长栏避让 `filter_layout,full_genre_filter_entrance`；原 `ShelfPanel.kt` 只查 `dz2` 且 `!isShown` 即放弃、首次挂载后即卸监听，导致手机版始终不显示「批量下载」。
    2. 原 `ShelfPanel.kt` 与 `OfflinePanel.kt` 硬编码纯白背景（`Color.WHITE`）、亮绿 `#006653` / `#EDF5F1` 配色、系统默认 `AlertDialog` 与直角弹框，与暗色/浅色毛玻璃风格严重割裂（`shelf-dl-before.png`、`shelf-dialog-before.png`、`reader-toolbar-before.png`、`offline-dialog-before.png`）。
  - 修复实现：
    - 新增 `DownloadUiStyle.kt`：统一提供跟随 `HostTheme.isNight()` 的深浅色毛玻璃色板、圆角细描边卡片（对接 `GlobalGlassSurfaces.decorateDialog()` 实现 `28dp`/`26dp` 实机模糊）、胶囊按钮、圆形 `×` 关闭钮、圆角进度条、单色复选框及毛玻璃提示弹窗 `showNotice()`。
    - `ShelfPanel.kt`：`filterTarget()` 在 `dz2` 隐藏时自动回退至同级可见含「筛选」的横向 `LinearLayout`（并备选 `filter_layout`），插入索引 `0` 以利用宿主 `Barrier` 自动防重叠；提供 `refresh()` 并在 `ModuleHook.kt` 切到书架页时重新检测挂载与深浅色；主弹框与清除确认框全面切换为毛玻璃风格。
    - `OfflinePanel.kt`：阅读器顶部「离线下载」胶囊、离线书籍主弹窗及全部子弹窗（章节目录、导出选项、批量清单、流量确认与导出完成提示）全面切换至 `DownloadUiStyle` 毛玻璃风格，业务与导出逻辑不变。
    - `tests/ShelfQueueTest.java` 新增 6 条 `ShelfPanel.isShelfFilterLabel()` 断言。
  - 验证：`test.ps1`（84/84 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 79 warnings`）与 `--packaged release` 全部通过；产出 `pulp-6.2-146-release.apk`（`24,175,412` 字节，SHA-256 `6D3810F3B37F56786FE0A24DE17D5ECE2D390219B027B625A2028BC7AB268F95`）。平板 `HA2J3LSM` 暗色实机验收通过：`shelf-dialog-after.png`、`reader-toolbar-after2.png`、`offline-dialog-after2.png`、`offline-chapters-after.png` 均显示统一毛玻璃与胶囊样式且日志零报错（无手机连接 ADB，手机 `filter_layout` 分支基于 `res/h/d4i.xml` 布局实证与单测校验，待手机实机确认；浅色模式未单独截图）。
- **修复「仅显示底栏图标」时「赚钱」角标文字覆盖图标（`LegacyTabIcons.kt`、`BottomNavigationHooks.java`）：**
  - 根因定位（定向 `dexsql` + `aapt2` 核验 `7.3.9.32` / `7.4.7.32` / `7.4.9.32` / `7.5.1.17`）：底栏按钮同时包含主文字（`j` / `id/gf5`）、气泡角标文字（`m` / `id/gd9`，由 `(int, String) -> void` 方法 `75117=nz7.t#g`、`74932=px7.t#g`、`74732=dw7.j#h`、`73932=dk7.j#i` 写入「赚钱/开宝箱/签到」并设为 `VISIBLE`）及 KMP/Compose 自定义文字视图（`nz7.l`）；原逻辑仅隐藏主 `labelView`，且快路径未检测额外可见文字。
  - 修复实现：`LegacyTabIcons.kt` 新增 `shouldSuppressBadgeText()`、`suppressBadge()`（按类 Hook 唯一 `(int, String) -> void` 角标写入方法，非空文本改为空串触发宿主内置隐藏分支，并一次性清除既有气泡文案）、`hasVisibleLabel()` 与 `hideAllLabels()` / `restoreHiddenLabels()` 统一隐藏/恢复主文字、角标 `TextView` 与自定义文字视图；`BottomNavigationHooks.java` 在 `iconsOnly` 时补齐 `extraVis` 位掩码并调用 `suppressBadge()`；同步重算 `BottomNavigationHooks.tsv` 反补丁（原始历史 SHA-256 `758980F3...FC707` 逐字节一致），`tests/LegacyTabIconsTest.java` 新增 5 条 `shouldSuppressBadgeText` 断言。
  - 验证：`test.ps1`（84/84 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 80 warnings`）与 `--packaged release` 全部通过；产出 `pulp-6.2-146-release.apk`（`24,191,796` 字节，SHA-256 `EF1E4B719EE203A52105C80C2C3FA303FF9C23B55DE2C7CFB31472F1A5331B11`）。平板 `HA2J3LSM` 浅色实机（4 可见底栏：书城/赚钱/书架/我的）确认 `earn-fix-tablet-check2.png` 中「赚钱」星币图标居中清晰且无文字覆盖，LSPosed 日志零报错（手机尚未连接 ADB 复测全底栏场景）。
- **优化打开全部底栏后的冷启动与首帧热路径耗时：**
  - 根因定位（定向 `dexsql` 核验 4 个国内版 APK + `HA2J3LSM` 抓帧剖析）：
    1. `BottomNavigationHooks.java` 在 `legacyIcons=true` 时无条件 `module.deoptimize(onCreate)`，但 `dexsql` 证实 `7.3.9.32` / `7.4.7.32` / `7.4.9.32` / `7.5.1.17` 中 `MainFragmentActivity.onCreate` 均不直接调用 `r2()`（`75117=y2`、`74932=v2`、`74732=l2`、`73932=r2`），实际调用方仅 `c2`（`j2`/`g2`/`W1`）与广播接收器 `onReceive`。
    2. `LegacyTabIcons.hasVisibleLabel()` 与 `hideAllLabels()` 此前在每帧 `onPreDraw()` 对每个可见底栏按钮递归遍历 5 层子树、重复执行 `Class.name.contains("ComposeView")` 与两把 `synchronized WeakHashMap` 锁；`suppressBadge()` 重复进入全局锁表；`BottomNavigationHooks.isBarDark()` 每帧反射调用 `SkinManager.isNightMode()`。
    3. `GlassSurfaces.bindBarRedraw()` 在液态玻璃模式（`style=2`）下无条件每帧触发 `GlassBackdropView.invalidate()` 重录整块 `dsv` 内容视口；`GlobalGlassSurfaces.night()` 每次调用未缓存方法地反射查找 `SkinManager.isNightMode()`。
  - 修复实现：
    - `LegacyTabIcons.kt`：新增按按钮缓存的 `LabelScanCache` 与 `shouldRescanLabels()`（仅在子节点签名变化或空闲超过 `1000ms` 时重扫，常规帧 `O(1)` 校验已知标签可见性且零递归零锁）；缓存 `COMPOSE_CLASS_CACHE` / `CUSTOM_LABEL_CLASS_CACHE`；`suppressBadge()` 新增 `lastBadgeHookedClass` 与按钮 `BADGE_CLEARED_TAG` 零锁快路径；清理两处 Kotlin 布尔 `===` 警告。
    - `BottomNavigationHooks.java`：移除对 `MainFragmentActivity.onCreate` 的多余 `deoptimize`（仅保留 `c2`）；为 `isBarDark()` 增加 `250ms` 节流复用（`rebuild`/选中项/可见性变化时立即重查）；传入 `buttonView` 启用 `suppressBadge` 零锁标签。
    - `GlassSurfaces.java`：`liquid` 模式下改为仅在脏标记、过渡窗口、滚动、几何/主题/Tab 变化、胶囊动画期间每帧重绘，完全静止时以 `120ms` 节流刷新背景视口。
    - `GlobalGlassSurfaces.java`：`night()` 统一改调已缓存的 `HostTheme.isNight(c)`。
    - 同步重算 `BottomNavigationHooks.tsv`、`GlassSurfaces.tsv`、`GlobalGlassSurfaces.tsv` 反补丁（3 份原始历史 SHA-256 全部逐字节一致），`tests/LegacyTabIconsTest.java` 新增 5 条 `shouldRescanLabels` 断言。
  - 验证与平板 `HA2J3LSM`（`com.dragon.read 7.5.1.17`，浅色，5 底栏可见：书城/短剧/赚钱/书架/我的，`style=3` 经典悬浮）实测对比：
    - 构建与测试：`test.ps1`（84/84 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 80 warnings`）与 `--packaged release` 全部通过；产出 `pulp-6.2-146-release.apk`（`24,191,791` 字节，SHA-256 `3AB36E8F4B636DD9CB99B63F28B065C784E38B89D507EBAFFD04D33B08C7F8ED`）。
    - 冷启动 5 次（`am start -W TotalTime`）：优化前 `2206 / 2179 / 2127 / 2289 / 2130 ms`（均值 `2186ms`，中位 `2179ms`，另有一轮单测 `1455ms`）；优化后（覆盖安装首启预热 `2786ms` 后）`2309 / 2120 / 2205 / 2073 / 1421 ms`（均值 `2026ms`，`-7.3%`，中位 `2120ms`，最低 `1421ms`；宿主自身波动仍存在）。
    - 首启抓帧窗口（`dumpsys gfxinfo framestats`）：优化前 `PID 19138`（`53` 帧）掉帧 `28.30%`、`p50=16ms`、`p90=48ms`、`p95=300ms`、`p99=400ms`；优化后 `PID 5389`（`190` 帧）掉帧 `15.26%`、`p50=11ms`、`p90=27ms`、`p95=36ms`、`p99=300ms`。
    - 实机截图 `after-alltabs-perf.png` 确认 5 个底栏图标居中清晰、「赚钱」无文字覆盖、榜单/书荒广场/卡片玻璃模糊正常，LSPosed 日志无异常/崩溃（液态玻璃 `style=2` 静止节流分支未在当前 `style=3` 平板配置单独抓帧，手机端待装包实测）。
- **修复「短剧」底栏图标颜色相比其他图标偏淡（`LegacyTabIcons.kt`）：**
  - 根因确认（`7.3.9.32` / `7.4.7.32` / `7.4.9.32` / `7.5.1.17` 四个国内版 APK 像素实测一致）：宿主 `v571_light` 未选中图标本身已将透明度烘焙进像素（`#000000`, `maxA=76`），`v571_dark` 未选中为 `#FFFFFF`, `maxA=51`；而「短剧」复用的 `icon_series_mall_unchecked_dark` 为 `#FFFFFF`, `maxA=77`，`icon_series_mall_checked_dark` 为 `#FFFFFF`, `maxA=204`。此前在浅色模式下用 `0xFF9AA0AA` 做 `SRC_IN` 着色相当于把已半透的底图再乘浅灰，导致显色浓度折半（`series-icon-before-bar.png` 实测 `RGB=(164,161,161), diff=53.4`，显著淡于「赚钱」`diff=73.9` 和「书架」`diff=102.6`）。
  - 修复实现：`LegacyTabIcons.kt` 新增 `seriesHostTintColor()` 与缓存的 `seriesHostTintFilter()`，对宿主短剧 WebP（不含 `SilhouetteDrawable` 兜底）在浅色未选中改用 `#000000` `SRC_IN`（精确匹配 `v571_light` 的 `maxA=76` 纯黑）、浅色选中改用 `ColorMatrixColorFilter`（RGB 归零、Alpha `1.25×` 补齐 `204 -> 255`），深色模式维持 `0xA6FFFFFF` / `0xFFFFFFFF`；`tests/LegacyTabIconsTest.java` 新增 4 条 `seriesHostTintColor` 断言（无基线 `.tsv` 改动）。
  - 验证：`test.ps1`（84/84 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 80 warnings`）与 `--packaged release` 全部通过；产出 `pulp-6.2-146-release.apk`（`24,191,788` 字节，SHA-256 `4E18FD182A6FD78A678D95598C5E7F5B656D20ACB2A29E0EF38853E06DB6021A`）。平板 `HA2J3LSM` 浅色实机前后对比：`series-icon-after-bar.png` 中「短剧」实测 `RGB=(115,115,116), diff=96.7`，与「赚钱」`RGB=(113,112,111)` 和「书架」`RGB=(115,115,115)` 基本完全一致；点击「短剧」选中态（`series-icon-checked-bar.png`）渲染正常且 LSPosed 日志零报错（暗色模式已按 `maxA=51`/`204` 数值对齐，本次未在暗色状态单独截图）。
- **彻底修复冷启动「赚钱」闪现及 KMP 灰字覆盖底栏图标问题（`LegacyTabIcons.kt`、`BottomNavigationHooks.java`）：**
  - 根因定位（真机探针 + 定向 `dexsql`/smali 核验 `7.4.9.32` / `7.5.1.17`）：
    1. 冷启动约 3.5 秒时，`com.dragon.read.polaris.widget.g4#a0(8)` 直接调用 `nz7.t#o().setVisibility(0)`（即主标签 `nz7.l` `id/gf5`，`18dp`），并调用 `turn2PureTextStyle()`，因此在下一帧 `DrawGuard.onPreDraw()` 重新隐藏前会短暂覆盖「赚钱」星币图标（此前仅拦截 `y0$e -> y0$b` 气泡命令与 `t#g` 气泡文本，无法拦住主标签 `a0.i`）。
    2. 仅拦截 `nz7.l#setVisibility(int)` 强制 `View.GONE` 会触发两个连锁问题：`findCustomLabelView()` 原有 `visibility != View.GONE` 判断会跳过已隐藏的标签锚点导致图标未注入；同时 `nz7.l.<init>` 在内部标记 `l` 置 `true` 之前就调用了 `setVisibility(0)`，使 Compose 状态 `requestedVisibility` 仍保持 `0`，导致 `nz7.b0` 在图标上方继续绘制「书城/短剧/赚钱/书架/我的」灰字。
  - 修复实现（仅 `iconsOnly == true` 生效，叠放模式不受影响）：`LegacyTabIcons.kt` 在 `installEarlyBadgeHooks()` 中保留 `<pkg>.t`/`.j` 气泡写入拦截与 `<pkg>.a0#d`（`y0$e -> y0$b`）拦截，新增 `turn2PureTextStyle()` 空实现拦截、`<pkg>.l#setVisibility(int)` 强制 `View.GONE`（配纯规则函数 `coercedTabLabelVisibility()`，校验 `getText` 与 `setTextSizeSp` 签名），并直接拦截 `<pkg>.l#getRequestedVisibility*()`（`7.4.9.32` `px7.l` 与 `7.5.1.17` `nz7.l` 同名）返回 `View.GONE`；`findLabelView()` / `findCustomLabelView()` 新增 `allowGone = iconsOnly` 以确保 `GONE` 标签仍可作为图标注入锚点；所有临时 `EarnProbe` 探针已全部移除。`tests/LegacyTabIconsTest.java` 新增 4 条 `shouldSuppressMainbarCommand` 与 4 条 `coercedTabLabelVisibility` 断言。
  - 验证：`test.ps1`（84/84 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 80 warnings`）与 `--packaged release` 全部通过；产出最终包 `pulp-6.2-146-release.apk`（`24,191,792` 字节，SHA-256 `B508A03D88AFD9EEBCF842E65B427BD3D92B6B0E27721D79B8AA0E10F12DC4FD`）。平板 `HA2J3LSM`（`com.dragon.read 7.5.1.17`，浅色，5 底栏可见，`style=3` 经典悬浮）实测覆盖安装后录制 8 秒冷启动视频（`earn-after3.mp4`，`180` 帧 / `25.9fps`，`t=0..6702ms`）：`earn-after3-bar-p1.png`、`earn-after3-bar-p2.png`、`earn-after3-earn-grid.png` 与实时截图 `earn-after3-live.png` 逐帧确认全程无「赚钱」闪现、其余 4 个图标上方均无灰字、5 个官方图标居中清晰；LSPosed 日志 `All hooks installed in 298ms`（主进程）/ `282ms`（子进程），零异常/崩溃（手机未连接 ADB，待装包复测）。
- **修复书城刷新/滑动后部分书籍卡片文字区玻璃模糊失效（`CardGlassHooks.java`）：**
  - 根因定位（真机截图对比 + `CardProbe` 临时探针实测）：
    1. `RecyclerView` 复用 `AndroidComposeView` 容器时（`46` 张采样卡片中 `9/9` 个复用容器均命中），`foundation.h.s` 仍优先通过 `nodeElements` 查到上一张旧书卡的 `BackgroundElement`，导致旧卡被 `root-skip` 而新卡长期处于 `bg=false`（当旧卡已取图而新卡尚未就绪时文字区会直接透出 `#F6F6F6` 页面底色；反之则透出 `#FFFFFF` 白底，如《小狐狸软萌萌》《血族大小姐》《奥特：天蝎座第一道光》）。
    2. `capture()` / `syncSource()` 原先在绘制阶段（`dispatchDraw()` 内）同步调用 `bumpDraw(card)` 写入 Compose `MutableState`，部分异步就绪卡片未能及时失效缓存的 `RenderNode`，且 `invalidateAll()` 未补偿仍未完成绘制的就绪卡片。
  - 修复实现：`CardGlassHooks.java` 新增 `ownerCards` / `ambiguousOwners` / `frameCard` 跟踪单容器活跃卡片（仅在 `drawCover`/`drawText` 内检查单帧多卡歧义，`foundation.h.s` 不污染歧义标记），并通过纯规则函数 `resolveBackgroundCard()` 在容器复用时清除过期 `nodeElements` 并重绑至当前活跃卡片；将 `bumpDraw(card)` 改经主线程 `main.post`（`scheduleBump()`，绘制阶段外并按 `pendingBump` 合并），并在 `invalidateAll()` 中通过 `needsDeferredHeal()` 为 `source` 已就绪但 `textDrawn`/`rootBgSkipped` 仍为 `false` 的卡片补做上限 `2` 次的延迟重绘；所有临时 `CardProbe` 日志已彻底移除（0 残留）。同步重算 `CardGlassHooks.tsv` 反补丁（原始历史 SHA-256 `271FF321...0634` 逐字节一致），`tests/CardGlass616Test.java` 新增 6 条 `needsDeferredHeal` 与 5 条 `resolveBackgroundCard` 断言。
  - 验证：`test.ps1`（84/84 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 80 warnings`）与 `--packaged release` 全部通过；产出最终包 `pulp-6.2-146-release.apk`（`24,191,798` 字节，SHA-256 `94CC06917CB1A4B18379F01AE9F4C4D47D723AC15D62CCC14CC677EE0BB00BB2`）。平板 `HA2J3LSM`（`com.dragon.read 7.5.1.17`，浅色）实测覆盖安装后连续执行冷启 + 4 轮书城确认刷新与下滑（共 `9` 张截图 `cf2-grid.png` / `cf2-r4-down.png`）：像素扫描检出 `flat_blocks=[]`（0 张纯白/纯底灰卡死卡片），视觉确认所有可见书籍、漫剧与书荒广场卡片均正常渲染毛玻璃，5 个底栏图标无文字重叠；LSPosed 日志 `All hooks installed in 191ms`，零异常、零报错、零 `CardProbe` 残留（手机未连接 ADB，待装包复测）。
- **修复推荐流下滑再拉回顶部后列首出现空白间隙（`BookmallGapFix.kt`、`ModuleHook.kt`）：**
  - 根因定位（真机复现截图 `blank-now.png` / `blank-ui.xml` + 定向 `dexsql` 核验 `7.5.1.17`）：
    1. 实机 `blank-now.png` 中推荐榜下方（`y=1084`）第 0 列「书荒广场」整体下移 `+337px`（`top=1421`）、第 1 列「求书」下移 `+226px`（`top=1310`）、第 2 列「奥特」贴顶（`1084`）；`blank-ui.xml` 采集期间 `e_d`（`1421`）与子视图 `f_v`（`1084`）瞬时回弹对齐，静态等待后 `blank-now2.png` 三列恢复 `[1084, 1084, 1084]`。核查模块侧 `BookmallBusinessViews.java`、`GlassSurfaces.java`、`CardGlassHooks.java`、`PostCardGlass.kt`、`RankLayoutFix.java` 与 `BookmallCleanup.java` 均未改写 `ChildRecyclerView id/l0` 的布局、边距或 `translationY`。
    2. 宿主 `com.dragon.read.component.biz.impl.bookmall.holder.staggeredinfinite.g` 在构造器（`g$i`）和 `onBind()`（`v44.i2`）两处均显式调用 `StaggeredGridLayoutManager.setGapStrategy(0)`（`GAP_HANDLING_NONE`），直接短路了 `checkForGaps()`；同时实机日志记录动态 Compose 卡片在滑动中高度会变化（`owner=239006093` 从 `631x1102` 增至 `631x1160`，`+58px`），拉回顶部时各列累计误差不同，任一列先触顶即停止且不再重排消除顶部空白。
  - 修复实现：新增 `BookmallGapFix.kt`（并在 `ModuleHook.kt` 挂载，无基线 `.tsv` 改动），Hook 标准 AndroidX `StaggeredGridLayoutManager#setGapStrategy(int)`，仅在总开关开启、`strategy == 0` 且调用栈归属 `com.dragon.read.component.biz.impl.bookmall.holder.staggeredinfinite.` 时改写为 `2`（`GAP_HANDLING_MOVE_ITEMS_BETWEEN_SPANS`），不影响其他页面列表；新增 `tests/BookmallGapFixTest.java` 覆盖 5 项判定边界。
  - 验证：`test.ps1`（85/85 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 80 warnings`）与 `--packaged release` 全部通过；产出最终包 `pulp-6.2-146-release.apk`（`24,208,173` 字节，SHA-256 `CEB404953862378650C0D96C439A7DDB34B966640CF5B31E7EEC1E33FD610B5E`）。平板 `HA2J3LSM`（`com.dragon.read 7.5.1.17`，浅色）覆盖安装后，日志命中 `Bookmall gap strategy: 0 -> 2 class=com.dragon.read.component.biz.impl.bookmall.holder.staggeredinfinite.g$i caller=com.dragon.read.component.biz.impl.bookmall.holder.staggeredinfinite.g`（`All hooks installed in 159ms` / `212ms`，零异常/报错）；冷启首屏 `fx_top.png` 与 4 轮深滑拉回/切页实测（`fx_r1_top.png`、`gap-verify2/r2_top.png`、`r3_top.png`、`r4_top.png`，见 `gap-verify2/grid_top.png` 与 `grid_down.png`）均测得 `TOPS=[1084, 1084, 1084]`，三列贴齐榜单底边无空白间隙，卡片模糊与底栏 5 图标正常（手机未连接 ADB，待装包复测；如后续仍偶发静态卡顿未触发 `IDLE` 重排，可再复现抓取运行时日志）。
- **「关于」页新增「项目 GitHub」入口并重写 `README.md`：**
  - `Pages.kt`、`SettingsScreen.kt`、`SettingsActivity.kt`：在「关于」顶部卡片（`模块健康自检` 下方）新增「项目 GitHub」条目（副标题 `github.com/mianxyz/fanqie-customizer`），点击通过 `Intent.ACTION_VIEW` 调用系统浏览器打开 `https://github.com/mianxyz/fanqie-customizer`（使用 `toUri()` 并捕获 `ActivityNotFoundException`），不新增任何网络权限。
  - `README.md`：按 `6.2` 正式版重写并精简结构，全部通过 `check.py` 强校验字段与链接核对。
  - `LICENSE`：补齐项目本体 **GNU GPL-3.0** 协议文本（标准 FSF 原文，`35,149` 字节，SHA-256 `3972dc9744f6499f0f9b2dbf76696f2ae7ad8af9b23dde66d6af86c9dfb36986`），并在 `README.md` 声明；保留原有 `LICENSE-APACHE-2.0.txt` 与 `LICENSE-MIT-FANQIEHOOK.txt` 第三方声明不变。
  - 目录整理：将根目录的 `CHANGELOG.md`、`PRIVACY.md`、`THIRD_PARTY_NOTICES.md`、`icon.svg` 移至 `docs/`，将 `LICENSE-APACHE-2.0.txt`、`LICENSE-MIT-FANQIEHOOK.txt` 移至 `docs/licenses/`，同步更新 `README.md`、`docs/THIRD_PARTY_NOTICES.md`、`tests/FanqieAdPositionRulesTest.java`、`tools/check.py`、`tools/check_selftest.py` 与两处源码注释，根目录仅保留构建/Git/入口所需文件（`LICENSE`、`README.md` 等）。
  - 验证：`test.ps1`（85/85 Java + 11/11 Python + `check.py` + `check_selftest.py` 40/40）、`assembleRelease`、`lintRelease`（`0 errors, 80 warnings`）与 `--packaged release` 全部通过；最新包 `pulp-6.2-146-release.apk`（`24,208,172` 字节，SHA-256 `480EE99A5FB1FF30A145A28E7A9B6DD1237300F4F71DE687AA64AAA80B2C81C4`）。

## 6.1-test.60832.r47 · R47 本地测试版，versionCode 145

- 修复国内版 `7.5.1.17` 新版 KMP Compose「我的」页（`KmpFanqieMineFragment`）的三处实机问题：
  - 新增 `KmpMineOrderHooks.java`：拦截 `AdOrderItem#n()V`，按实际渲染标题严格区分 `mine_shop`（「商城」）与 `mine_order`（「我的订单」），通过 `MutableState` 状态拷贝同步控制可见性字段 `h`，令 `KmpFunctionSection` 在隐藏时自动收起空白卡片与红点指示（不改动 `订单管理` 与原有规则映射，不触碰 `NativeUiHooks.tsv` 基线）。
  - 更新 `PostCardGlass.java`：放行嵌套在 Compose `AndroidViewHolder`（`ViewFactoryHolder`，含中间单层 `FrameLayout` 包装）且上层 4 跳内归属 `AndroidComposeView` 的推荐流原生卡片，修复「我的」页图文求书帖（`NonTouchRecyclerView`）、官方活动卡（`StaggeredTagView`）与大封面漫画卡（`InfiniteBigBookCover`）文字区白底无模糊问题。
  - 新增 `KmpMineSquareGlass.java`：按实机抓取的 `7.5.1.17` DSL 节点结构（`100[100[1:img,100[2,2]],100[1:img,100[2,2]],100[1:img,100[2,2]],100:bg[2,1:img]]`），按 `data`/`tool` 隔离每张卡片实例并弱引用缓存 `painter -> slot` 以捕获异步加载完成的封面，为共用 `AndroidComposeView` 内的「书荒广场」卡片补齐三图高斯模糊背景、`8dp` 圆角与 `0.75dp` 细描边，并显式跳过已被 `SquareGlassHooks` 接管的书城独立 `f5y/e5u` 宿主防止重复绘制（API `< 31` 直接早退）。
  - 新增 `tests/KmpMineOrderHooksTest.java`、`tests/KmpMineSquareGlassTest.java`，扩展 `tests/PostCardGlassTest.java`。

## 6.1-test.60832.r46 · R46 本地测试版，versionCode 144

- 参考 `afwfv/FanqieHook`（commit `9f964049ede7e8f10c93f23e2802b9db4502e470`，MIT License）补强去广告逻辑（复用现有 `hide_reader_ads` / `hide_splash_ad` / `hide_banner` 开关，不新增开关、不改默认值）：
  - 新增 `FanqieAdPositionRules.java` 与 `FanqieAdHooks.java`：拦截 `NsAdImpl.checkAdAvailable` 及经 DEX 核验的 `NsAdConfigManagerApi` 实现（`73932=eg3.a`、`74732=tj3.a`、`74932=ck3.a`、`75117=vk3.a`），覆盖 22 个上游被动广告位 + `7.5.1.17` 新核验的 3 个被动位（`intelligence_ad`、`play_end_patch_ad`、`screen_off_ad`），默认拦截未登记被动位，同时完整放行 24 个用户主动激励/金币位；全部热点闸门启用 `deoptimize` 防止 ART 内联漏拦。
  - 补齐 `NsAdImpl` 阅读器/TopView/听书贴片/免广告礼物/关闭动画、`ReaderAdManager.needInterceptFetchAd`、`SeriesPauseAdImpl`、`SeriesBannerAdConfig`、`ExperimentUtil`（按版本核验 `p/q` 与 `s0/y0/z0/E0`）、`NsUtilsDependImpl.canShowScreenAd`、`IActivityScreenAdManager`、`BrandTopViewDisplayStrategy.c`、`enableSeriesFeedTopViewAd` 及 `OpeningScreenADActivity` 视图挂载拦截。
  - 刻意排除 `AttributionManager.hasHitAttribution` 绕过、`AntiDetectHooks`、`RewardHooks`、`VipHooks` 与红果专属视图 Hook；补齐 `LICENSE-MIT-FANQIEHOOK.txt`、`THIRD_PARTY_NOTICES.md` 与 `README.md` MIT 声明，新增 `tests/FanqieAdPositionRulesTest.java`。

## 6.1-test.60832.r45 · R45 本地测试版，versionCode 143

- 新增国内版 `7.5.1.17`（`com.dragon.read` / `versionCode 75117` / 27 DEX / SHA-256 `19081566A2EF5EEC0BB2954BEF24F4823691FD3431F3AC7EA18EDC639CC87A2B`）静态适配：
  - 基于真实 APK DEX 与资源表核验登记全部 `1,408` 条符号校验行（`467` 类 / `580` 方法 / `361` 字段，零冲突、零缺失）与 `46` 项资源映射，保留原有 `9` 份符号表字节指纹不变。
  - 更新 `BookProfile`（`dz2` / `gbw` / `aam` / `wv7.w$a` / `ym6.q0` / `k07.c` / `services.t#h` / `services.t#f`）、`HostSymbols.usesMallCard()`（含 `75117`）与 `Rules.SUPPORTED_VERSION_CODES` / `SUPPORTED_VERSION_NAMES`。
  - 关键改动实证：`IMainActivity -> com.dragon.read.base.x`、`MainFragmentActivity.x2 -> E2`（6 参）、`MainFragmentActivity.r2 -> y2`、`NewBookMallFragment.Jh -> Vi`、`FanqieSearchActivity.A2 -> J2`、`FanqieSearchActivity.r2 -> D2`、`InterceptSelectViewPager.i -> j`、`sd4.h -> cj4.h`、`aq6.g0 -> n37.g0`、`aq6.i1 -> n37.j1`、`dsl.config.j.l -> l.m`（参数重排）、`dsl.tool.f.s -> j.p`、`SnapshotStateKt.mutableStateOf -> t4.j`（紧凑单参返回 `e2`）、`LynxView.a -> c`（`LynxElementCallback`）。
  - 确认 `7.5.1.17` 仍内置全部 `v571`/`series_mall` 官方底栏图标资源。
  - 修复 `7.5.1.17` 实机发现的两处适配问题：
    - `LegacyTabIcons.java`：跳过未挂载在当前按钮下或位于 `ComposeView`/`ViewFactoryHolder` 内的 `0×0` 占位 `ImageView`（`isDescendant` + `isInsideCompose`），兼容自定义绘制标签 `nz7.l`（`getText`/`getTextSizePx`/`setTextSizeSp`/`getTextColor`），并在 `ConstraintLayout` 内居中对齐注入图标与标签。
    - `GlassSurfaces.java`：补充兼容 `7.5.1.17` 新版「我的」页 Fragment 标签 `KmpFanqieMineFragment`，解除其 `ComposeView` 与 `InfiniteFloatingContainer` 底部 `48dp`（`126px`，`y=3074`）预留边距，同步重算 `tests/fixtures/baseline/GlassSurfaces.tsv`（保持原始基线 SHA-256 字节一致）。
  - 平板 `HA2J3LSM` 实机验证（`com.dragon.read 7.5.1.17` + `Pulp R45`）：「书城」「书架」「我的」三页均正常显示、底栏图标居中且隐藏文字生效、三页底部 `y=3180` 均全屏透出真实卡片像素（无白块）；短剧、赚钱、阅读器与下载流程尚未在本轮实机逐页测试。

## 6.1-test.60832.r44 · R44 本地测试版，versionCode 142

- 修复「显示老版本官方图标」与文字同时显示时偏上的问题（`7.4.9.32` 实测图标+文字上距 `14px`、下距 `65px`，偏上 `25.5px`）：`LegacyTabIcons.alignTabContent()` 按按钮实际高度动态垂直居中（图标+文字组合或纯图标模式均精确居中，`1dp` 布局间距）。
- 新增「底栏图标大小」滑块（`glass_bar_icon_size`，`16..32dp`，默认 `22dp`，开启「显示老版本官方图标」即可独立调节，不强制依赖玻璃底栏）；底栏最小高度随图标尺寸平滑扩展（`max(60, size+36)` / 纯图标 `max(52, size+24)`），实时预览同步联动。

## 6.1-test.60832.r43 · R43 本地测试版，versionCode 141

- 修复「经典胶囊」/ 老版官方图标模式（底栏高 `60dp`）下，「书架」「我的」「福利」「短剧」底部残留 `48dp` 白/灰块的问题：`GlassSurfaces.bottomReservation()` 原先只匹配当前 `bar.getHeight()`（`158px`），漏掉了宿主预留的原生 `48dp`（`126px`）`bottomMargin`/`paddingBottom`，现统一匹配 `[min(barH, 48dp) - 8dp, max(barH, 48dp) + 16dp]`。

## 6.1-test.60832.r42 · R42 本地测试版，versionCode 140

- 底部导航栏新增「仅显示底栏图标」（`glass_bar_icons_only`，默认关闭，依赖「显示老版本官方图标」避免空按钮）：
  - 隐藏底栏文字标签（`View.GONE`，保留选中态检测与深色短剧页白字判断），图标放大至 `24dp` 并按容器实际高度自动垂直居中（兼容 `ConstraintLayout` / `FrameLayout` / `LinearLayout`）。
  - 同步支持 `6.0.8.32`（`Legacy60832Hooks.java`）与设置页实时预览（`BarPreview.kt`）。

## 6.1-test.60832.r41 · R41 本地测试版，versionCode 139

- 基于 `7.4.9.32` 实机测试修复「经典胶囊」/ 老版图标模式下内层 `BottomTabBarLayout` 未铺满 `60dp` 外框导致的顶部 `32px` 触控死区与图标偏下问题（`fitTabTrack` / `fitVisibleTabs` 同步拉满高度至 `MATCH_PARENT`）。
- 统一底栏 4 种样式命名：`磨砂悬浮` / `贴底玻璃` / `液态玻璃` / `经典胶囊`（设置页、预览标题、健康自检与文档同步更新）。

## 6.1-test.60832.r40 · R40 本地测试版，versionCode 138

- 底部导航栏新增「显示老版本官方图标」（`glass_bar_legacy_icons`，默认关闭）：
  - 直接从宿主 APK 内置资源按优先级加载官方 `v571` / `series_mall` 图标（零版权图片打包），覆盖书城 / 短剧 / 赚钱 / 书架 / 我的 / 分类，自动跟随明暗模式（含深色短剧页白字检测）与选中/未选中态；缺失时自动回退为同轮廓矢量绘制。
  - 在新版 `BottomTabBarLayout` 按钮内部安全更新或插入图标（不改变 `BottomTabBarLayout` 直接子节点顺序与点击索引），同步禁用重复 Lottie 行并保底 `60dp` 高度避免裁切。
- 底部导航栏样式新增第 4 种形态「经典悬浮」（`glass_bar_style = 3`）：
  - 复刻 6.0.x 老版悬浮胶囊外观：`60dp` 高度、柔和磨砂白底/深炭底（`10dp`/`24dp` 轻模糊）、细白内描边与极淡外轮廓、柔光投影、以及常驻无边框圆润灰底选中胶囊（无需开启滑动切页也会显示），预设栏新增「经典」。
- 模块设置页实时预览（`LiveBarOverlay`）同步支持「经典悬浮」与「显示老版本官方图标」实时组合预览，新增 `tests/LegacyTabIconsTest.java`。

## 6.1-test.60832.r39 · R39 本地发布候选版，versionCode 137

- 切回并最终定版于 64 位（`arm64-v8a`）`番茄免费小说v6.0.8.32.apk`（`versionCode 60832`）专版适配 `Legacy60832Hooks.java`，面向 Root LSPosed 及免 Root FPA（原生支持 `wrapper:xp102`）与 NPatch（Android ≤16）。
- 完整移植 R38 全部实机优化至已核对的 `6.0.8.32` 入口：`pop.e` + `pop.c`（16 个弹窗 ID）、`mine.ui.d`（同时清空 `adapter` 与 `trebleAdapter` 空圆角卡片容器，补齐「浏览历史」映射）、书城 `m`/`n` 搜索栏与 `BookMallDefaultTabData` 频道过滤、`60dp` 原生悬浮底栏玻璃胶囊（零 `androidx` 依赖）、首次大红包（`bigredpacket.a`）与桌面卡片权限（`requestPinAppWidget`）拦截。
- 定位并记录免 Root 框架根因：`NPatch v1.1.0`（及 `dev` 分支至 2026-12-09）在 Android 17 上因 `NoSuchFieldError: android.content.pm.SigningDetails#pastSigningCertificates` 导致过签中断，触发书城「当前版本不安全」；推荐对外发布的免 Root 用户优先使用 **FPA** 框架（原生支持 `libxposed API 102` 且独立 `sign_bypass_binder/mix` 实现）。
- 移除 `Legacy60166Hooks.java` 与 `tests/Legacy60166HooksTest.java`，恢复并升级 `tests/Legacy60832HooksTest.java`。

## 6.1-test.60166.r38 · R38 本地测试版，versionCode 136

- 修复 `6.0.1.66` 实机视觉细节：
  - 悬浮底栏胶囊固定最小高度 `60dp` 并扩大左右内边距，消除图标与文字在扁胶囊内的重叠裁剪。
  - 「我的」页面：`hideContainingStrip` 遍历深度由 6 增至 14，清理「查看赚钱攻略 / 快乐攒钱 / 微信提现」残留条；当底部网格 `adapter` 过滤后为空时隐藏其空圆角卡片容器；明确映射「浏览历史」并记录保留项名称以便排障。

## 6.1-test.60166.r37 · R37 本地测试版，versionCode 135

- 抛弃 `6.0.8.32` 专版，切换为全面适配 64 位（`arm64-v8a`）`番茄免费小说_6.0.1.66.apk`（`versionCode 60166`，12 DEX，0 Compose）的 `Legacy60166Hooks.java`（免 Root NPatch 仅针对该单一版本适配）。
- 全部入口经只读 DEX 核对并与 `6.0.8.32` 逐项纠偏：弹窗分发类为 `com.dragon.read.pop.d` + `PopDefiner$a`（15 个已核实 ID，移除 `6.0.1.66` 不存在的 `ecommerce_coupon_dialog_unblock`），「我的」网格/三栏适配器为 `com.dragon.read.component.biz.impl.mine.ui.e`，书城搜索/频道/小游戏字段为 `j` / `k` / `w`，VIP 容器去掉 `lynxVipArea`。
- 完整覆盖：底部导航隐藏 + 原生悬浮底栏玻璃胶囊（零 `androidx` 编译依赖，反射设置 ConstraintLayout 居中约束）、书城频道过滤（`BookMallDefaultTabData`）、书城顶部搜索栏隐藏、「我的」网格/三栏无空洞过滤及VIP/金币/提现/商城/游戏/创作中心卡片隐藏、首次大红包（`bigredpacket.a`）与桌面卡片权限（`AppWidgetManager#requestPinAppWidget`）拦截、开屏与阅读广告隐藏、本地 VIP 及控件命中上报。
- 移除 `Legacy60832Hooks.java` 与 `Legacy60832HooksTest.java`，新增 `tests/Legacy60166HooksTest.java`。

## 6.1-test.60832.r36 · R36 本地测试版，versionCode 134

- 抛弃纯 32 位（`armeabi-v7a`）的 `6.0.1.32` 专版，切换为专门适配 64 位（`arm64-v8a`）`番茄免费小说v6.0.8.32.apk`（`versionCode 60832`）的 `Legacy60832Hooks.java`（免 Root NPatch 仅针对该单一版本适配）。
- 经只读 DEX 核对捕获关键差异：`6.0.8.32` 弹窗分发类由 `pop.d(PopDefiner$a)` 变更为 `com.dragon.read.pop.e#a(Activity, com.dragon.read.pop.c, ..., b$a, String)`，阻断时同步回调 `b$a.a()` 保持与宿主一致；新增拦截 `ecommerce_coupon_dialog_unblock`、`red_envelope_dialog`、`little_widget_redpacket_top_banner`、`reading_book_red_envelope_bottom_banner`、`benefits_page_coins_guide_tips`（均受对应开关控制，保留隐私/书架/确认弹窗）。
- 移除 `Legacy60132Hooks.java` 与 `tests/Legacy60132HooksTest.java`，新增 `tests/Legacy60832HooksTest.java`。

## 6.1-test.74932.r35 · R35 本地测试版，versionCode 133

- 新增番茄国内版 `6.0.1.32`（`versionCode 60132`）专版适配 `Legacy60132Hooks.java`（全部入口经 `番茄免费小说v6.0.1.32.apk` 只读 DEX 核对，原生 View 架构，零 Compose 依赖）：支持底部导航隐藏（含防全隐藏保护）、开屏广告屏蔽（`NsUtilsDependImpl.canShowScreenAd`）、弹窗/更新/通知引导/惊喜券/直播弹窗/游戏引导精准拦截（`com.dragon.read.pop.d`）、原生横幅与章节前广告隐藏、「我的」商城/游戏卡片隐藏、本地 VIP（`NsVipImpl` / `NsCommonDependImpl`）、状态栏沉浸及控件命中统计。
- 修复免 Root 框架 NPatch 本地内嵌模式三大兼容性缺口：`SettingsApp` 在内嵌无 `XposedService` 时同步写入独立镜像偏好 `pulp_embedded_mirror` 并标记已保存；`ModuleHook` 在远程偏好为空时优先读取 `pulp_embedded_mirror`（不触碰宿主 `settings`，Root LSPosed 快路径完全不变）；`ControlCatalog` 在内嵌模式直接读写本地 `control_catalog`；`SettingsActivity` 禁止内嵌模式误操作宿主桌面图标，并在「模块健康自检」显示运行模式。
- 新增 `tests/Legacy60132HooksTest.java`。

## 6.1-test.74932.r34 · R34 本地测试版，versionCode 132

- 新增未登记老版本（及邻近版本）运行时自动适配引擎 `HostAutoAdapter.java`：对于不在 9 份静态符号表内的任意 `com.dragon.read` / `com.dragon.read.oversea.gp` 版本，按同包名优先与版本距离自动挑选参考表（老版本优先对齐 `73932` 基线），以不初始化类的方式严格校验父类、接口、方法/字段 JVM 描述符、`static` 修饰符和宿主资源存在性，仅启用校验通过的子集并防止反向映射冲突。
- `ModuleHook.java` 在遇到未登记版本时自动接入 `HostAutoAdapter.registerFallback()`，9 份已人工核对版本仍走原静态快路径（0 开销）。
- 设置页版本状态将未登记版本如实显示为「自动适配（运行时校验）」，区分静态核对与运行时自动适配。
- 新增 `tests/HostAutoAdapterTest.java`，覆盖候选排序、静态表跳过、无类初始化校验、类形状/签名/静态修饰符拒绝、资源探测与反向映射防冲突。

## 6.1-test.74932.r33 · R33 本地测试版，versionCode 131

- 修复「查看番茄版本与控件清单」与「模块健康自检」命中控件始终为 0 的根因：此前 `ControlCatalog.record()` 无任何调用且跨进程隔离；现改为宿主进程 `ControlCatalog.reportHit()` 去重批量异步上报至 `SettingsProvider("record_hits")`（严格白名单校验），设置页每次打开弹窗实时读取。
- 按要求精简界面：移除预设功能、移除「恢复本分类默认」、移除「筛选」条、移除搜索框内灰字提示、移除「常见问题与使用帮助」、移除「撤销上次」、移除「紧凑列表显示」。
- 合并「本分类全部开启」与「本分类全部关闭」为单个「本分类全部开关」切换项。

## 6.1-test.74932.r32 · R32 本地测试版，versionCode 130

- 移除仪表盘「快捷操作」卡片，保留精简首页；将「查看改动摘要」「快速预设方案」无缝迁入「关于 → 配置备份」。
- 预设撤销文案精准显示方案名（如 `撤销上次「极简纯享」预设`）。
- 预设方案从 3 套扩充至 5 套，新增「专注听书」「大屏精简」。
- 新增模块本地界面偏好（独立于 `Rules.PREFS`，不影响番茄同步）：「模块界面主题」（跟随系统 / 浅色 / 深色）、「紧凑列表显示」。
- 「功能」页新增：最近搜索记录（最多 6 条 + 清空）、一键「清除筛选」、状态关键词搜索（`已开 / 已关 / 已改 / 默认`）、分类置顶「常用分类」卡片。
- 分类详情页副标题显示 `· 与默认不同 Z 项`，底部新增「置顶到常用分类 / 取消置顶」。
- 「关于」页新增：「复制配置备份（JSON）」（仅写入剪贴板）、「模块健康自检」弹窗与报告复制、「常见问题与使用帮助」弹窗。
- 优化 `GlobalGlassSurfaces.java`：消除搜索框回调与轮廓计算中的剩余临时 `RectF` / `Rect` 分配；记忆化 `SettingsActivity` 标签/分组映射减少重组开销。

## 6.1-test.74932.r31 · R31 本地测试版，versionCode 129

- 优化 `ScrollWorkGate.java`：列表停止滚动时立即移出活跃集合，空闲期跳过遍历检查。
- 优化 `RankEdgeGlass.java`：缓存推荐榜边缘羽化像素值，避免预绘制帧重复读取屏幕密度并取整。
- 清理 2 处无用资源条目（`ic_launcher_background` 与 `app_name`，Lint 警告 52 → 50）。
- 仪表盘「快捷操作」新增「快速预设方案」（清爽阅读 / 极简纯享 / 还原默认定制），复用「先预览变动再确认」弹窗并支持单步无损撤销。
- 「已改动设置摘要」改为按分类分组显示，彻底区分同名项（如书城商城频道与「我的」商城入口）。
- 「功能」页在「已改动」筛选下，分类右侧改为显示 `改 X`（非默认开关与参数数量）。

## 6.1-test.74932.r30 · R30 本地测试版，versionCode 128

- 优化推荐榜原生背景玻璃（`NativeCoverGlass.java`）与发帖卡玻璃（`PostCardGlass.java`）：复用 `RectF`、`Path`、`Rect`、`float[8]` 与渐变着色器，消除每帧重复分配临时对象。
- 清理 `GlassSurfaces.java` 中 5 处已低于 `minSdk 28` 的冗余系统版本判断（Lint 警告 57 → 52）。
- 仪表盘「快捷操作」新增「查看改动摘要」弹窗，列出全部与默认值不同的开关与参数（中文名 + 当前值），支持一键「复制摘要」（仅写入剪贴板，不读取）。
- 「功能」页筛选升级为三段：「全部 / 已开启 / 已改动」，方便快速定位非默认设置。
- 12 个无依赖且无互斥的多开关分类页底部新增「本分类全部开启 / 全部关闭」（均记录单步无损撤销快照，不影响底部导航/书城频道等“至少保留一个”的分类）。

## 6.1-test.74932.r29 · R29 本地测试版，versionCode 127

- 优化全局玻璃面板绘制（`GlobalGlassSurfaces.java`）：复用 `Paint`、`RectF`、`Path`、`radiiBuf`、`LinearGradient` 与坐标数组，完成全部四套玻璃渲染器的绘制零重复分配改造。
- 新增单步撤销快照：执行「关闭全部定制」「恢复本分类默认」或「导入配置备份」前自动留存快照，可在「关于 → 配置备份」一键撤销恢复。
- 「版本与控件清单」弹窗新增「已命中 X / Y 个控件」统计与「复制清单」按钮（仅写入剪贴板，不读取）。

## 6.1-test.74932.r28 · R28 本地测试版，versionCode 126

- 优化广场/三图推荐卡玻璃绘制（`SquareGlassHooks.java`）：每卡复用缓存的 `Paint` / `RectF` / `LinearGradient`，消除滚动期间每卡每帧重复分配临时对象。
- 18 个非底栏功能/主题分类详情页底部新增「恢复本分类默认」（含二次确认），可只重置当前分类而不影响其他设置。
- 导入配置备份预览弹窗改为显示中文设置名，不再只列内部键名；清理 `SettingsActivity.kt` 中 API 35 废弃状态栏对比度调用提示。

## 6.1-test.74932.r27 · R27 本地测试版，versionCode 125

- 优化书城书籍文字区玻璃绘制（`CardGlassHooks.java`）：每张书卡复用缓存的 `Path` / `RectF` / `Paint` / `LinearGradient`，消除滚动期间每张可见书卡每帧重复分配内存的开销。
- 导入配置备份前新增「确认导入」变更预览弹窗，先展示有效项、忽略项与实际将改动的开关/参数明细，确认后才写入并同步。
- 仪表盘新增「快捷操作」卡片：一键打开番茄、直达「功能 · 仅看已开启」、一键导出配置备份。

## 6.1-test.74932.r26 · R26 本地测试版，versionCode 124

- 新增配置一键导出 / 导入备份（关于 → 配置备份，使用系统文件选择器导出 JSON，无需额外权限）；导入时严格校验白名单与数值范围，并原子写入同步。
- 「功能」页新增「全部 / 仅看已开启」筛选芯片，可一眼定位 86 项开关中当前已启用的分类与主题选项。
- 「关于」页顶部卡片直接显示已安装的番茄发行版、版本号及适配状态。
- 优化 `ControlCatalog.record()`：加入内存缓存去重并由阻塞 `commit()` 改为异步 `apply()`，避免宿主线程被诊断记录阻塞落盘。

## 6.1-test.74932.r25 · R25 本地测试版，versionCode 123

- 去除底栏预览区标签、操作按钮与预设芯片点击时的波纹/阴影效果，点按切换更利落。
- 移除「底部导航栏」中与样式选项冲突的「固定使用贴底玻璃」开关；保留底层旧键自动迁移，老用户切换开关或样式时自动平稳转换。

## 6.1-test.74932.r24 · R24 本地测试版，versionCode 122

- 移除底栏预览里的假背景框、「页面」和「明暗」两行切换，直接在顶部按番茄实测尺寸（约 46dp 高、3.5dp 滑块内边距）展示真实底栏。
- 顶部底栏直接对下方滚动的真实设置卡片做实时高斯模糊或液态玻璃折射，去掉多余装饰。
- 清理 `BarPreview.kt` 的冗余非空断言警告。

## 6.1-test.74932.r23 · R23 本地测试版，versionCode 121

- 底栏样式中的「悬浮玻璃」统一改名为「悬浮底栏」。
- 重做底栏预览以对齐番茄实际渲染：悬浮底栏与贴底玻璃改用真实 `RenderEffect` 高斯模糊与宿主一致的透明/描边公式，液态玻璃滑块直接折射预览画面；增高预览视口并加入「书城 / 书架 / 我的 / 彩图流」四套迷你页与「跟随 / 日间 / 夜间」明暗切换。
- 试调模式新增「通透 / 磨砂 / 贴底 / 液态」四组一键预设（只改草稿，点「应用」才保存）。
- 预分配底栏圆角边框与滑块动画的 `Paint`、`RectF`、`Path`，消除拖动与绘制时的每帧重复对象分配。

## 6.1-test.74932.r22 · R22 本地测试版，versionCode 120

- 底栏预览新增三档背景切换（渐变 / 白底书架 / 彩图流），可在设置页直接检查白底书架和彩图下的滑块清晰度。
- 非液态底栏预览新增 A / B / C 三套滑块外观原型（浅蓝灰基线 / 柔和雾白立体 / 冰蓝高对比），供对比挑选；番茄内默认外观保持 R21 浅蓝灰。
- 试调模式「应用」按钮会显示待保存改动项数，未改动时不重复提交。
- 预分配顶栏毛玻璃与兜底绘制对象，减少滚动时的每帧内存分配和模糊重建；补全 Android 10 保存注解与 RTL 边距对齐。
- 扩展 `tools/check.py` 与自检，自动校验 README 数量/版本、隐私代码规则、依赖版本与过期模板引用，并移除失效的旧任务模板。

## 6.1-test.74932.r21 · R21 本地测试版，versionCode 119

- 底栏预览可在整个背景区域横向拖动，松手吸附到入口。预览不改变番茄的实际选中页。
- Android 13 及以上的液态预览与番茄共用玻璃折射算法，滑动时滑块会伸缩，松开回弹。
- 贴底和悬浮滑块加上浅色底和深色轮廓，改善白色书架上选中位置难辨的问题。
- 推荐流新增官方活动卡和大封面漫画卡的文字区玻璃，取色限于同一卡片的封面。
- 补充两种开启通知提醒、配置下发的弹窗标识及带布尔参数的弹窗入口。保留原有开关与系统通知设置。

## 6.1-test.74932.r20 · R20 本地测试版，versionCode 118

- 玻璃底栏新增交互预览和试调，可在保存前比较样式、选中位置、长度与间距。取消或退出试调不写入偏好。
- 试调应用时合并保存改动。底栏互斥开关一起写入，同一次同步共用一份本地设置快照。
- 修复关闭全部定制后滑块仍可能显示旧数值的问题。

## 6.1-test.74932.r19 · R19 本地测试版，versionCode 117

- 「书籍文字区模糊玻璃」现在也覆盖书城带作者栏的图文求书帖。根据当前配图生成文字背景，关闭开关、移出屏幕或回收卡片时移除效果。
- 国内版 7.4.9.32 和谷歌版 7.4.3.32 的书城已在平板上分别测试日间竖屏、日间横屏、夜间竖屏和夜间横屏。国内版直接测到了图文求书帖。谷歌版的推荐流未出现同类帖子，另用原版布局和本地样例测试。

## 6.1-test.74932.r18 · R18 本地测试版，versionCode 116

- 补回国内版 7.4.7.32、7.4.9.32 和谷歌版 7.4.3.32 的日间、夜间封面字段，修复书城书名与简介区域只显示白底的问题。沿用原有开关，保留 Pulp 设置页的纯色背景。
- 在平板上用国内版 7.4.9.32 和谷歌版 7.4.3.32 测试开关、滚动、从书架返回和重启。九个版本的封面字段均已核对，其余七版未在本轮上机。

## 6.1-test.74932.r17 · R17 本地测试版，versionCode 115

- 补上番茄直接向系统桌面请求添加卡片时的权限提示拦截，沿用原卡片开关与保存值。不会授予系统权限。
- 平板上使用临时验证包测试国内版 7.4.9.32 和谷歌版 7.4.3.32，开启后两次请求均未弹窗。

## 6.1-test.74932.r16 · R16 本地测试版，versionCode 114

- 移除模块设置页的毛玻璃效果、三档选择和相关依赖。旧版保存在本地的档位不再读取。
- 主题页保留番茄的全局玻璃、底部导航栏、顶栏与状态栏、推荐榜外观。

## 6.1-test.74932.r15 · R15 本地测试版，versionCode 113

- 模块设置页内不再展示应用图标，保留桌面图标及各功能的操作图标。
- 平板竖屏使用底栏，横屏使用 76dp 窄侧栏，文字位于图标下方。
- 功能页按使用场景分为 5 组。书籍下载、编号搜索和阅读数据移到「书架与书籍」，通知引导、优惠券和更新移到「广告与弹窗」。
- 主题页只保留外观设置。功能页仍可搜索主题里的开关和滑块。

## 6.1-test.74932.r14 · R14 本地测试版，versionCode 112

- 模块设置界面改用 Miuix。手机宽度下使用底栏，平板宽度下使用侧栏。
- 功能页支持搜索，例如输入“催更”可找到手机和平板两处设置。
- 修复深色模式侧栏选中项不明显和返回分类时列表位置偏移的问题。
- 沿用原来的配置和同步方式。番茄内的界面与版本适配逻辑保持原样。

## 6.1-test.74932.r13 · R13 本地测试版，versionCode 111

- 补齐谷歌版 7.3.9.32、7.4.1.33 和 7.4.3.32 的快捷入口列表过滤，处理已勾选隐藏仍出现的预约、点赞、下载和帮助。
- 手机与平板的「隐藏我的催更」都同步隐藏「继续阅读」卡片。手机增加视频创作、兴趣偏好等 8 个独立开关，默认关闭。

## 6.1-test.74932.r12 · R12 本地测试版，versionCode 110

- 手机布局可在「我的」功能入口中同时隐藏「我的催更」和下方的「继续阅读」卡片。平板沿用原有开关。

## 6.1-test.74932.r11 · R11 本地测试版，versionCode 109

- 新增谷歌版 7.4.3.32 的书城、书架、阅读与下载入口适配。
- 「主题与外观 → 应用提示」新增独立的消息通知引导和电商惊喜券开关，默认关闭。保留系统通知权限、登录及授权提示。
- 平板上通过受控调用对比两个谷歌版开关前后的结果。随机惊喜券的出现取决于服务端投放。

## 6.1-test.74932 · R10 本地测试版，versionCode 108

- 新增国内版 7.4.9.32 的启动页、书城频道、搜索、我的页面和阅读工具适配。处理新版 Compose 创建界面状态的参数变化。
- 为六个国内版和两个谷歌版分别匹配书架入口、书籍信息、阅读菜单和章节服务。无法识别的版本保留原版下载入口。
- 国内版 7.4.9.32 在平板完成两本书共 547 章的批量导出，重启后复用 106 章。旧版和谷歌版的实测范围见 README。

## 6.1-test.74732 · 本地测试版，沿用 versionCode 107

- 适配国内 7.4.7.32 的界面，补齐谷歌 7.4.1.33 的书城频道入口。版本与控件清单改为显示本机发行版和适配状态。
- 合并不同版本的重复数据，复用同一版本中已确认的界面方法名，保留按参数类型查找和失败重试。
- 保留 Pulp 6.1 的设置和签名配置。国内 7.4.7.32 的启动页切换新增一个参数，已适配并补上底部标签列表。OPPO OPD2511 上连续 3 次冷启动均按设置进入书架。谷歌版仍待真机验收。

### R9 · 书架后台批量下载

- 国内版 7.4.7.32 在书架筛选旁增加「批量下载」。支持多选、暂停、恢复、切到桌面后继续。番茄进程结束后可重新打开面板，点「继续下载」。
- 优先获取原书封面，EPUB 嵌入正文插图，TXT 保留图片位置提示。校验并复用已完成的章节和插图。

### R8 · 电子书导出与批量下载

- 国内版 7.4.7.32 支持 TXT、EPUB 同时导出，可选文件夹、封面和书首目录。
- 可在阅读页把书加入清单，按顺序下载和导出。切书时等待原生工具栏就绪。TXT 章号单独成行，同一组副本使用相同文件名编号。

### R7 · 阅读页离线下载

- 国内版 7.4.7.32 正文工具栏新增「离线下载」。沿用番茄下载和任务管理，支持进度、缺章范围、目录搜索、可用空间和下载速度估算。
- 后台核对本机章节。下载过程中优先核对新增文件，显示 100% 前复查全部章节。支持从「主题」关闭入口，保留番茄原按钮。

### R6 · 隐藏「我的」里的商城

- 在「我的」功能入口中增加「隐藏商城」，默认关闭。书城的商城频道和「我的订单」仍有各自的开关。
- 国内 7.4.7.32 平板上已确认商城可隐藏和恢复，其他入口自动补位。未登录，独立订单入口只做了模拟数据测试。

### R5 · 精简适配表和重复查询

- 相同的类、方法和字段共用一条记录，保留七个版本各自的名称、签名及校验顺序。七张表导出结果与 R4 逐项一致。
- 对查找成功且结果唯一的公共字段名做缓存。按实际类和当前版本区分，字段和方法独立存放。未命中和有歧义的查找仍可重试。
- 国内 7.4.7.32 平板各五次冷启动，R4 到 R5 的书城等待中位数由 1.8 秒变为 1.6 秒。仅重复查询书籍详情字段等局部操作超过百倍。网络和缓存会影响页面耗时。

### R4 平板复测 · 国内 7.4.7.32

- 修复隐藏「我的订单」时误删「商城」的问题。在共用入口上核对显示名称。平板确认保留商城，未登录状态没有独立订单可供验收。
- 补齐听书、发帖按钮的两种配置读取方法和两个布尔字段。平板上同一本书打开隐藏开关后「听」消失，关闭后恢复。
- 补齐自动更新提示的四个调用位置，平板上对应的四条找不到类的报错消失。未触发真实升级弹窗。
- 恢复原有网络后，从书城加载画面到首批列表出现，三次分别为 1.5、1.3、2.4 秒。旧版同期也未复现 17 秒，尚不能确认已根治。安装包没有添加网络规则或申请新权限。

## 6.1 · versionCode 107

- 开屏去广告保留真实归因状态，在外层 SplashHelper.a(Boolean) 返回 Single.error，复用宿主 NO_AD 通道；前轮实机开屏停留约 0.25–0.36 秒。
- 底栏触摸 Hook 前移至初始化，去除重复绘制准备，margin 仅差量更新；资源 ID/名称按 Resources 缓存，并限制负缓存大小。
- 书卡封面一次 getPixels 批量读取；按 Bitmap 实例与 generationId 记忆占位拒绝，可变 Drawable 使用 180ms 冷却；前轮三次采样为 25/24/24 次。
- 日志使用容量 256 的单 daemon 线程异步派发，非 debug 模式静默逐卡诊断；移除临时 StartupPerf 及纯计时包装。
- 保持 90 键契约、6.0 视觉实现与六 APK 兼容登记；静态与最终实机封板核验记录见本轮报告。历史测量只说明对应热点改善，整体启动与长帧结果沿用前轮记录。

## 6.0 · versionCode 100

- 普通全局玻璃推荐榜保留跨 detach/attach 的 Surface 与 RenderNode，登记面板背景覆写同步守卫；显示列表失效时 attach 当场恢复，滚动不标脏榜单背景。
- 书城折叠频道后的宿主 Header 背景在实测 y=184px 裁切边界前平滑过渡至页面底色，保留搜索与分类液态玻璃。
- 本轮 57 Java 测试类、121 符号检查、11 解析器自检与六 APK 定向静态验证通过；最终 73932 书架短滑 2462 帧/7 掉帧（0.28%）、P99 16ms。证据与未覆盖项见 .verify/600-visual/验收报告.md。

- 推荐榜固定磨砂改为面板缓存 Drawable；复用 detach/attach 状态，背景覆写边界与绘制前即时校验，移除 250ms 节流及独立背景子 View 布局。
- 全局玻璃独立清理推荐榜两侧白色渐变遮罩；新增 glass_rank_edge_feather（默认 false），总 90 键，原 89 键名称/类型/默认值保持。使用水平 Alpha fading edge，未添加白色羽化色块。
- 新增系统选图与恢复默认磨砂，后台最长边 1440px JPEG 压缩、内容 SHA-256 修订；libxposed API102 远端文件优先、SettingsProvider 只读文件后备；宿主前台恢复异步检测，缓存 BitmapShader 居中裁剪与圆角柔雾。示例图热更及清除回退已在 73932 验证。
- hide_widget_prompt 补六版核心卡片创建请求与类入口前置拦截，涵盖已解码的系统 pin 与 Oppo 订阅卡分支；精确方法映射及验证行登记。73932 注册 3、74532 新增入口注册 2；主动触发覆盖范围见验收报告。
- 本轮 56 Java 测试类、121 符号检查、11 解析器自检及六 APK 定向静态验证通过；73932 书架短滑 2536 帧/7 掉帧（0.28%）、P99 19ms。实机证据、最终双包核表与验证限制归档 .verify/600-rank-widget。

- 平板专属入口新增「隐藏我的催更」pad_urge_update（默认关闭），共9项、总89键；原88键名、类型与默认值保持。精确匹配MY_URGE_UPDATE / MyUrge / 我的催更，手机布局保留，复用既有配置同步与模型层过滤。六版快照仅国内74332/74532存在两枚举，其余四版安全跳过。

- 新增隐藏会员中心 mine_vip（默认关闭），原87键类型与默认值保持，总88键；原生VIP与RPC MemberCenter在模型层过滤，保留BOOK_COIN。
- 修复原生Host包装丢失tabletLayout导致平板专属规则始终按手机判断；我的与平板入口接入业务配置热同步。实机及六版验证记录见本轮验收报告。

基于已验收 5.3.72 / 99 的里程碑归档，本次定向修补仍保持 6.0 / 100。

- 液态玻璃整条底栏新增中心同轴按压微膨胀，背景、Tab 与滑块统一 GPU 缩放；复用解析弹簧及按需帧循环。Q 弹度 0/50/100 对应 1.015/1.028/1.042，高低阻尼联动，缩放钳制 0.97..1.06；暂停、取消、失焦与卸载立即复位停帧。父容器裁切仅在样式更新时保存并放行，退出恢复。版本与87键契约冻结。

- 性能专项：总开关门控前移；搜索隐藏按需安装；移除全局 View.draw Hook；全局面板改用精确 ID 可见身份发现，拖动/惯性期间避让非必要扫描与几何调整。
- 自动展开订阅书架标题状态更新与附着事件，正常就绪路径即时 post，成功后同实例幂等。
- 补齐国内 74132/74332/74532 列表转换精确映射与参数规范化，转换前复制过滤；收益卡 getter 使用零参数 View 返回类型精确匹配。
- 49 Java 测试类、87 键契约及六 APK 定向验证通过；实机量化、覆盖限制与最终归档信息见 .verify/600-perf/验收报告.md。

- 底栏槽位与点击按当前可见原生 Tab 身份和实际几何统一处理；隐藏短剧/赚钱后可见入口均分，保留原生索引、400ms 目标锁与 dsv 捕源。
- 清理分隔线时保护按钮与容器；底栏宽度分配脱离标题文案，包含福利/现金/数字徽标入口。手机实机问题的唯一触发点仍待对应手机运行日志确认。
- 新增液态滑块 Q 弹度 glass_bar_bounce（0..100%，默认50），支持实时配置；原86键类型默认不变，总87键。
- 47个Java测试类、121项符号检查、11项解析器自检和六APK登记映射通过。HA2J3LSM完成三样式入口显隐、Q弹度0/100热更新与50恢复、榜单双态滚动及关闭恢复；完整证据与覆盖限制见 .verify/600-bars/验收报告.md。

- 新增「推荐榜多列均分铺满」独立开关（默认关闭），与推荐榜固定磨砂完全解耦；原 85 键类型与默认值保持，总计 86 键。
- 推荐榜均分使用面板状态缓存、布局/新子项事件与幂等宽度写入，移除磨砂预绘制及轮询中的重复布局扫描，关闭时完整恢复原始宽度。

- 汇集液态玻璃底栏、全局分级玻璃与可选液态玻璃、固定磨砂推荐榜。
- 保留阅读器短剧推广的精准请求门与挂件拦截；具体已触发与待验证路径沿用既有验收记录。
- 多版本符号适配覆盖国内 73932 / 74132 / 74332 / 74532 与谷歌 73932 / 74133 六个 Profile；已登记项静态校验及实机覆盖范围见 .verify/572/验收报告.md。
- 保持原 85 个设置键及默认值、73932 原值直通与其余冻结源码；新增独立布尔键后总计 86 键，版本仍为 6.0 / 100。

## 5.3.72 · versionCode 99

- 补齐五个非基线版本 BackgroundElement.update 简单别名；补齐国内74532与谷歌74133榜单父类 getItemCount()I 精确声明。
- 非基线缺少精确登记的可选阅读器页标题调试点静默跳过，主广告请求门及 queued 链保持。
- 保持73932原值直通、85键默认值及冻结逆源码等价；验证证据归档于 .verify/572。

## 5.3.71 · versionCode 98

- 补齐搜索状态工厂、Modifier 桥接、广场 DrawScope、FragmentManager 和夜间判断的精确公开方法映射，公开查找不再对无关候选输出缺失诊断。
- 新增谷歌 7.4.1.33 Profile，按真实 DEX 定义、稳定调用签名和资源表核验；未闭合业务入口单独归档，实机结果见 .verify/571。
- 保持国内 73932 原值直通、85 键默认值和冻结源码等价契约。

## 5.3.69 · versionCode 96

- 新增按宿主包名、版本及真实结构验证的符号映射层；国内 73932 原始符号直通，保留既有 85 个键和默认值。
- 补齐阅读器短剧段落插入、类型卡片请求门和阅读器 singleAdEnabled 推广路径；复用 hide_reader_ads / hide_banner，保留主动短剧和自动续播分支。
- “打开番茄”支持已安装谷歌版回退；两份清单同步双包可见性与交付版本。
- 新增真实 APK DEX/资源校验工具、生成表完整性及严格源码等价测试。完整逐版本覆盖、残余项和设备验收见 `.verify/569/验收报告.md`。

---

## 5.2.0 Pulp · versionCode 24

适配范围从单一 7.3.9.32 扩展到 7.3.9 → 7.4.5 四个正式版，并新增启动开屏广告屏蔽。

### 版本适配

支持版本（均为官方正式版，逐个用真实 APK 类表核对）：

| 版本 | versionCode | 类数 |
|---|---|---|
| 7.3.9.32 | 73932 | 306,128 |
| 7.4.1.32 | 74132 | 317,717 |
| 7.4.3.32 | 74332 | 327,262 |
| 7.4.5.32 | 74532 | 334,909 |

- 版本门改为 `Rules.supported(versionCode, versionName)`，不再硬编码单个版本。
- 核对结果：**非混淆类名跨版本全部存续**（`NewBookMallFragment`、`FanqieMineFragmentV2`、`ReaderAdManager`、`PopProxy`、`NsUtilsDependImpl`）。
- **混淆类名会随版本重排**（如 `be4/e` 在 7.4.5.32 中变为 `be4/a`/`be4/b`），混淆包名本身仍在。当前 30 个 Hook 点中 19 个按可读名定位、11 个按混淆名定位；后者在 7.4.x 上仍需逐个重新映射，属已知剩余工作。

### 启动开屏广告屏蔽（新开关 `hide_splash_ad`）

- 契约校验通过：`hasHitAttribution(): boolean` 在四个版本中**全部存在**。
- 类名：`com.dragon.read.pages.splash.AttributionManager`，与 `SplashActivity` 同在，四个版本均存在。
- hook 后返回 `false`，宿主自行判定「未命中投放」，**连广告请求都不会发出**，因此不会留下等待广告超时的空白。相比拦截 `requestAd` 更干净。
- 覆盖 5 处调用点，其中三条在开屏链路上：`SplashActivity.startCommonSplash`、`SplashFragment.onCreateContent`、`c4.b`。
- 已知失败方式：类名在将来版本消失时，注册会失败并静默跳过，不影响其它功能。

### 澄清一处历史说法

早先记录称「7.4.1.32 起新增开屏广告」，经类表比对**不准确**：`pages.splash` 包自 7.3.9.32 就存在（163 个类），7.4.1.32 起增至 190 个类，**新增的是 38 个内部类**（`SplashActivity$e`、`SplashFragment$a*`、`a4`、`c4`、`l1`、`m3`~`z3` 等），属重构增强而非从零新增。因此本版 hook 对整条版本线生效，不做版本分叉。

---

## 5.1.0 Pulp · versionCode 23

界面整体重做为 Material 3 Expressive，同时补齐免 Root 安装方式与赞赏码保存。**不包含** 5.0.3 的开屏跳过、不在番茄内打开模块设置，也没有任何改写网络响应或伪造服务端权益的代码。

### 界面

- **Compose M3 Expressive 重构**：设置页由旧的 View 布局改为 Compose，保留原有圆角卡片布局与配色方案；分页结构、分组卡片和开关语义与旧版一一对应。
- **悬浮底栏**：可拖拽的药丸形底部导航，带弹簧吸附与轻量过渡；拖拽期间只更新绘制阶段的颜色，父级不再逐帧重组。
- **响应式配置状态**：开关状态改为 `mutableStateMapOf`，写入以同步 `commit()` 成功为前提，界面不会出现「显示已保存但没落盘」。
- **三档玻璃**：标准 / 极致 / 关闭，各自的模糊半径、噪点、描边与底色为固定预设，不做任意插值。
- **暗色无白边**：深色模式下卡片与容器贴合边缘，关闭玻璃时不再有浅色描边残留。
- **页头简化**：仪表盘标题只保留 `Pulp`，移除适配版本号与 API 装饰。
- **双正方形卡片**：总开关与赞赏入口等宽等高，赞赏弹窗使用微信 / 支付宝分段选择。

### 免 Root 配置后备通道（PR #3）

- 新增 `SettingsProvider`（`io.github.mianxyz.fanqiecustomizer.settings`）与 `SettingsResponder`（有序广播 `…REQUEST_SETTINGS`），并注册进两份 AndroidManifest。
- 新增 `EmbeddedPrefs`，只在模块自己的外部目录写 `settings.txt`，作为 provider 与广播都不可用时的最后一层。
- Hook 侧读取顺序固定为：**LSPosed 远程偏好 → provider → 有序广播 → 共享文件**。远程偏好非空时完全不碰后备路径，Root + LSPosed 行为与之前一致。
- `Rules.EXTRA_KEYS` 与 `Rules.allSettingKeys()` 成为键集合的单一事实来源，`PrivacyRules.settingKey` 从中取键；61 个开关全部可经后备通道同步，`glass_level` 仍只留在模块本地。
- 契约测试新增一致性校验：导出的键集合必须与 UI 键集合逐项相等，防止「界面有开关但同步不到」。

### 赞赏

- 替换为真实收款码：微信 `qr_wechat.png`、支付宝 `qr_alipay.png`。
- 新增 **保存收款码到相册**：写入系统公共相册 `Pictures/Pulp`，文件名 `Pulp_WeChat_QR.png` / `Pulp_Alipay_QR.png`，成功后 Toast 给出完整路径。
- 兼容两条真实路径：Android 10+ 用 MediaStore `RELATIVE_PATH` + `IS_PENDING`；Android 9 走 `Pictures/Pulp` 实体目录再登记并触发扫描。写入失败会删除半成品，不在相册留下坏图。

### 构建

- Release 签名改由 `local.properties` 提供（`pulp.storeFile` / `pulp.storePassword` / `pulp.keyAlias` / `pulp.keyPassword`），密钥不进仓库；四项缺失时产出未签名 APK 而不是构建失败。
- `assembleDebug` / `assembleRelease` 之后自动归档到 `D:\FQMK\release`，并写 `build-info.txt`（版本、构建时间、大小、SHA-256）。

### 仍未解决

- 阅读页偶发停留式直播广告、隐藏广告后的正文位移，属动态服务端模板，需要对应页面复测。
- 福利悬浮入口「约 3 秒后出现」的隐藏时机，历史多次反馈未生效。
- 阅读页「当前版本不安全」提示的根因仍未证实；本版本不涉及任何响应或校验改写。

---

## 5.0.5 · versionCode 22

- 包名迁移到 `io.github.mianxyz.fanqiecustomizer`，旧包 `io.github.local.fanqiecustomizer` 不能覆盖安装，配置也不自动迁移。
- 基于 5.0.2 功能并重放 5.0.4 的底栏防闪烁修复，未新增业务 Hook。
- 13 组规则测试、构建、签名、元数据与静态隐私检查通过；真机框架加载与首次绘制未在发布记录中证明。
- 发布到个人仓库与 LSPosed Modules Repo（`22-5.0.5`）。

## 5.0.4 · versionCode 21

- 在原生底部导航的创建、添加、切换与绘制前置位隐藏，抑制隐藏入口在启动时的闪现。
- 隐藏任一入口时切到静态图标支路。

## 5.0.3

- 曾开发「跳过应用开屏」。
- 实测无效后**由用户明确放弃**，5.0.4 起不再继承相关 Hook 与开关。

## 5.0.2

- 发帖快捷入口改为创建前隐藏。
- 桌面图标支持隐藏 / 恢复。
- 移除阅读页码显示功能（书籍内部编号工具保留）。

## 5.1.0 之前的功能基线（5.0.2 沿用）

- 底部导航：书城 / 短剧 / 赚钱 / 书架 / 我的，可逐项隐藏并指定默认启动页。
- 书城顶部 11 个频道可逐项隐藏。
- 福利悬浮图、金币福利、应用游戏、常玩游戏入口隐藏。
- 书架自动「展开全部」。
- 阅读页：横幅与占位、广告组件、直播推广、章末免广告入口、快捷听书、章末小游戏。
- 「我的」九项与平板八项入口隐藏。
- 书籍内部编号显示、搜索、复制、直达；尝试跳过本地下架检查（服务端仍可拒绝）。
- 关闭更新弹窗；本地 VIP 判断（不提供服务端会员）。
- 诊断：固定配置名与命中计数，不采集账号、书名、请求地址或响应正文。

## 5.0.1 · versionCode 18

- 隐藏首页短剧自动续播浮窗，保留用户手动发起的后台播放。
- 取消普通版「在番茄内打开模块设置」。

## 5.0

- 版本号切换到 5.x。
- 补「我的公益」为第 8 个平板入口。

## 0.4.11

- 普通版移除番茄内打开模块设置的面板、桥与回执，设置统一从桌面启动。
- 新增 7 项平板隐藏菜单。

## 0.4.10

- 应用内默认底栏跳转与 URI 路径修正。
- 设置同步保护。

## 0.4.5 – 0.4.9

- 多个版本与问题修订，逐版本细节见各自源码树内的版本说明。

## 0.4.3

- 阅读横幅处理补充 reserved height 与翻页重排，缓解广告消失后正文被顶起。
- 日志帮助文案去掉本地路径，改为通用指引。

## 0.4.2

- 阅读横幅不再只隐藏 View：同时处理占位高度、翻页重排与动画偏移。

## 0.4.0

- 完善「展开全部」、书籍编号 / 编号直达。
- 尝试跳过本地下架检查。
- 扩充设置项。

## 0.3.0

- 新增福利悬浮入口、发帖快捷按钮、11 频道过滤、章末视频免广告入口、快捷听书。
- 新增收益卡片、「我的」九项、常玩游戏。
- 新增阅读计数原始字段展示与隐藏设置诊断。
- 明确「免广告送爱发电礼物」未实现。

## 0.2.0

- 用户确认可正常使用的早期版本，后续功能在此基础上叠加。

## 0.1.0

- 初始模块。
