$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$dest = "build/bench/$PID"
New-Item -ItemType Directory -Force $dest | Out-Null
$files = @(Get-ChildItem src,test -Recurse -Filter *.java | ForEach-Object { $_.FullName })
& javac --release 17 -encoding UTF-8 -d $dest @files
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
foreach ($class in 'reception.QueueBenchmark','network.RouteBenchmark','resources.FefoBenchmark','dsa.SortBenchmark','dsa.LookupBenchmark') {
    & java -ea -cp $dest "medicare.$class" | Tee-Object -FilePath "$dest/$class.txt"
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}
Write-Host "Results: $dest"
