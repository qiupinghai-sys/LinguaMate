# Windows CPU, local-only. Run from a separate PowerShell session.
$ErrorActionPreference = 'Stop'
$dir = Join-Path (Split-Path $PSScriptRoot -Parent) '.local'
New-Item -ItemType Directory -Path $dir -Force | Out-Null

function Get-VerifiedArtifact([string]$Name, [string]$Uri, [string]$Digest) {
    $file = Join-Path $dir $Name
    if (!(Test-Path -LiteralPath $file) -or (Get-FileHash -LiteralPath $file).Hash -ne $Digest) {
        curl.exe --fail --location --retry 3 --continue-at - --output $file $Uri
        if ($LASTEXITCODE -or (Get-FileHash -LiteralPath $file).Hash -ne $Digest) {
            throw "Failed to verify $Name"
        }
    }
    return $file
}

$zip = Get-VerifiedArtifact 'llama-b13729.zip' 'https://github.com/ggml-org/llama.cpp/releases/download/b13729/llama-b13729-bin-win-cpu-x64.zip' '3b6294cce190079e62d8d331557991d0ce88108451f1d34b4b187679eb6e1f4a'
$model = Get-VerifiedArtifact 'Qwen3-1.7B-Q4_K_M.gguf' 'https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf' 'b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897'
$bin = Join-Path $dir 'llama-b13729'
Expand-Archive -LiteralPath $zip -DestinationPath $bin -Force
$server = Get-ChildItem -LiteralPath $bin -Recurse -Filter llama-server.exe | Select-Object -First 1
& $server.FullName --model $model --alias local --host 127.0.0.1 --port 18089 --ctx-size 4096 --parallel 1 --threads 3 --jinja --reasoning off
