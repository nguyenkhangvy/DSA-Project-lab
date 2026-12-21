# Chỉ đóng gói các tệp có tên trong danh sách bên dưới để tránh đưa dữ liệu MySQL vào bản nộp.
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
New-Item -ItemType Directory -Force build | Out-Null
$stage = Join-Path $PWD "build/release-$([guid]::NewGuid().ToString('N'))"
New-Item -ItemType Directory -Path "$stage/docs" -Force | Out-Null
foreach ($item in 'src','test','scripts','integration','sql','Start.bat','Test.bat','README.md','DOC_CODE.md','PROJECT_SPECIFICATION.md','ARCHITECTURE.md','.gitignore','.vscode') {
    Copy-Item -LiteralPath $item -Destination $stage -Recurse
}
Copy-Item -LiteralPath 'docs/benchmarks' -Destination "$stage/docs" -Recurse
$items = @(Get-ChildItem -LiteralPath $stage -Force | ForEach-Object { $_.FullName })
$target = Join-Path (Resolve-Path build) 'MediCare-source.zip'
Compress-Archive -LiteralPath $items -DestinationPath $target -Force
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead($target)
try {
    if ($zip.Entries.FullName -match '(^|/|\\)(\.mysql-demo|admin\.cnf|.*\.local\.properties|.*\.class|.*\.jar|\.env)($|/|\\)') {
        throw 'Unexpected file in source archive'
    }
    if (!($zip.Entries.FullName -match 'Main\.java$')) { throw 'Missing entry point' }
    Write-Host "$($zip.Entries.Count) entries in $target"
} finally { $zip.Dispose() }
