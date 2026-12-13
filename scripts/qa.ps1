# Build, run selfcheck --http, then the optional browser QA (skip it with --no-browser).
$ErrorActionPreference = "Stop"
Set-Location (Split-Path -Parent $PSScriptRoot)
$mvn = if ($env:MVN) { $env:MVN } else { "mvn" }
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME "bin/java.exe" } else { "java" }

$browser = $true
$selfArgs = @("--http")
foreach ($arg in $args) {
  if ($arg -eq "--no-browser") { $browser = $false }
  elseif ($arg -ne "--http") { $selfArgs += $arg }
}

& $mvn -q -B package
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& $java -jar target/dragons-hoard.jar selfcheck @selfArgs
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
if (-not $browser) { Write-Output "browser qa: skipped (--no-browser)"; exit 0 }

& $mvn -q -B install -DskipTests
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& $mvn -q -B -f qa/pom.xml compile dependency:build-classpath "-Dmdep.outputFile=target/cp.txt"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$cp = "qa/target/classes;" + (Get-Content qa/target/cp.txt -Raw).Trim()
& $java -cp $cp com.dragonshoard.qa.BrowserQa
exit $LASTEXITCODE
