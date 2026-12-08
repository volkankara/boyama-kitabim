$ErrorActionPreference = "Stop"
$serviceRoot = Join-Path $env:LOCALAPPDATA "BoyamaKitabim/Server"
$python = Join-Path $serviceRoot "venv/Scripts/python.exe"
$entry = Join-Path $serviceRoot "app/serve.py"
$ca = Join-Path $serviceRoot "identity/ca.pem"

function Test-DrawingServer {
    $probe = @'
import json, ssl, sys, urllib.request
try:
    with urllib.request.urlopen("https://127.0.0.1:18443/health", context=ssl.create_default_context(cafile=sys.argv[1]), timeout=1) as reply:
        ready = json.load(reply).get("model") == "informative-drawings"
except (OSError, ValueError):
    ready = False
sys.exit(0 if ready else 1)
'@
    $probe | & $python - $ca
    return ($LASTEXITCODE -eq 0)
}

if (Test-DrawingServer) { return }
$log = Join-Path $serviceRoot "server-error.log"
$serverProcess = Start-Process -FilePath $python -ArgumentList "-u `"$entry`" --home `"$serviceRoot`"" -WindowStyle Hidden -PassThru -RedirectStandardError $log
for ($attempt = 0; $attempt -lt 25; $attempt++) {
    Start-Sleep -Milliseconds 400
    if (Test-DrawingServer) { return }
    if ($serverProcess.HasExited) { break }
}
throw "Boyama sunucusu başlatılamadı. Günlük dosyası $log"
