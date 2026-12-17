$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
try {
    & mvn test
    exit $LASTEXITCODE
}
finally {
    Pop-Location
}
