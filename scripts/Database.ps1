# MySQL chạy riêng trên máy để phục vụ bản demo. Giữ tiến trình này đến khi đóng ứng dụng.
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$base = Join-Path (Get-Location) '.mysql-demo'
$dir = Join-Path $base 'data'
$server = (Get-Command mysqld.exe).Source
$port = 33317
function New-DemoSecret {
    $buf = New-Object byte[] 24
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($buf) } finally { $rng.Dispose() }
    return [BitConverter]::ToString($buf).Replace('-','')
}
function Start-DemoDatabase {
    if ([Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port -contains $port) {
        throw "Port $port is busy. Close the other demo before restarting."
    }
    $init = Join-Path $base 'bootstrap.sql'
    $config = Join-Path $base 'client.local.properties'
    if (!(Test-Path $base)) {
        New-Item -ItemType Directory $base | Out-Null
        $admin = New-DemoSecret
        $pw = New-DemoSecret
        @("password=$pw","url=jdbc:mysql://127.0.0.1:$port/medicare_demo?connectTimeout=5000&socketTimeout=15000","user=medicare") | Set-Content -Encoding ASCII $config
        @('[client]', 'user=root', "password=$admin", 'host=127.0.0.1', "port=$port", 'protocol=tcp') | Set-Content -Encoding ASCII (Join-Path $base 'admin.cnf')
        @("ALTER USER 'root'@'localhost' IDENTIFIED BY '$admin';",
          "CREATE DATABASE IF NOT EXISTS medicare_demo CHARACTER SET utf8mb4;",
          "CREATE USER IF NOT EXISTS 'medicare'@'127.0.0.1' IDENTIFIED BY '$pw';",
          "GRANT SELECT, INSERT, UPDATE, CREATE ON medicare_demo.* TO 'medicare'@'127.0.0.1';") | Set-Content -Encoding ASCII $init
    }
    if (!(Test-Path $config)) { throw 'Missing private demo configuration. Existing data left untouched.' }
    if (!(Test-Path $dir)) {
        Write-Host 'Preparing the isolated local MySQL demo (first run only)...'
        & $server --no-defaults --initialize-insecure "--datadir=$dir" --console
        if ($LASTEXITCODE -ne 0) { throw 'MySQL initialization failed.' }
    }
    $options = @('--no-defaults', "--datadir=""$dir""", "--port=$port", '--bind-address=127.0.0.1', '--mysqlx=OFF', '--skip-log-bin', '--innodb-buffer-pool-size=48M', '--log-error=demo.log')
    if (Test-Path $init) { $options += "--init-file=""$init""" }
    $proc = Start-Process -FilePath $server -ArgumentList $options -WindowStyle Hidden -PassThru
    for ($i = 0; $i -lt 40; $i++) {
        Start-Sleep -Milliseconds 500
        if ($proc.HasExited) { throw 'MySQL stopped. See .mysql-demo\data\demo.log.' }
        $tcp = New-Object Net.Sockets.TcpClient
        try { $tcp.Connect('127.0.0.1',$port) } catch { continue } finally { $tcp.Dispose() }
        & mysql.exe "--defaults-file=$base\admin.cnf" --database=medicare_demo --execute="SELECT 1" | Out-Null
        if ($LASTEXITCODE -eq 0) {
            if (Test-Path $init) { Remove-Item -LiteralPath $init }
            return $proc
        }
    }
    throw 'MySQL was not ready in time. Check .mysql-demo\data\demo.log.'
}
function Stop-DemoDatabase($proc) {
    if ($proc -and !$proc.HasExited) {
        & mysqladmin.exe "--defaults-file=$base\admin.cnf" shutdown
        if (!$proc.WaitForExit(15000)) { Write-Warning 'MySQL is still shutting down.' }
    }
}
