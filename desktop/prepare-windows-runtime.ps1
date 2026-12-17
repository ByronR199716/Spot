# Prepara los motores x64 propios del MSI sin instalar software en Windows.
$ErrorActionPreference = 'Stop'
$cache = Join-Path $PSScriptRoot 'build/spotmusic-release'
$resourcesRoot = Join-Path $PSScriptRoot 'build/nuvox-native-resources'
$resources = Join-Path $cache ('windows-x64-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force -Path $cache, $resourcesRoot, $resources | Out-Null

$engineUrl = 'https://apertium.projectjj.com/win32/nightly/apertium-all-dev.x86_64.zip'
$pairUrl = 'https://deb.debian.org/debian/pool/main/a/apertium-eng-spa/apertium-eng-spa_0.8.1-2_all.deb'
$licenseUrl = 'https://raw.githubusercontent.com/apertium/apertium/b0e6f61f/COPYING'
$engineSha = 'F236DA08514E1B474C72D11F0AA39D60E610F5160A799484B00AC95696665DA3'
$pairSha = '4F342A77A946219B943C31E25E839E49D6CDB16B410FAB5BBB34929873D9D265'
$licenseSha = '8177F97513213526DF2CF6184D8FF986C675AFB514D4E68A404010521B880643'

function Resolve-Payload([string] $Name, [string] $Url, [string] $Sha256) {
    $path = Join-Path $cache $Name
    if (!(Test-Path -LiteralPath $path -PathType Leaf)) {
        & curl.exe --fail --silent --show-error --location --max-time 180 $Url -o "$path.partial"
        if ($LASTEXITCODE -ne 0) { throw "Falló la descarga de $Name." }
        if ((Get-FileHash -LiteralPath "$path.partial").Hash -ne $Sha256) { throw "SHA-256 inesperado en $Name." }
        Move-Item -LiteralPath "$path.partial" -Destination $path
    }
    if ((Get-FileHash -LiteralPath $path).Hash -ne $Sha256) { throw "SHA-256 inesperado en $path." }
    return $path
}

function Expand-Payload([string] $Archive, [string] $Destination, [string[]] $Entries = @()) {
    New-Item -ItemType Directory -Force -Path $Destination | Out-Null
    & tar.exe -xf $Archive -C $Destination @Entries
    if ($LASTEXITCODE -ne 0) { throw "No se pudo extraer $Archive." }
}

$mpv = Join-Path $PSScriptRoot 'native/win-x64/libmpv-2.dll'
if (!(Test-Path -LiteralPath $mpv -PathType Leaf)) { throw "Falta $mpv." }
Copy-Item -LiteralPath $mpv -Destination $resources
# Apertium (traducción de letras) es opcional: si su descarga "nightly" cambió de SHA-256,
# se sigue sin él y SpotMusic funciona igual, solo sin traducir letras.
$apertiumOk = $true
try {
    $engine = Resolve-Payload 'apertium-win64.zip' $engineUrl $engineSha
    $pair = Resolve-Payload 'apertium-eng-spa.deb' $pairUrl $pairSha
    $license = Resolve-Payload 'apertium-COPYING.txt' $licenseUrl $licenseSha
    $engineExtract = Join-Path $cache 'apertium-source'
    $pairExtract = Join-Path $cache 'pair-source'
    Expand-Payload $engine $engineExtract
    Expand-Payload $pair $pairExtract @('data.tar.xz')
    Expand-Payload (Join-Path $pairExtract 'data.tar.xz') $pairExtract @(
        './usr/share/apertium', './usr/share/doc/apertium-eng-spa/copyright'
    )

    $apertiumResources = Join-Path $resources 'apertium'
    $apertiumBin = Join-Path $apertiumResources 'bin'
    $apertiumShare = Join-Path $apertiumResources 'share/apertium'
    New-Item -ItemType Directory -Force -Path $apertiumBin, $apertiumShare | Out-Null
    $engineBin = Join-Path $engineExtract 'apertium-all-dev/bin'
    $engineFiles = @(
        'lt-proc.exe', 'lrx-proc.exe', 'apertium-deshtml.exe', 'apertium-rehtml.exe', 'apertium-interchunk.exe',
        'apertium-postchunk.exe', 'apertium-pretransfer.exe', 'apertium-tagger.exe', 'apertium-transfer.exe',
        'apertium-wblank-attach.exe', 'apertium-wblank-detach.exe',
        'icudt78.dll', 'icuin78.dll', 'icuio78.dll', 'icuuc78.dll', 'libgcc_s_seh-1.dll', 'libiconv-2.dll',
        'liblttoolbox.dll', 'libstdc++-6.dll', 'libwinpthread-1.dll', 'libxml2-16.dll', 'zlib1.dll'
    )
    foreach ($name in $engineFiles) {
        Copy-Item -LiteralPath (Join-Path $engineBin $name) -Destination $apertiumBin
    }
    Get-ChildItem -LiteralPath (Join-Path $pairExtract 'usr/share/apertium') |
        Copy-Item -Destination $apertiumShare -Recurse -Force
    Copy-Item -LiteralPath (Join-Path $pairExtract 'usr/share/doc/apertium-eng-spa/copyright') -Destination (Join-Path $apertiumResources 'COPYRIGHT-eng-spa.txt') -Force
    Copy-Item -LiteralPath $license -Destination (Join-Path $apertiumResources 'COPYING.txt')
} catch {
    $apertiumOk = $false
    Write-Warning "Apertium no se incluyó: $($_.Exception.Message)"
    Remove-Item -LiteralPath (Join-Path $resources 'apertium') -Recurse -Force -ErrorAction SilentlyContinue
    # Respaldo: la copia sacada de un instalador anterior de SpotMusic (lo prepara windows-pc.yml).
    $respaldo = Join-Path $PSScriptRoot 'build/apertium-respaldo'
    if (Test-Path -LiteralPath (Join-Path $respaldo 'bin/lt-proc.exe')) {
        Copy-Item -LiteralPath $respaldo -Destination (Join-Path $resources 'apertium') -Recurse
        $apertiumOk = $true
        Write-Host 'Apertium incluido desde la copia de respaldo (1.0.8).'
    }
}

@"
SpotMusic · recursos nativos x64

libmpv x64
Binario   libmpv-2.dll
SHA-256   $((Get-FileHash -LiteralPath $mpv).Hash)
Proyecto  https://github.com/mpv-player/mpv

Apertium para Windows (Apertium Project)
Binarios  $engineUrl
SHA-256   $engineSha
Fuentes   https://github.com/apertium/apertium/tree/b0e6f61f
          https://github.com/apertium/apertium-lex-tools/tree/1ccefa62
          https://github.com/apertium/lttoolbox
Licencia  apertium/COPYING.txt
Paquete de idiomas inglés↔español 0.8.1-2 (Debian)
Binarios  $pairUrl
SHA-256   $pairSha
Fuentes   https://packages.debian.org/source/stable/apertium-eng-spa
Licencia  apertium/COPYRIGHT-eng-spa.txt
"@ | Set-Content -LiteralPath (Join-Path $resources 'native-sources.txt') -Encoding UTF8

# Ventanita de inicio de sesión de Google (WebView2).
$helperProject = Join-Path $PSScriptRoot 'login-helper'
& dotnet build $helperProject -c Release
if ($LASTEXITCODE -ne 0) { throw 'No se pudo compilar la ventanita de inicio de sesión.' }
$helperResources = Join-Path $resources 'login-helper'
New-Item -ItemType Directory -Force -Path $helperResources | Out-Null
Get-ChildItem -LiteralPath (Join-Path $helperProject 'bin') -File |
    Where-Object { $_.Extension -in '.exe', '.dll', '.config' } |
    Copy-Item -Destination $helperResources

$destination = Join-Path $resourcesRoot 'windows-x64'
if (Test-Path -LiteralPath $destination) {
    # Conserva el staging previo dentro de build mientras se publica el nuevo.
    $previous = Join-Path $cache ('previous-windows-x64-' + [guid]::NewGuid().ToString('N'))
    Move-Item -LiteralPath $destination -Destination $previous
}
Move-Item -LiteralPath $resources -Destination $destination
