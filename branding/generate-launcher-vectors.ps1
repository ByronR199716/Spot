$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path

$icons = @(
    @{
        Name = 'cinta'
        MusicBackground = '#087A4B'
        TubeBackground = '#C90E35'
        MusicPaths = @'
    <path android:fillColor="#FFFFFF" android:pathData="M28,68 L28,45 C28,38 33,34 39,34 C43,34 47,36 50,40 L64,59 C67,63 71,61 71,56 L71,40 C71,36 74,33 78,33 C82,33 85,36 85,40 L85,59 C85,71 78,77 68,77 C61,77 57,74 52,68 L40,53 L40,68 C40,72 37,75 34,75 C30,75 28,72 28,68 Z" />
'@
        TubePaths = @'
    <path android:fillColor="#FFFFFF" android:pathData="M27,68 L27,45 C27,38 32,34 38,34 C43,34 46,36 50,41 L63,59 C66,62 68,61 70,58 L70,40 C70,36 74,33 78,36 L88,48 C91,51 91,55 88,58 L77,69 C74,72 70,69 70,65 L70,64 C67,72 61,76 54,76 C48,76 43,73 39,67 L39,54 L39,68 C39,72 36,75 33,75 C29,75 27,72 27,68 Z" />
'@
    },
    @{
        Name = 'anillos'
        MusicBackground = '#086447'
        TubeBackground = '#550A70'
        MusicPaths = @'
    <path android:fillColor="#00000000" android:strokeColor="#06DDD3" android:strokeWidth="5" android:strokeLineCap="butt" android:pathData="M76,31 A32,32 0,1 0,31 77" />
    <path android:fillColor="#00000000" android:strokeColor="#00E992" android:strokeWidth="4.5" android:pathData="M72,39 A25,25 0,1 0,38 70" />
    <path android:fillColor="#071F1E" android:pathData="M39,69 L39,41 L45,41 L63,59 L63,41 L70,41 L70,69 L64,69 L46,51 L46,69 Z" />
'@
        TubePaths = @'
    <path android:fillColor="#00000000" android:strokeColor="#FF0AAE" android:strokeWidth="5" android:pathData="M76,31 A32,32 0,1 0,31 77" />
    <path android:fillColor="#00000000" android:strokeColor="#D052FA" android:strokeWidth="4.5" android:pathData="M72,39 A25,25 0,1 0,38 70" />
    <path android:fillColor="#1B0825" android:pathData="M39,69 L39,41 L45,41 L63,59 L63,41 L70,41 L70,69 L64,69 L46,51 L46,69 Z" />
    <path android:fillColor="#FF1CBF" android:pathData="M50,48 L50,62 L62,55 Z" />
'@
    },
    @{
        Name = 'ondas'
        MusicBackground = '#07132F'
        TubeBackground = '#07132F'
        MusicPaths = @'
    <path android:fillColor="#B3FF00" android:pathData="M24,27 Q24,23 28,23 L80,23 Q84,23 84,27 L84,81 Q84,85 80,85 L28,85 Q24,85 24,81 Z M28,26 Q27,26 27,28 L27,80 Q27,82 29,82 L79,82 Q81,82 81,80 L81,28 Q81,26 79,26 Z" />
    <path android:fillColor="#FFFFFF" android:pathData="M31,72 C34,43 39,39 44,41 C51,44 57,63 66,59 C71,57 74,52 78,50 L78,57 C73,60 70,65 65,66 C55,67 48,48 43,48 C39,47 36,61 35,72 Z" />
    <path android:fillColor="#FFFFFF" android:pathData="M32,72 C36,53 41,49 46,51 C52,54 57,68 65,66 C70,65 74,61 78,60 L78,66 C72,69 68,73 63,72 C55,71 48,58 44,57 C40,57 37,64 35,72 Z" />
    <path android:fillColor="#FFFFFF" android:pathData="M32,72 C39,64 44,62 49,64 C55,67 60,75 67,73 L67,78 C58,80 52,72 47,69 C42,68 38,70 35,73 Z" />
    <path android:fillColor="#FFFFFF" android:pathData="M33,73 A3,3 0,1 0,39 73 A3,3 0,1 0,33 73 Z" />
'@
        TubePaths = @'
    <path android:fillColor="#00E4F6" android:pathData="M24,27 Q24,23 28,23 L80,23 Q84,23 84,27 L84,81 Q84,85 80,85 L28,85 Q24,85 24,81 Z M28,26 Q27,26 27,28 L27,80 Q27,82 29,82 L79,82 Q81,82 81,80 L81,28 Q81,26 79,26 Z" />
    <path android:fillColor="#FFFFFF" android:pathData="M31,72 C35,43 41,39 47,42 C54,46 58,57 65,57 L66,63 C56,64 51,51 45,49 C40,47 36,62 35,72 Z" />
    <path android:fillColor="#FFFFFF" android:pathData="M32,72 C38,53 43,51 48,53 C55,56 60,64 66,64 L66,69 C57,71 52,61 46,59 C42,58 38,65 35,72 Z" />
    <path android:fillColor="#FFFFFF" android:pathData="M32,72 C39,64 44,63 50,65 C56,68 61,72 66,71 L66,76 C59,77 54,73 47,69 C42,68 38,70 35,73 Z" />
    <path android:fillColor="#FFFFFF" android:pathData="M33,73 A3,3 0,1 0,39 73 A3,3 0,1 0,33 73 Z" />
    <path android:fillColor="#FFFFFF" android:pathData="M67,46 Q67,44 69,45 L83,53 Q86,55 83,57 L69,65 Q67,66 67,63 Z" />
'@
    }
)

$utf8 = [System.Text.UTF8Encoding]::new($false)
foreach ($module in @('app', 'app-tube')) {
    $isTube = $module -eq 'app-tube'
    $res = Join-Path $root "$module/src/main/res"
    foreach ($icon in $icons) {
        $name = $icon.Name
        $background = if ($isTube) { $icon.TubeBackground } else { $icon.MusicBackground }
        $paths = if ($isTube) { $icon.TubePaths } else { $icon.MusicPaths }
        $foreground = @"
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
$paths</vector>
"@
        $fallback = @"
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="$background" android:pathData="M0,0 L108,0 L108,108 L0,108 Z" />
$paths</vector>
"@
        $adaptive = @"
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/logo_${name}_background" />
    <foreground android:drawable="@drawable/ic_logo_${name}" />
    <monochrome android:drawable="@drawable/ic_logo_${name}" />
</adaptive-icon>
"@
        $color = @"
<?xml version="1.0" encoding="utf-8"?>
<resources><color name="logo_${name}_background">$background</color></resources>
"@
        [System.IO.File]::WriteAllText((Join-Path $res "drawable/ic_logo_$name.xml"), $foreground, $utf8)
        New-Item -ItemType Directory -Path (Join-Path $res 'mipmap-anydpi') -Force | Out-Null
        [System.IO.File]::WriteAllText((Join-Path $res "mipmap-anydpi/ic_launcher_$name.xml"), $fallback, $utf8)
        [System.IO.File]::WriteAllText((Join-Path $res "mipmap-anydpi-v26/ic_launcher_$name.xml"), $adaptive, $utf8)
        [System.IO.File]::WriteAllText((Join-Path $res "values/logo_$name.xml"), $color, $utf8)
    }
}
