# Prepara los motores x64 propios del MSI sin instalar software en Windows.
$ErrorActionPreference = 'Stop'
$cache = Join-Path $PSScriptRoot 'build/nuvox-release-1.4.0'
$resourcesRoot = Join-Path $PSScriptRoot 'build/nuvox-native-resources'
$resources = Join-Path $cache ('windows-x64-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force -Path $cache, $resourcesRoot, $resources | Out-Null

$vlcUrl = 'https://get.videolan.org/vlc/3.0.24/win64/vlc-3.0.24-win64.zip'
$engineUrl = 'https://apertium.projectjj.com/win32/nightly/apertium-all-dev.x86_64.zip'
$pairUrl = 'https://deb.debian.org/debian/pool/main/a/apertium-eng-spa/apertium-eng-spa_0.8.1-2_all.deb'
$licenseUrl = 'https://raw.githubusercontent.com/apertium/apertium/b0e6f61f/COPYING'
$vlcSha = 'FCF30850371AD10C9373CC4F0F4501E7DEE49E3E9AE9F20C72FB2661A1CA6323'
$engineSha = '8796E899EBDEFE891EE350ED7924ADB8BA9AC0DA12DEBC575E2B39113C6F3A49'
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

$vlc = Resolve-Payload 'vlc-win64.zip' $vlcUrl $vlcSha
$engine = Resolve-Payload 'apertium-win64.zip' $engineUrl $engineSha
$pair = Resolve-Payload 'apertium-eng-spa.deb' $pairUrl $pairSha
$license = Resolve-Payload 'apertium-COPYING.txt' $licenseUrl $licenseSha
$vlcExtract = Join-Path $cache 'vlc-source'
$engineExtract = Join-Path $cache 'apertium-source'
$pairExtract = Join-Path $cache 'pair-source'
Expand-Payload $vlc $vlcExtract @(
    'vlc-3.0.24/libvlc.dll', 'vlc-3.0.24/libvlccore.dll', 'vlc-3.0.24/plugins',
    'vlc-3.0.24/lua', 'vlc-3.0.24/COPYING.txt', 'vlc-3.0.24/AUTHORS.txt',
    'vlc-3.0.24/README.txt', 'vlc-3.0.24/THANKS.txt'
)
Expand-Payload $engine $engineExtract
Expand-Payload $pair $pairExtract @('data.tar.xz')
Expand-Payload (Join-Path $pairExtract 'data.tar.xz') $pairExtract @(
    './usr/share/apertium', './usr/share/doc/apertium-eng-spa/copyright'
)

$vlcResources = Join-Path $resources 'vlc'
$apertiumResources = Join-Path $resources 'apertium'
$apertiumBin = Join-Path $apertiumResources 'bin'
$apertiumShare = Join-Path $apertiumResources 'share/apertium'
New-Item -ItemType Directory -Force -Path $vlcResources, $apertiumBin, $apertiumShare | Out-Null
Get-ChildItem -LiteralPath (Join-Path $vlcExtract 'vlc-3.0.24') |
    Copy-Item -Destination $vlcResources -Recurse -Force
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

@"
Nuvox Desktop · recursos nativos x64

VLC 3.0.24 (VideoLAN)
Binarios  $vlcUrl
SHA-256   $vlcSha
Fuentes   https://get.videolan.org/vlc/3.0.24/
Licencia  vlc/COPYING.txt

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

$destination = Join-Path $resourcesRoot 'windows-x64'
if (Test-Path -LiteralPath $destination) {
    # Conserva el staging previo dentro de build mientras se publica el nuevo.
    $previous = Join-Path $cache ('previous-windows-x64-' + [guid]::NewGuid().ToString('N'))
    Move-Item -LiteralPath $destination -Destination $previous
}
Move-Item -LiteralPath $resources -Destination $destination
