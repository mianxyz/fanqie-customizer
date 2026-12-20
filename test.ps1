param(
    [string]$SdkRoot = $env:ANDROID_HOME,
    [string]$JdkRoot = 'C:\Program Files\Zulu\zulu-25',
    [string]$BuildDirectory = (Join-Path $PSScriptRoot 'build'),
    [ValidateRange(1,32)][int]$Jobs = [Math]::Min(8,[Environment]::ProcessorCount)
)
$ErrorActionPreference='Stop'
if (-not $SdkRoot) { throw 'Specify -SdkRoot or ANDROID_HOME.' }
$BuildDirectory=[IO.Path]::GetFullPath($BuildDirectory)
$classes=Join-Path $BuildDirectory 'classes'
$sdkJar=Join-Path $SdkRoot 'platforms/android-37.0/android.jar'
if (-not (Test-Path -LiteralPath $sdkJar)) {
    $sdkJar=Get-ChildItem $SdkRoot -Recurse -Filter android.jar | Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName
}
if(-not $sdkJar){throw 'Android SDK platform android.jar is required.'}
$testClasses=Join-Path $BuildDirectory 'test-classes'
if (Test-Path -LiteralPath $classes) { Remove-Item -LiteralPath $classes -Recurse -Force }
if (Test-Path -LiteralPath $testClasses) { Remove-Item -LiteralPath $testClasses -Recurse -Force }
New-Item -ItemType Directory -Force $classes,$testClasses | Out-Null
$classPath="$classes;$sdkJar;$(Join-Path $PSScriptRoot 'libs\api-102.0.0.jar')"
$prodPath=$classPath+";$(Join-Path $PSScriptRoot 'libs/service-102.0.0.jar');$(Join-Path $PSScriptRoot 'libs/interface-102.0.0.jar')"
$sources=Get-ChildItem (Join-Path $PSScriptRoot 'src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$ktSources=Get-ChildItem (Join-Path $PSScriptRoot 'src') -Recurse -Filter '*.kt' | Select-Object -ExpandProperty FullName
if ($ktSources) {
    $cache = Join-Path $env:USERPROFILE '.gradle/caches/modules-2/files-2.1'
    $pickJar = {
        param([string]$rel)
        $dir = Join-Path $cache $rel
        if (Test-Path -LiteralPath $dir) {
            Get-ChildItem $dir -Recurse -Filter '*.jar' | Where-Object { $_.Name -notmatch 'sources|javadoc' } | Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName
        }
    }
    $ktCompiler = & $pickJar 'org.jetbrains.kotlin/kotlin-compiler-embeddable/2.4.21'
    $ktStdlib = & $pickJar 'org.jetbrains.kotlin/kotlin-stdlib/2.4.21'
    $ktReflect = & $pickJar 'org.jetbrains.kotlin/kotlin-reflect'
    $ktScript = & $pickJar 'org.jetbrains.kotlin/kotlin-script-runtime/2.4.21'
    $ktDaemon = & $pickJar 'org.jetbrains.kotlin/kotlin-daemon-embeddable/2.4.21'
    $ktCoroutines = & $pickJar 'org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm'
    $ktAnn = & $pickJar 'org.jetbrains/annotations'
    if (-not $ktCompiler -or -not $ktStdlib) { throw 'Kotlin 2.4.21 jars not found in Gradle cache.' }
    $ktCp = (@($ktCompiler, $ktStdlib, $ktReflect, $ktScript, $ktDaemon, $ktCoroutines, $ktAnn) | Where-Object { $_ }) -join ';'
    $javaSrcRoot = Join-Path $PSScriptRoot 'src'
    $ktArgs = @('-jvm-target', '17', '-no-stdlib', '-cp', "$prodPath;$ktStdlib;$ktAnn", '-d', $classes) + @($ktSources) + @($javaSrcRoot)
    & (Join-Path $JdkRoot 'bin/java.exe') -cp $ktCp org.jetbrains.kotlin.cli.jvm.K2JVMCompiler @ktArgs
    if ($LASTEXITCODE -ne 0) { throw 'Kotlin production compilation failed' }
    $classPath = "$classPath;$ktStdlib;$ktAnn"
    $prodPath = "$prodPath;$ktStdlib;$ktAnn"
}
if ($sources) {
    & (Join-Path $JdkRoot 'bin/javac.exe') --release 17 -encoding UTF-8 -cp $prodPath -d $classes @sources
    if($LASTEXITCODE -ne 0){throw 'Production compilation failed'}
}
$tests=Get-ChildItem (Join-Path $PSScriptRoot 'tests') -Filter '*.java' | Select-Object -ExpandProperty FullName
$tests+=Get-ChildItem (Join-Path $PSScriptRoot 'tools/compat') -Filter '*ApiCheck.java' | Select-Object -ExpandProperty FullName
& (Join-Path $JdkRoot 'bin\javac.exe') --release 17 -encoding UTF-8 -cp $classPath -d $testClasses @tests
if($LASTEXITCODE -ne 0){throw 'Test compilation failed'}
Push-Location -LiteralPath $PSScriptRoot
try {
    & python -B tools/run_tests.py (Join-Path $JdkRoot 'bin\java.exe') "$testClasses;$classPath" $Jobs
    if($LASTEXITCODE -ne 0){throw 'Java tests failed'}
    & python -B tools/compat/validator_selftest.py
    if($LASTEXITCODE -ne 0){throw 'Validator selftest failed'}
    & python -B tools/check.py
    if($LASTEXITCODE -ne 0){throw 'Repository checks failed'}
    & python -B tools/check_selftest.py
    if($LASTEXITCODE -ne 0){throw 'Repository selftest failed'}
} finally { Pop-Location }
