# Builds the mod for every supported Minecraft version (versions/*.properties)
# and collects the jars in .\dist
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
New-Item -ItemType Directory -Force dist | Out-Null
Get-ChildItem dist -Filter *.jar | Remove-Item -Confirm:$false  # only keep jars from this build

$modVersion = (Select-String -Path gradle.properties -Pattern '^mod_version=(.+)$').Matches[0].Groups[1].Value.Trim()
$versions = Get-ChildItem versions -Filter *.properties | ForEach-Object { $_.BaseName }
foreach ($v in $versions) {
    Write-Host "=== Building for Minecraft $v ===" -ForegroundColor Cyan
    & .\gradlew.bat build "-Pmc=$v" --console=plain -q
    if ($LASTEXITCODE -ne 0) { throw "Build for $v failed" }
    Get-ChildItem build\libs -Filter "*-$modVersion+mc$v.jar" | Where-Object { $_.Name -notmatch 'sources' } |
        Copy-Item -Destination dist -Force
}
Write-Host "Done. Jars:" -ForegroundColor Green
Get-ChildItem dist -Filter *.jar | ForEach-Object { "  " + $_.Name }
