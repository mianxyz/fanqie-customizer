"""Fast release checks. Run from any directory with Python 3.10+."""
import argparse
import hashlib
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
ANDROID = '{http://schemas.android.com/apk/res/android}'
PACKAGE = 'io.github.mianxyz.fanqiecustomizer'
SCOPE = ['com.dragon.read', 'com.dragon.read.oversea.gp']
SPEC = 'app/src/main/kotlin/io/github/mianxyz/fanqiecustomizer/ui/settings/Spec.kt'
STORAGE = ('android.permission.WRITE_EXTERNAL_STORAGE', '28')
RECEIVER_PERMISSION = PACKAGE + '.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
PROFILE_RECEIVER = 'androidx.profileinstaller.ProfileInstallReceiver'


def check_manifest(manifest, name, expect):
    packaged = name in ('debug', 'release')
    perms = [STORAGE]
    exports = {
        ('activity', '.SettingsActivity'), ('activity-alias', '.LauncherAlias'),
        ('provider', '.SettingsProvider'), ('receiver', '.SettingsResponder'),
        ('provider', 'io.github.libxposed.service.XposedProvider'),
    }
    app = manifest.find('application')
    if app is None:
        expect(False, name + ' application')
        return
    def attr(element, key):
        return element.get(ANDROID + key)

    if packaged:
        perms.append((RECEIVER_PERMISSION, None))
        exports.add(('receiver', PROFILE_RECEIVER))
        if name == 'debug':
            exports.add(('activity', 'androidx.compose.ui.tooling.PreviewActivity'))
        expect(manifest.get('package') == PACKAGE, name + ' package')
        expect(name == 'debug' or attr(app, 'debuggable') in (None, 'false'), name + ' debuggable')
    definitions = [(attr(e, 'name'), attr(e, 'protectionLevel')) for e in manifest.findall('permission')]
    expect(definitions == ([(RECEIVER_PERMISSION, 'signature')] if packaged else []),
           name + ' custom permissions')
    declared = [(attr(e, 'name'), attr(e, 'maxSdkVersion'))
                for e in manifest if e.tag.startswith('uses-permission')]
    expect(declared == perms, name + ' permissions')
    expect(attr(app, 'allowBackup') == 'false', name + ' backup')
    expect(attr(app, 'usesCleartextTraffic') != 'true', name + ' cleartext traffic')
    expect(attr(app, 'requestLegacyExternalStorage') != 'true', name + ' legacy external storage')
    if name == 'release':
        expect(attr(app, 'testOnly') != 'true', name + ' testOnly')
    queries = manifest.findall('queries')
    expect(len(queries) == 1 and [(e.tag, attr(e, 'name')) for e in queries[0]] ==
           [('package', pkg) for pkg in SCOPE], name + ' queries')
    actual = []
    for element in app:
        if element.tag not in ('activity', 'activity-alias', 'provider', 'receiver', 'service'):
            continue
        exported = attr(element, 'exported')
        expect(exported in ('true', 'false'), name + ' implicit export')
        if exported != 'true':
            continue
        component = (attr(element, 'name') or '').removeprefix(PACKAGE)
        actual.append((element.tag, component))
        if component == PROFILE_RECEIVER:
            expect(attr(element, 'permission') == 'android.permission.DUMP', name + ' profiler access')
        if element.tag == 'provider':
            suffix = '.settings' if component == '.SettingsProvider' else '.XposedService'
            expect(attr(element, 'authorities') == PACKAGE + suffix, name + ' provider authority')
        if component == '.LauncherAlias':
            expect(attr(element, 'targetActivity') in ('.SettingsActivity', PACKAGE+'.SettingsActivity'),
                   name + ' launcher')
        if component == '.SettingsResponder':
            actions = [attr(e, 'name') for e in element.findall('intent-filter/action')]
            expect(actions == [PACKAGE+'.REQUEST_SETTINGS'], name + ' settings action')
    expect(len(actual) == len(exports) and set(actual) == exports, name + ' exported components')


def gradle_value(gradle, key):
    found = re.findall(r'^\s*' + key + r'\s*=\s*"?([\w.-]+)"?\s*$', gradle, re.M)
    return found[0] if len(found) == 1 else None


def check_readme(read, gradle, expect):
    doc = read('README.md')
    version = gradle_value(gradle, 'versionName')
    code = gradle_value(gradle, 'versionCode')
    expect(bool(version and code) and f'Pulp {version} · versionCode {code} ·' in doc, 'README version')
    versions = re.findall(r'^ *compileSdk *= *(\d+)', gradle, re.M)
    expect(len(versions) == 1 and versions == re.findall(r'^\| compileSdk \| (\d+) \|', doc, re.M),
           'README compileSdk')
    plugins = read('build.gradle.kts')
    for label, plugin in [('Android Gradle Plugin', 'com.android.application'),
                          ('Kotlin', 'org.jetbrains.kotlin.plugin.compose')]:
        found = re.findall(r'id\("' + re.escape(plugin) + r'"\) version "([^"]+)"', plugins)
        expect(len(found) == 1 and f'| {label} | {found[0]} |' in doc, 'README ' + label)
    dist = read('gradle/wrapper/gradle-wrapper.properties')
    wrapper = re.findall(r'distributionUrl=.*?/gradle-([\d.]+)-(?:all|bin)\.zip', dist)
    expect(len(wrapper) == 1 and f'| Gradle | {wrapper[0]} |' in doc, 'README Gradle')
    for group, pattern in [('Compose BOM', r'compose-bom:([\d.]+)'),
                           ('miuix-ui、miuix-preference', r'val miuixVersion = "([^"]+)"')]:
        found = re.findall(pattern, gradle)
        expect(len(found) == 1 and f'| {group} | {found[0]} |' in doc, 'README ' + group)
    spec = read(SPEC)
    titles = dict(re.findall(r'private val (\w+) = CategorySpec\(\s*id = "[^"]+",\s*title = "([^"]+)"', spec))
    groups = re.findall(r'CardSpec\("([^"]+)", listOf\(([^)]+)\)', spec.partition('val themeCards:')[0])
    paths = {key.strip(): f'功能 → {group} → {titles.get(key.strip())}'
             for group, keys in groups for key in keys.split(',')}
    expect(bool(groups) and f'共 {len(paths)} 个分类' in doc, 'README category count')
    # Match each route to its own instructions, not an unrelated occurrence elsewhere.
    for key, label in [('catPrompts', '伪装已开启消息通知'), ('catPrompts', '隐藏电商惊喜券弹窗'),
                       ('catPrompts', '伪装已开启创建卡片权限'), ('catShelf', '关闭「书籍下载」'),
                       ('catMine', '隐藏我的催更'), ('catTablet', '隐藏我的催更')]:
        lines = [line for line in doc.splitlines() if label in line]
        expect(key in paths and bool(lines) and all(paths[key] in line for line in lines),
               'README route ' + key)


def check_prose_invariants(read, root, expect):
    """Enforce factual claims from README/PRIVACY/notices/compat docs against code."""
    doc = read('README.md')
    spec = read(SPEC)
    rules = read('src/io/github/mianxyz/fanqiecustomizer/Rules.kt')
    symbol_data = read('src/io/github/mianxyz/fanqiecustomizer/HostSymbolData.java')

    # 1. Exact settings counts (README claims vs Spec.kt + Rules.kt).
    groups = re.findall(r'CardSpec\("([^"]+)", listOf\(([^)]+)\)', spec.partition('val themeCards:')[0])
    theme_groups = re.findall(r'CardSpec\("([^"]+)", listOf\(([^)]+)\)', spec.partition('val themeCards:')[2].partition('fun category(')[0])
    cat_blocks = dict(re.findall(
        r'private val (\w+) = CategorySpec\((.*?)\n    \)', spec, re.S))
    def must_group(pattern, text, label):
        m = re.search(pattern, text)
        if not m:
            expect(False, label)
            return ''
        return m.group(1)

    def count_cat_toggles(block):
        if 'toggles = tabs' in block:
            return len(re.findall(r'"[a-z0-9_]+"', must_group(r'TAB_KEYS\s*=\s*arrayOf\(([^)]+)\)', rules, 'Rules.TAB_KEYS')))
        if 'toggles = channels' in block:
            return len(re.findall(r'"[a-z0-9_]+"', must_group(r'CHANNEL_KEYS\s*=\s*arrayOf\(([^)]+)\)', rules, 'Rules.CHANNEL_KEYS')))
        if 'toggles = mineEntries' in block:
            return len(re.findall(r'"[a-z0-9_]+"', must_group(r'MINE_KEYS\s*=\s*arrayOf\(([^)]+)\)', rules, 'Rules.MINE_KEYS')))
        if 'toggles = tabletEntries' in block:
            return len(re.findall(r'"pad_[a-z0-9_]+"', spec.partition('object TabletEntry')[2]))
        return len(re.findall(r'ToggleSpec\(', block))
    custom_count = sum(
        count_cat_toggles(cat_blocks.get(k.strip(), ''))
        for _, keys in (groups + theme_groups)
        for k in keys.split(',')
    )
    int_keys = re.findall(r'"([a-z0-9_]+)"', must_group(r'INT_KEYS\s*=\s*arrayOf\(([^)]+)\)', rules, 'Rules.INT_KEYS'))
    startup_keys = re.findall(r'"(start_[a-z]+)"', must_group(r'object StartupEntry\s*\{([^}]+)\}', spec, 'StartupEntry'))
    log_keys = len(re.findall(r'ToggleSpec\(', spec.partition('val about =')[2].partition('val pages =')[0]))
    bool_count = custom_count + 1 + len(startup_keys) + log_keys  # +1 master enabled toggle
    total_count = bool_count + len(int_keys)
    expect(f'共提供 **{total_count} 项独立可调设置**（{bool_count} 个布尔开关 + {len(int_keys)} 个整型参数）' in doc,
           'README settings total')
    expect(f'全部 **{total_count} 项设置**均通过白名单校验同步' in doc, 'README sync count')
    expect(f'「功能」和「主题」中的 {custom_count} 个开关' in doc, 'README customization count')
    expect(f'另有总开关、{len(startup_keys)} 个启动页选项、{log_keys} 个日志开关和 {len(int_keys)} 个整数参数，共 {total_count} 项' in doc,
           'README dashboard breakdown')

    # 2. Supported host versions (README vs HostSymbolData.java + Rules.java).
    pkg_m = re.search(r'PACKAGES\s*=\s*\{([^}]+)\}', symbol_data)
    code_m = re.search(r'CODES\s*=\s*\{([^}]+)\}', symbol_data)
    if pkg_m and code_m:
        pkgs = [p.strip() for p in pkg_m.group(1).split(',')]
        codes = [c.strip() for c in code_m.group(1).split(',')]
        def fmt_ver(c):
            return f'{c[0]}.{c[1]}.{c[2]}.{c[3:]}'
        cn_vers = sorted(fmt_ver(c) for p, c in zip(pkgs, codes) if p == 'CN')
        gp_vers = sorted(fmt_ver(c) for p, c in zip(pkgs, codes) if p == 'GP')
        compat_line = next((l for l in doc.splitlines() if l.startswith('| 适配版本 |')), '')
        for v in cn_vers:
            expect(f'`{v}`' in compat_line, f'README host CN {v}')
        for v in gp_vers:
            expect(f'`{v}`' in compat_line, f'README host GP {v}')
    else:
        expect(False, 'HostSymbolData profile table')

    # 3. Minimum Android version (README vs app/build.gradle.kts minSdk=28).
    expect('Android 9 及以上' in doc, 'README Android minSdk')

    # 4. PRIVACY.md promises & permanent security invariants on module-owned code.
    own_files = sorted((root / 'app/src/main/kotlin').rglob('*.kt'))
    for rel_src in (
        'src/io/github/mianxyz/fanqiecustomizer/SettingsApp.kt',
        'src/io/github/mianxyz/fanqiecustomizer/SettingsProvider.kt',
        'src/io/github/mianxyz/fanqiecustomizer/SettingsResponder.kt',
        'src/io/github/mianxyz/fanqiecustomizer/EmbeddedPrefs.kt',
        'src/io/github/mianxyz/fanqiecustomizer/ControlCatalog.kt',
        'src/io/github/mianxyz/fanqiecustomizer/RankImageStore.kt',
        'src/io/github/mianxyz/fanqiecustomizer/SettingsBackup.kt',
        'src/io/github/mianxyz/fanqiecustomizer/LauncherVisibility.kt',
    ):
        p = root / rel_src
        if p.is_file():
            own_files.append(p)
    forbidden_privacy = re.compile(
        r'\b(?:java\.net\.URL|HttpURLConnection|URLConnection|OkHttpClient|Socket|ServerSocket|WebView|ProcessBuilder)\s*[.(]'
        r'|\bRuntime\.getRuntime\(\)\.exec\s*\('
        r'|\bMODE_WORLD_(?:READABLE|WRITEABLE)\b'
        r'|\.openConnection\s*\('
        r'|\.printStackTrace\s*\('
        r'|\.getPrimaryClip\s*\('
        r'|\bLog\.[vdiwe]\([^)]*\.getMessage\s*\('
        r'|\bapplication\s+as\s+SettingsApp\b'
    )
    for path in own_files:
        text = path.read_text(encoding='utf-8')
        rel = path.relative_to(root).as_posix()
        expect(forbidden_privacy.search(text) is None, f'privacy code rule {rel}')
        if rel.startswith('app/src/main/kotlin/') and rel.endswith('SettingsActivity.kt'):
            expect(re.search(r'openOutputStream\s*\(\s*uri\s*\)', text) is None or 'openOutputStream(uri, "wt")' in text,
                   'SettingsActivity SAF overwrite must use wt mode')
    for rel_src, banned in (
        ('src/io/github/mianxyz/fanqiecustomizer/SettingsProvider.kt', 'caller == null'),
        ('src/io/github/mianxyz/fanqiecustomizer/SettingsResponder.kt', None),
    ):
        p = root / rel_src
        if not p.is_file():
            continue
        txt = p.read_text(encoding='utf-8')
        if banned is not None:
            expect(banned not in txt, f'security guard {rel_src}: {banned}')
        if rel_src.endswith('SettingsProvider.kt'):
            expect('Binder.getCallingUid() == Process.myUid()' in txt and 'target.parentFile != dir' in txt,
                   'SettingsProvider UID and canonical guards')
        if rel_src.endswith('SettingsResponder.kt'):
            expect('!isOrderedBroadcast' in txt and 'sentFromPackage' in txt and 'Rules.isTargetPackage(caller)' in txt,
                   'SettingsResponder sender identity guard')
    for rel_src in (
        'src/io/github/mianxyz/fanqiecustomizer/BookExport.kt',
        'src/io/github/mianxyz/fanqiecustomizer/BookPictures.kt',
        'src/io/github/mianxyz/fanqiecustomizer/ShelfBooks.kt',
    ):
        p = root / rel_src
        if p.is_file():
            txt = p.read_text(encoding='utf-8')
            expect(re.search(r'(?:createDocument|cr\.insert|getPipeline\.invoke|fetchMethod\.invoke|refGet\.invoke|singleton\()\s*[^;\n]*!!', txt) is None,
                   f'no bare !! on Android/RPC call in {rel_src}')
    shelf_queue = root / 'src/io/github/mianxyz/fanqiecustomizer/ShelfQueue.kt'
    if shelf_queue.is_file():
        expect('Thread.interrupted()' in shelf_queue.read_text(encoding='utf-8'),
               'ShelfQueue clears sticky interrupt flag')
    chapter_store = root / 'src/io/github/mianxyz/fanqiecustomizer/ChapterStore.kt'
    if chapter_store.is_file():
        txt = chapter_store.read_text(encoding='utf-8')
        expect('MAX_FILE_BYTES' in txt and 'val len = f.length()' in txt,
               'ChapterStore single-read length & put cap')

    # 5. docs/THIRD_PARTY_NOTICES.md versions match libs/SHA256SUMS.txt.
    notices_path = root / 'docs/THIRD_PARTY_NOTICES.md'
    if notices_path.is_file():
        notices = notices_path.read_text(encoding='utf-8')
        for lib in ('api', 'service', 'interface'):
            expect(f'io.github.libxposed:{lib}:102.0.0' in notices, f'notices libxposed {lib}')

    # 6. tools/compat/README.md checked member count matches ReaderApiCheck.java.
    compat_readme = root / 'tools/compat/README.md'
    reader_check = root / 'tools/compat/ReaderApiCheck.java'
    if compat_readme.is_file() and reader_check.is_file():
        m = re.search(r'if\s*\(\s*verified\s*!=\s*(\d+)\s*\)', reader_check.read_text(encoding='utf-8'))
        expect(bool(m) and f'核对 {m.group(1)} 个阅读成员' in compat_readme.read_text(encoding='utf-8'),
               'compat README member count')

    # 7. Reject stale agent-workflow markdown referencing missing skills/* files.
    work_dir = root / 'work'
    if work_dir.is_dir():
        for md in sorted(work_dir.rglob('*.md')):
            txt = md.read_text(encoding='utf-8', errors='replace')
            for ref in set(re.findall(r'skills/[A-Za-z0-9_./-]+', txt)):
                if not (root / ref).exists():
                    expect(False, f'stale doc ref {md.relative_to(root).as_posix()} -> {ref}')


def check(root=ROOT, packaged=None, app_build=None):
    failures = []

    def expect(ok, message):
        if not ok:
            failures.append(message)

    def read(path):
        return (root / path).read_text(encoding='utf-8')

    gradle = read('app/build.gradle.kts')
    compose = ET.fromstring(read('app/src/main/AndroidManifest.xml'))
    check_manifest(compose, 'compose', expect)
    check_readme(read, gradle, expect)
    check_prose_invariants(read, root, expect)
    expected_version = gradle_value(gradle, 'versionName')
    expected_code = gradle_value(gradle, 'versionCode')
    expect(bool(expected_version), 'build metadata versionName')
    expect(bool(expected_code), 'build metadata versionCode')
    expect(gradle_value(gradle, 'applicationId') == PACKAGE, 'build metadata applicationId')
    expect(gradle_value(gradle, 'minSdk') == '28', 'build metadata minSdk')
    expect(gradle_value(gradle, 'targetSdk') == '35', 'build metadata targetSdk')
    if packaged:
        build = app_build or root/'app/build'
        manifests = list((build/'intermediates/packaged_manifests'/packaged).glob('*/AndroidManifest.xml'))
        expect(len(manifests) == 1, 'expected one built manifest for ' + packaged)
        for path in manifests:
            merged = ET.parse(path).getroot()
            check_manifest(merged, packaged, expect)
            expect(merged.get(ANDROID+'versionName') == expected_version, packaged + ' versionName')
            expect(merged.get(ANDROID+'versionCode') == expected_code, packaged + ' versionCode')
    expect('compileOnly(files("../libs/api-102.0.0.jar"))' in gradle, 'framework API scope')
    for lib in ('service', 'interface'):
        expect(f'implementation(files("../libs/{lib}-102.0.0.jar"))' in gradle, 'packaged ' + lib)
    checksums = read('libs/SHA256SUMS.txt').splitlines()
    expected = {lib+'-102.0.0.jar' for lib in ('api', 'service', 'interface')}
    expect(len(checksums) == len(expected) and {row.split()[-1] for row in checksums} == expected,
           'library inventory')
    for row in checksums:
        digest, filename = row.split()
        if filename not in expected:
            continue
        expect(hashlib.sha256((root/'libs'/filename).read_bytes()).hexdigest() == digest, filename)
    meta = 'resources/META-INF/xposed/'
    expect(read(meta+'scope.list').splitlines() == SCOPE, 'module scope')
    expect(read(meta+'java_init.list').splitlines() == [PACKAGE+'.ModuleHook'], 'module entry')
    expect(sorted(read(meta+'module.prop').splitlines()) ==
           ['autoHotReload=false', 'minApiVersion=102', 'targetApiVersion=102'], 'module API')
    if (root/'.git').exists():
        files = subprocess.check_output(['git', 'ls-files', '-z'], cwd=root).decode('utf-8').split('\0')
        for file in files:
            path = Path(file.lower())
            if file and (path.suffix in {'.jks', '.keystore', '.apk', '.aab', '.hprof', '.idsig', '.log', '.p12', '.pem', '.pfx', '.key'}
                         or path.name in {'local.properties', 'google-services.json', '.env'}
                         or {'.verify', 'work', 'build', 'release'} & set(path.parts)):
                failures.append('private build input or output tracked: ' + file)
    return failures


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--packaged', choices=('debug', 'release'))
    parser.add_argument('--app-build', type=Path, help='Override the app/build directory')
    args = parser.parse_args()
    errors = check(packaged=args.packaged, app_build=args.app_build)
    if errors:
        raise SystemExit('\n'.join(errors))
    print('Manifest, build metadata, README, dependencies, module entry, scope and repository checks passed')
