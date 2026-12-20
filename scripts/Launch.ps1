param([switch]$Verify, [switch]$Preview)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
if (!(Test-Path 'lib/mysql-connector*.jar')) { throw 'Place MySQL Connector/J in lib/ first.' }
$files = @(Get-ChildItem src -Recurse -Filter *.java | ForEach-Object { $_.FullName })
if ($Verify -or $Preview) { $files += (Resolve-Path 'integration/DemoCheck.java').Path }
$dest = "build/app/$PID"
New-Item -ItemType Directory -Force -Path $dest | Out-Null
& javac --release 17 -encoding UTF-8 -d $dest @files
if ($LASTEXITCODE -ne 0) { throw 'Compilation failed.' }
if ($Preview) {
    & java -ea -cp "$dest;lib/*" medicare.app.DemoCheck preview
    exit $LASTEXITCODE
}
. "$PSScriptRoot\Database.ps1"
$proc = Start-DemoDatabase
try {
    if ($Verify) {
        & mysql.exe "--defaults-file=$base\admin.cnf" --execute="CREATE DATABASE IF NOT EXISTS medicare_check; GRANT SELECT,INSERT,UPDATE,CREATE ON medicare_check.* TO 'medicare'@'127.0.0.1';"
        if ($LASTEXITCODE -ne 0) { throw 'Unable to prepare the isolated test schema.' }
        (Get-Content "$base\client.local.properties").Replace('/medicare_demo?', '/medicare_check?') | Set-Content -Encoding ASCII "$base\check.local.properties"
        & java -ea -cp "$dest;lib/*" medicare.app.DemoCheck verify
    } else {
        & java -cp "$dest;lib/*" medicare.app.Main
    }
    $result = $LASTEXITCODE
} finally { Stop-DemoDatabase $proc }
exit $result
