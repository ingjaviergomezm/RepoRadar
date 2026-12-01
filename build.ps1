param(
    [string]$Sdk = (Join-Path $PSScriptRoot '../radar-sdk'),
    [string]$Destination = (Join-Path $PSScriptRoot 'build/Repo Radar.apk')
)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
$platform = Get-ChildItem -LiteralPath $Sdk -Filter android.jar -Recurse | Select-Object -First 1
$compiler = Get-ChildItem -LiteralPath $Sdk -Filter aapt2.exe -Recurse | Select-Object -First 1
if (!$platform -or !$compiler) { throw 'Se requieren android.jar y Android Build Tools.' }
$tools = $compiler.Directory.FullName
$build = (New-Item -ItemType Directory -Path (Join-Path $PSScriptRoot build) -Force).FullName
$classes = (New-Item -ItemType Directory -Path (Join-Path $build classes) -Force).FullName
$tokenPath = Join-Path $build pairing.token
if (!(Test-Path -LiteralPath $tokenPath)) {
    $bytes = New-Object byte[] 32
    $random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $random.GetBytes($bytes) } finally { $random.Dispose() }
    [Convert]::ToBase64String($bytes) | Set-Content -LiteralPath $tokenPath -NoNewline
}
$token = Get-Content -LiteralPath $tokenPath -Raw
"package co.radar.ia; final class BuildSecrets { static final String TOKEN = `"$token`"; }" |
    Set-Content -LiteralPath (Join-Path $build BuildSecrets.java) -Encoding utf8NoBOM
$android = Join-Path $PSScriptRoot android
& $compiler.FullName compile --dir (Join-Path $android res) -o (Join-Path $build res.zip)
& $compiler.FullName link -o (Join-Path $build resources.apk) -I $platform.FullName --manifest (Join-Path $android AndroidManifest.xml) --min-sdk-version 33 --target-sdk-version 36 (Join-Path $build res.zip)
$sources = Get-ChildItem -LiteralPath (Join-Path $android src/co/radar/ia) -Filter '*.java' | Select-Object -ExpandProperty FullName
& javac --release 17 -encoding UTF-8 -classpath $platform.FullName -d $classes @sources (Join-Path $build BuildSecrets.java)
$classFiles = Get-ChildItem -LiteralPath $classes -Filter '*.class' -Recurse | Select-Object -ExpandProperty FullName
& (Join-Path $tools d8.bat) --lib $platform.FullName --min-api 33 --output $build @classFiles
python -c "from zipfile import ZipFile; import sys; z=ZipFile(sys.argv[1],'a'); z.write(sys.argv[2],'classes.dex'); z.close()" (Join-Path $build resources.apk) (Join-Path $build classes.dex)
& (Join-Path $tools zipalign.exe) -f 4 (Join-Path $build resources.apk) (Join-Path $build aligned.apk)
$keystore = Join-Path $build radar.p12
if (!(Test-Path -LiteralPath $keystore)) {
    & keytool -genkeypair -keystore $keystore -storepass radar-local-build -keypass radar-local-build -alias radar -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Radar de IA'
}
& (Join-Path $tools apksigner.bat) sign --ks $keystore --ks-pass pass:radar-local-build --out $Destination (Join-Path $build aligned.apk)
& (Join-Path $tools apksigner.bat) verify $Destination

