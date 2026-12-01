param([switch]$ConfigurarGemini, [switch]$Reiniciar)
$ErrorActionPreference = 'Stop'
$radar = $PSScriptRoot
$build = Join-Path $radar build
$pairingPath = Join-Path $build pairing.token
$keyPath = Join-Path $build gemini.dpapi
$pidPath = Join-Path $build server.pid
$server = Join-Path $radar server.py
if (!(Test-Path -LiteralPath $pairingPath)) { throw 'Compila Radar con build.ps1 antes de iniciar el servidor.' }

if ($ConfigurarGemini) {
    $secureKey = Read-Host 'Pega tu clave de Gemini (la entrada queda oculta)' -AsSecureString
    if ($secureKey.Length -lt 20) { throw 'No se guardó la clave. Comprueba que esté completa.' }
    $secureKey | ConvertFrom-SecureString | Set-Content -LiteralPath $keyPath -NoNewline
}

$runningId = if (Test-Path -LiteralPath $pidPath) { [int](Get-Content -LiteralPath $pidPath -Raw) }
if ($runningId) {
    $existing = Get-CimInstance Win32_Process -Filter "ProcessId=$runningId" -ErrorAction SilentlyContinue
    $sameServer = $existing -and $existing.Name -match '^python(?:w)?\.exe$' -and
        $existing.CommandLine.Contains($server, [StringComparison]::OrdinalIgnoreCase)
    if ($sameServer) {
        if (!$ConfigurarGemini -and !$Reiniciar) {
            Write-Host 'El servidor de Radar ya está iniciado.'
            return
        }
        Stop-Process -Id $runningId -ErrorAction Stop
        Wait-Process -Id $runningId -Timeout 5 -ErrorAction SilentlyContinue
    }
}
$env:RADAR_TOKEN = Get-Content -LiteralPath $pairingPath -Raw
try {
    if (Test-Path -LiteralPath $keyPath) {
        $protectedKey = Get-Content -LiteralPath $keyPath -Raw | ConvertTo-SecureString
        $env:GEMINI_API_KEY = [System.Net.NetworkCredential]::new('', $protectedKey).Password
    }
    $python = (Get-Command python -ErrorAction Stop).Source
    $stdout = Join-Path $build stdout.log
    $stderr = Join-Path $build stderr.log
    $process = Start-Process -FilePath $python -WorkingDirectory $radar -ArgumentList ('"' + $server + '"') `
        -WindowStyle Hidden -RedirectStandardOutput $stdout -RedirectStandardError $stderr -PassThru
    $process.Id | Set-Content -LiteralPath $pidPath -NoNewline
    Start-Sleep -Milliseconds 900
    $process.Refresh()
    if ($process.HasExited) { throw 'No se pudo iniciar el servidor. Revisa build/stderr.log.' }
    $health = Invoke-RestMethod -Uri http://127.0.0.1:8765/health -TimeoutSec 4
    if ($health.estado -ne 'activo') { throw 'El servidor no respondió a la prueba de salud.' }
    Write-Host 'Servidor Radar activo.'
} finally {
    Remove-Item Env:RADAR_TOKEN, Env:GEMINI_API_KEY -ErrorAction SilentlyContinue
}
