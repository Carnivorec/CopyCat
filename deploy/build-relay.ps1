$ErrorActionPreference = 'Stop'
if (-not (Get-Command zig -ErrorAction SilentlyContinue)) {
    $zig = uv run --no-project --with ziglang python -I -c "import ziglang, os; print(os.path.dirname(ziglang.__file__))"
    if ($LASTEXITCODE) { throw '获取 zig 失败' }
    $env:PATH = "$zig;$env:PATH"
}
Push-Location (Join-Path $PSScriptRoot '..')
try {
    cargo zigbuild --release --locked -p copycat-relay --target x86_64-unknown-linux-musl --target aarch64-unknown-linux-musl
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
