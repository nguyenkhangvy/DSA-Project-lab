param([ValidateSet("all","network","resources","core")][string] $Module = "all")
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$packages = switch ($Module) {
    "all" { "medicare" }
    "core" { "medicare/dsa"; "medicare/reception" }
    default { "medicare/dsa"; "medicare/$Module" }
}
$source = @(foreach ($pkg in $packages) {
    if (Test-Path "src/$pkg") { Get-ChildItem "src/$pkg" -Recurse -Filter '*.java' }
})
$tests = @(foreach ($pkg in $packages) {
    if (Test-Path "test/$pkg") { Get-ChildItem "test/$pkg" -Recurse -Filter '*.java' }
})
$dest = "build/$Module/$PID"
New-Item -ItemType Directory -Force -Path $dest | Out-Null
$files = @($source + $tests | ForEach-Object { $_.FullName })
& javac --release 17 -encoding UTF-8 -d $dest @files
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$count = 0
foreach ($file in $tests) {
    if ($file.Name -notlike "*Test.java") { continue }
    $class = $file.FullName.Substring((Resolve-Path test).Path.Length + 1).Replace('\','.').Replace('/','.').Replace('.java','')
    & java -ea "-Djava.awt.headless=true" -cp "$dest;lib/*" $class
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    Write-Host "PASS $class"
    $count++
}
if ($count -eq 0) { throw "No test entry points were found" }
Write-Host "$count test classes passed ($Module)"
