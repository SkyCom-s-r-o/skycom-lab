param([switch]$ResearchOnly, [ValidateSet(416,640)][int]$Size=640, [string]$Python)
$ErrorActionPreference = 'Stop'
if (-not $ResearchOnly) { throw 'Use -ResearchOnly only for isolated local non-commercial testing. Third-party .pt uses pickle; do not run with credentials or redistribute the APK.' }

# Python versions with available wheels for torch/ultralytics/onnxruntime on Windows.
$minPython = [version]'3.9'
$maxPython = [version]'3.14'

function Get-PythonVersion([string]$Exe) {
    $v = & $Exe -c 'import sys; print("%d.%d" % sys.version_info[:2])' 2>$null
    if ($LASTEXITCODE -ne 0 -or -not $v) { return $null }
    return [version]$v.Trim()
}

function Test-SupportedPython([version]$Version) {
    return $Version -and $Version -ge $minPython -and $Version -le $maxPython
}

# Resolve a Windows-installed Python: explicit -Python > newest supported version from the py launcher > python on PATH.
function Resolve-SystemPython([string]$Explicit) {
    if ($Explicit) {
        if (-not (Test-Path $Explicit)) { throw "Python not found: $Explicit" }
        return (Resolve-Path $Explicit).Path
    }
    if (Get-Command py -ErrorAction SilentlyContinue) {
        $candidates = & py -0p 2>$null | ForEach-Object {
            if ($_ -match '-V:(\d+\.\d+)\S*\s+\*?\s*(.+\.exe)\s*$') {
                [pscustomobject]@{ Version = [version]$Matches[1]; Path = $Matches[2].Trim() }
            }
        } | Where-Object { Test-SupportedPython $_.Version } | Sort-Object Version -Descending
        if ($candidates) { return @($candidates)[0].Path }
    }
    $cmd = Get-Command python -ErrorAction SilentlyContinue |
        Where-Object { $_.Source -notlike '*\WindowsApps\*' } | Select-Object -First 1
    if ($cmd -and (Test-SupportedPython (Get-PythonVersion $cmd.Source))) { return $cmd.Source }
    throw "No supported Python ($minPython-$maxPython) found. Install one from python.org or pass -Python <path to python.exe>."
}

$root = Split-Path -Parent $PSScriptRoot
$cache = Join-Path $root '.sign-models'
$venv = Join-Path $cache 'venv'
$venvPython = Join-Path $venv 'Scripts/python.exe'

if (Test-Path $venvPython) {
    $venvVersion = Get-PythonVersion $venvPython
    if (-not (Test-SupportedPython $venvVersion)) {
        Write-Host "Existing venv uses unsupported Python $venvVersion; recreating it."
        Remove-Item -Recurse -Force $venv
    }
}
if (-not (Test-Path $venvPython)) {
    $systemPython = Resolve-SystemPython $Python
    $systemVersion = Get-PythonVersion $systemPython
    if (-not (Test-SupportedPython $systemVersion)) {
        throw "Python $systemVersion at $systemPython is not supported (need $minPython-$maxPython; onnxruntime/torch have no wheels for it)."
    }
    Write-Host "Using system Python $systemVersion`: $systemPython"
    & $systemPython -m venv $venv
    if ($LASTEXITCODE -ne 0) { throw "Creating venv with $systemPython failed." }
}
& $venvPython -m pip install --upgrade pip
& $venvPython -m pip install 'ultralytics>=8.3.100,<9' 'onnx>=1.17,<2' 'onnxruntime>=1.20,<2'
if ($LASTEXITCODE -ne 0) { throw 'Model export dependencies failed.' }
& $venvPython (Join-Path $PSScriptRoot 'prepare-signs-research.py') --accept-research-model --size $Size
if ($LASTEXITCODE -ne 0) { throw 'Model preparation failed. No new configuration was activated.' }
