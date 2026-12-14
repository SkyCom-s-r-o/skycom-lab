param([switch]$ResearchOnly, [ValidateSet(416,640)][int]$Size=640)
$ErrorActionPreference = 'Stop'
if (-not $ResearchOnly) { throw 'Use -ResearchOnly only for isolated local non-commercial testing. Third-party .pt uses pickle; do not run with credentials or redistribute the APK.' }
$root = Split-Path -Parent $PSScriptRoot
$cache = Join-Path $root '.sign-models'
$venv = Join-Path $cache 'venv'
$python = Join-Path $venv 'Scripts/python.exe'
if (-not (Test-Path $python)) {
    py -3.11 -m venv $venv
    if ($LASTEXITCODE -ne 0) { throw 'Install Python 3.11 first.' }
}
& $python -m pip install 'ultralytics>=8.3.100,<9' 'onnx>=1.17,<2' 'onnxruntime>=1.20,<2'
if ($LASTEXITCODE -ne 0) { throw 'Model export dependencies failed.' }
& $python (Join-Path $PSScriptRoot 'prepare-signs-research.py') --accept-research-model --size $Size
if ($LASTEXITCODE -ne 0) { throw 'Model preparation failed. No new configuration was activated.' }
