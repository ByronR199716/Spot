$ErrorActionPreference = "Stop"

$ver = Read-Host "Versión a compilar (ej: 1.4.9). Dejá vacío para no tocar los build.gradle.kts"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

if (-not [string]::IsNullOrWhiteSpace($ver)) {
    if ($ver -notmatch '^\d+\.\d+\.\d+$') {
        Write-Host "Formato inválido. Usá X.Y.Z (ej: 1.4.9)." -ForegroundColor Red
        exit 1
    }
    foreach ($file in @("app\build.gradle.kts", "app-tube\build.gradle.kts")) {
        if (Test-Path $file) {
            $content = Get-Content $file -Raw -Encoding UTF8
            $content = [regex]::Replace($content, 'versionName\s*=\s*"[^"]+"', "versionName = `"$ver`"")
            $content = [regex]::Replace($content, 'versionCode\s*=\s*(\d+)', { param($m) "versionCode = $([int]$m.Groups[1].Value + 1)" })
            [System.IO.File]::WriteAllText((Resolve-Path $file), $content, $utf8NoBom)
            Write-Host "Actualizado: $file -> $ver (versionCode +1)" -ForegroundColor Cyan
        }
    }
    if (Test-Path "desktop\build.gradle.kts") {
        $content = Get-Content "desktop\build.gradle.kts" -Raw -Encoding UTF8
        $content = [regex]::Replace($content, 'packageVersion\s*=\s*"[^"]+"', "packageVersion = `"$ver`"")
        [System.IO.File]::WriteAllText((Resolve-Path "desktop\build.gradle.kts"), $content, $utf8NoBom)
        Write-Host "Actualizado: desktop\build.gradle.kts -> $ver" -ForegroundColor Cyan
    }
}

Write-Host "`nCompilando APKs Release..." -ForegroundColor Yellow
.\gradlew.bat :app:assembleRelease :app-tube:assembleRelease

Write-Host "`nCompilando Desktop MSI..." -ForegroundColor Yellow
if (Test-Path ".\desktop\prepare-windows-runtime.ps1") { .\desktop\prepare-windows-runtime.ps1 }
.\gradlew.bat :desktop:packageMsi --no-configuration-cache

$tag = if ($ver) { "v$ver" } else { "latest" }
$outDir = Join-Path (Get-Location) "releases\$tag"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$outputs = @(
    @{ Path = "app\build\outputs\apk\release\*.apk"; Name = "Nuvox-Android-$tag.apk" },
    @{ Path = "app-tube\build\outputs\apk\release\*.apk"; Name = "NuvoxTube-$tag.apk" },
    @{ Path = "desktop\build\compose\binaries\main\msi\*.msi"; Name = "Nuvox-Desktop-$tag.msi" }
)

foreach ($item in $outputs) {
    $file = Get-ChildItem $item.Path -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if ($file) {
        if ($file.Name -match "unsigned") { Write-Host "OJO: $($file.Name) NO está firmado." -ForegroundColor Red }
        Copy-Item $file.FullName (Join-Path $outDir $item.Name) -Force
        Write-Host "OK -> $($item.Name)" -ForegroundColor Green
    } else {
        Write-Host "FALTANTE: $($item.Path)" -ForegroundColor Red
    }
}
explorer.exe $outDir
