"""Run deliberate release mistakes in an isolated copy. No real key files are copied."""
from pathlib import Path
import shutil
import tempfile

from check import ROOT, SPEC, check

APP = 'app/src/main/AndroidManifest.xml'
META = 'resources/META-INF/xposed/'
GRADLE = 'app/build.gradle.kts'
CASES = [
    (APP, 'android.permission.WRITE_EXTERNAL_STORAGE', 'android.permission.INTERNET', 'compose permissions'),
    (APP, 'maxSdkVersion="28"', 'maxSdkVersion="33"', 'compose permissions'),
    (APP, 'allowBackup="false"', 'allowBackup="true"', 'compose backup'),
    (APP, 'com.dragon.read.oversea.gp', 'org.example', 'compose queries'),
    (APP, '.LauncherAlias', '.ExtraActivity', 'compose exported components'),
    (APP, '.REQUEST_SETTINGS', '.REQUEST_OTHER', 'compose settings action'),
    (APP, '.settings"', '.other"', 'compose provider authority'),
    (APP, 'targetActivity=".SettingsActivity"', 'targetActivity=".Other"', 'compose launcher'),
    (APP, '</queries>', '</queries><queries><package android:name="test"/></queries>', 'compose queries'),
    (APP, '</application>', '<service android:name=".Extra"/></application>', 'compose implicit export'),
    (APP, '</manifest>', '<permission android:name="test"/></manifest>', 'compose custom permissions'),
    (GRADLE, 'versionCode = ', 'versionCode = 9', 'README version'),
    (GRADLE, 'minSdk = 28', 'minSdk = 29', 'build metadata minSdk'),
    (GRADLE, 'compileOnly(files(', 'implementation(files(', 'framework API scope'),
    (GRADLE, 'service-102.0.0.jar', 'missing.jar', 'packaged service'),
    ('README.md', ' · versionCode ', ' · versionCode 0', 'README version'),
    ('README.md', '| compileSdk | ', '| compileSdk | 0', 'README compileSdk'),
    ('README.md', '| Compose BOM | ', '| Compose BOM | 0', 'README Compose BOM'),
    ('build.gradle.kts', 'com.android.application") version "', 'com.android.application") version "0',
     'README Android Gradle Plugin'),
    ('build.gradle.kts', 'kotlin.plugin.compose") version "', 'kotlin.plugin.compose") version "0', 'README Kotlin'),
    ('gradle/wrapper/gradle-wrapper.properties', '/gradle-9.', '/gradle-8.', 'README Gradle'),
    ('README.md', '功能 → 广告与弹窗 → 弹窗与通知', '主题与外观 → 应用提示', 'README route catPrompts'),
    ('README.md', '功能 → 我的与账户 → 「我的」功能入口', '功能 → 个人与扩展 → 我的', 'README route catMine'),
    ('README.md', '功能 → 书架与书籍 → 书架与下载', '主题 → 书籍下载与编号', 'README route catShelf'),
    (SPEC, 'title = "平板专属入口"', 'title = "新入口"', 'README route catTablet'),
    (SPEC, 'catShelf, catBookId, catBookData', 'catShelf, catBookId', 'README category count'),
    ('libs/SHA256SUMS.txt', 'api-102.0.0.jar', 'service-102.0.0.jar', 'library inventory'),
    (META+'scope.list', 'com.dragon.read.oversea.gp', 'org.example', 'module scope'),
    (META+'java_init.list', 'ModuleHook', 'Missing', 'module entry'),
    (META+'module.prop', 'minApiVersion=102', 'minApiVersion=101', 'module API'),
    ('libs/api-102.0.0.jar', b'PK', b'xx', 'api-102.0.0.jar'),
    ('README.md', '132 项独立可调设置', '999 项独立可调设置', 'README settings total'),
    ('README.md', '全部 **132 项设置**均通过白名单校验同步', '全部 **999 项设置**均通过白名单校验同步', 'README sync count'),
    ('README.md', '「功能」和「主题」中的 89 个开关', '「功能」和「主题」中的 99 个开关', 'README customization count'),
    ('README.md', 'Android 9 及以上', 'Android 12 及以上', 'README Android minSdk'),
    ('README.md', '`7.4.9.32`', '`7.9.9.99`', 'README host CN 7.4.9.32'),
    ('src/io/github/mianxyz/fanqiecustomizer/SettingsApp.kt', 'fun status(): String = status', 'fun status(): String { java.net.URL("https://x").openConnection(); return status }', 'privacy code rule src/io/github/mianxyz/fanqiecustomizer/SettingsApp.kt'),
    ('docs/THIRD_PARTY_NOTICES.md', 'io.github.libxposed:api:102.0.0', 'io.github.libxposed:api:99.0.0', 'notices libxposed api'),
    ('tools/compat/README.md', '核对 37 个阅读成员', '核对 12 个阅读成员', 'compat README member count'),
]


def exercise(target):
    if check(target):
        raise AssertionError(check(target))
    detected = []
    for name, old, new, expected in CASES:
        file = target/name
        data = file.read_bytes()
        if isinstance(old, str):
            old, new = old.encode(), new.encode()
        if old not in data:
            raise AssertionError(f'mutation no longer applicable in {name}')
        try:
            file.write_bytes(data.replace(old, new, 1))
            errors = check(target)
            if expected not in errors:
                raise AssertionError((expected, errors))
            detected.append(expected)
        finally:
            file.write_bytes(data)
    # Verify stale skills/* doc ref detection independently.
    stale_doc = target / 'work/fake/scope.md'
    stale_doc.parent.mkdir(parents=True, exist_ok=True)
    stale_doc.write_text('see skills/ops/missing.md\n', encoding='utf-8')
    try:
        errors = check(target)
        want = 'stale doc ref work/fake/scope.md -> skills/ops/missing.md'
        if want not in errors:
            raise AssertionError((want, errors))
        detected.append(want)
    finally:
        shutil.rmtree(target / 'work')
    return detected


def prepare(folder):
    inputs = {case[0] for case in CASES}
    inputs.update([
        'libs/SHA256SUMS.txt', 'libs/service-102.0.0.jar', 'libs/interface-102.0.0.jar',
        'src/io/github/mianxyz/fanqiecustomizer/Rules.kt',
        'src/io/github/mianxyz/fanqiecustomizer/HostSymbolData.java',
        'src/io/github/mianxyz/fanqiecustomizer/SettingsApp.kt',
        'tools/compat/ReaderApiCheck.java',
    ])
    for name in inputs:
        path = folder/name
        path.parent.mkdir(exist_ok=True, parents=True)
        shutil.copyfile(ROOT/name, path)
    # Copy Kotlin UI/settings files so privacy checks run in the isolated copy.
    kt_dir = ROOT / 'app/src/main/kotlin'
    for kt in kt_dir.rglob('*.kt'):
        dest = folder / kt.relative_to(ROOT)
        dest.parent.mkdir(exist_ok=True, parents=True)
        shutil.copyfile(kt, dest)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as tmp:
        prepare(Path(tmp))
        print('Deliberate errors detected:', len(exercise(Path(tmp))))
