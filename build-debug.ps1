param([string]$JavaHome, [switch]$Offline)

$ErrorActionPreference = 'Stop'
if ($JavaHome) {
    $env:JAVA_HOME = $JavaHome
    $env:PATH = "$JavaHome\bin;$env:PATH"
}
Push-Location -LiteralPath $PSScriptRoot
try {
    $arguments = @(':app:assembleDebug', '--no-daemon')
    if ($Offline) { $arguments += '--offline' }
    & .\gradlew.bat @arguments
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed: $LASTEXITCODE" }
} finally {
    Pop-Location
}
