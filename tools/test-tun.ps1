# Runs sing-box with a real TUN adapter for N seconds (needs admin; a UAC prompt appears),
# so you can test the unblocker exactly as the app uses it. While it runs, test from any
# normal shell, e.g.:  curl.exe -s -m 12 https://discord.com/app -o NUL -w "%{http_code} %{time_total}s"
#   node tools/make-test-config.js discord C:\temp\t.json
#   powershell -File tools\test-tun.ps1 -SingBox C:\path\sing-box.exe -Config C:\temp\t.json -Seconds 90
param([Parameter(Mandatory)][string]$SingBox, [Parameter(Mandatory)][string]$Config, [int]$Seconds = 90)
$dir = Join-Path $env:TEMP 'sametvpn-tuntest'; New-Item -ItemType Directory -Force $dir | Out-Null
$inner = @"
`$p = Start-Process '$SingBox' -ArgumentList 'run','-c','$Config','-D','$dir' -PassThru -WindowStyle Hidden -RedirectStandardError '$dir\tun.log'
Start-Sleep $Seconds
Stop-Process -Id `$p.Id -Force
"@
$f = Join-Path $dir 'run.ps1'; Set-Content $f $inner -Encoding utf8
Start-Process powershell -Verb RunAs -WindowStyle Hidden -ArgumentList '-ExecutionPolicy', 'Bypass', '-File', $f
Write-Host "TUN running for $Seconds s. Log: $dir\tun.log"
