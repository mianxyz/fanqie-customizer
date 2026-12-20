# 版本校验

在项目根目录运行 `python -B tools/compat/validator.py --help` 查看单个 APK 的检查参数。`test.ps1` 包含读取器自检和九份兼容表的完整性检查。

`map-*.py` 用于复现早期五版的离线分析，依赖未随仓库提供的本地证据。输出不包含后续手工核对的改动，不能直接覆盖 `HostSymbolData.java`。

APK 中存在对应定义，只能说明名称和类型匹配。是否执行、界面效果和切换恢复需要真机确认。


### 平板上的阅读接口检查

本地运行 `test.ps1` 会编译 `ReaderApiCheck.java` 和 `MineApiCheck.java`。平板检查还需将检查类和模块 Java 类一起用 d8 转成 DEX。

用 `app_process` 启动 `io.github.mianxyz.fanqiecustomizer.ReaderApiCheck` 时，按顺序传入三个参数，分别是包名、版本号（数字 versionCode）和只读 APK 路径。

检查器核对 37 个阅读成员和 Compose 状态方法。安装包签名、包名和版本号需要另行核对。下载、续传、授权和实际显示仍需在对应应用内验证。
