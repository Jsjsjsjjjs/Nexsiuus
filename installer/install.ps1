$ErrorActionPreference = 'Stop'
$Root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$Java = Get-Command java -ErrorAction SilentlyContinue
$Maven = Get-Command mvn -ErrorAction SilentlyContinue
$Python = Get-Command python -ErrorAction SilentlyContinue
if (-not $Java) { throw 'Java 21+ is required.' }
if (-not $Maven) { throw 'Maven 3.9+ is required.' }
if (-not $Python) { throw 'Python 3 is required.' }
$Version = (& java -version 2>&1 | Select-String 'version "([0-9]+)' | ForEach-Object { [int]$_.Matches[0].Groups[1].Value } | Select-Object -First 1)
if ($Version -lt 21) { throw "Java 21+ required; found $Version" }
& python (Join-Path $Root 'maps/tools/validate_manifest.py')
if ($LASTEXITCODE -ne 0) { throw 'Map manifest validation failed.' }
& python (Join-Path $Root 'scripts/validate_single_server.py')
if ($LASTEXITCODE -ne 0) { throw 'Single-server validation failed.' }
if ($args -contains '--check') { Write-Host 'NEXUS single-server checks passed.'; exit 0 }
if ($args -contains '--dry-run') { Write-Host 'Dry run: would build Paper-only modules and stage deploy/single-server/.'; exit 0 }
Push-Location $Root
try {
  & mvn clean verify
  if ($LASTEXITCODE -ne 0) { throw 'Maven build failed.' }
  $Out = Join-Path $Root 'deploy/single-server'
  $Plugins = Join-Path $Out 'plugins'
  $Maps = Join-Path $Out 'maps'
  $Configs = Join-Path $Out 'configs'
  New-Item -ItemType Directory -Force -Path $Plugins,$Maps,$Configs | Out-Null
  foreach ($Module in @('lobby','practice','bedwars','minigames','aim-trainer','ffa','parkour','map-importer')) {
    $Jar = Get-ChildItem (Join-Path $Root "$Module/target") -Filter '*.jar' | Where-Object { $_.Name -notmatch 'sources|javadoc' } | Select-Object -First 1
    if (-not $Jar) { throw "No JAR built for $Module" }
    Copy-Item $Jar.FullName $Plugins -Force
  }
  Copy-Item (Join-Path $Root 'maps/*') $Maps -Recurse -Force
  Copy-Item (Join-Path $Root 'single-server/configs/*') $Configs -Recurse -Force
  Copy-Item (Join-Path $Root 'single-server/README.md') $Out -Force
  Copy-Item (Join-Path $Root 'single-server/NEXUS_LOBBY_MAP.md') $Out -Force
  Set-Content (Join-Path $Out 'BUILD-INFO.txt') "Edition: single Paper server`nJava: 21"
  Write-Host 'Single-server bundle staged at deploy/single-server/.'
  Write-Warning 'Map imports and plugin uploads still require provider-supported access.'
} finally { Pop-Location }
