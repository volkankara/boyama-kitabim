param([string]$PythonCommand = "python")
$ErrorActionPreference = "Stop"
$serviceRoot = Join-Path $env:LOCALAPPDATA "BoyamaKitabim/Server"
$runtime = Join-Path $serviceRoot "app"
$identity = Join-Path $serviceRoot "identity"
New-Item -ItemType Directory -Force -Path $runtime, $identity | Out-Null
$sid = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
& icacls.exe $identity /inheritance:r /grant:r ("*" + $sid + ":(OI)(CI)F") "*S-1-5-18:(OI)(CI)F" | Out-Null
if ($LASTEXITCODE) { throw "Sunucu kimliğinin dosya izinleri ayarlanamadı." }

$venv = Join-Path $serviceRoot "venv"
$python = Join-Path $venv "Scripts/python.exe"
if (!(Test-Path -LiteralPath $python)) {
    & $PythonCommand -m venv $venv
    if ($LASTEXITCODE) { throw "Python ortamı kurulamadı." }
}
$restart = $false
$files = @("engine.py", "serve.py", "setup_instance.py", "Start-Server.ps1", "requirements.txt")
foreach ($file in $files) {
    $installed = Join-Path $runtime $file
    if (!(Test-Path -LiteralPath $installed) -or
        (Get-FileHash -LiteralPath $installed).Hash -ne (Get-FileHash -LiteralPath (Join-Path $PSScriptRoot $file)).Hash) {
        $restart = $true
    }
}
& $python -m pip --disable-pip-version-check install --only-binary=:all: -r (Join-Path $PSScriptRoot "requirements.txt")
if ($LASTEXITCODE) { throw "Sunucu bağımlılıkları kurulamadı." }
foreach ($file in $files) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $file) -Destination (Join-Path $runtime $file) -Force
}
& $python (Join-Path $runtime "setup_instance.py") --home $serviceRoot --connection (Join-Path $PSScriptRoot "connection.properties")
if ($LASTEXITCODE) { throw "Modeller veya HTTPS eşlemesi hazırlanamadı." }
if ($restart) {
    $entry = [IO.Path]::GetFullPath((Join-Path $runtime "serve.py"))
    $listener = Get-NetTCPConnection -State Listen -LocalPort 18443 -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($null -ne $listener) {
        $process = Get-CimInstance Win32_Process -Filter ("ProcessId=" + $listener.OwningProcess)
        if ($process.Name -ne "python.exe" -or !$process.CommandLine.Replace("/", "\").Contains($entry)) {
            throw "18443 numaralı bağlantı noktası başka bir uygulamaya ait."
        }
        Stop-Process -Id $listener.OwningProcess -ErrorAction Stop
        Wait-Process -Id $listener.OwningProcess -Timeout 10 -ErrorAction SilentlyContinue
    }
}
& (Join-Path $runtime "Start-Server.ps1")

$shell = New-Object -ComObject WScript.Shell
$startup = [Environment]::GetFolderPath("Startup")
$shortcut = $shell.CreateShortcut((Join-Path $startup "Boyama Kitabim Sunucu.lnk"))
$shortcut.TargetPath = (Get-Command powershell.exe).Source
$launcher = Join-Path $runtime "Start-Server.ps1"
$shortcut.Arguments = "-NoProfile -NonInteractive -WindowStyle Hidden -ExecutionPolicy RemoteSigned -File `"$launcher`""
$shortcut.WorkingDirectory = $runtime
$shortcut.Description = "Boyama Kitabım yerel HTTPS dönüştürme sunucusu"
$shortcut.Save()
Write-Output "Sunucu hazır. Android derlemesi için genel sertifika ve bağlantı adresi eşlendi."
