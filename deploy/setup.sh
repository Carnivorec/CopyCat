#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

say() {
    if [[ "${COPYCAT_LANG:-en}" == zh* ]]; then
        echo "$1"
    else
        echo "$2"
    fi
}

KEY=$(sed -nE 's/^ *COPYCAT_RELAY_KEY: *"([^"]*)".*$/\1/p' compose.yml | head -n1)
PORT=$(sed -nE 's/^ *- "([0-9]+):8443\/udp"$/\1/p' compose.yml | head -n1)
if [[ "$KEY" != ccr1-* ]]; then
    say "compose.yml 中没有中转密钥（COPYCAT_RELAY_KEY）。" \
        "compose.yml has no relay key (COPYCAT_RELAY_KEY)." >&2
    say "请在 CopyCat 电脑端“设置 → 中转服务器”中导出部署包，或把生成的密钥填入后重新运行。" \
        "Export the deployment package from “Settings → Relay server” in CopyCat on your PC, or fill in the generated key, then run this again." >&2
    exit 1
fi
PORT="${PORT:-${COPYCAT_PORT:-8443}}"

case "$(uname -m)" in
    x86_64 | amd64) ARCH=amd64 ;;
    aarch64 | arm64) ARCH=arm64 ;;
    *) ARCH="" ;;
esac

SUDO=""
[[ $EUID -ne 0 ]] && SUDO="sudo"

UFW=0
if command -v ufw >/dev/null 2>&1 && $SUDO ufw status | grep -q "Status: active"; then
    UFW=1
    $SUDO ufw allow "$PORT/udp" comment "copycat relay" >/dev/null
    $SUDO ufw allow "$PORT/tcp" comment "copycat relay" >/dev/null
fi

MODE="${1:-}"
if [[ -z "$MODE" ]]; then
    if command -v docker >/dev/null 2>&1 && $SUDO docker compose version >/dev/null 2>&1; then
        MODE=docker
    else
        MODE=systemd
    fi
fi

case "$MODE" in
    docker)
        $SUDO install -d -m 0700 -o 65532 -g 65532 data
        IMAGE=$(sed -nE 's/^ *image: *([^ ]+)$/\1/p' compose.yml | head -n1)
        if ! $SUDO docker compose pull; then
            if [[ ! -d bin ]]; then
                say "拉取镜像 $IMAGE 失败，目录中也没有 bin/，无法在本机构建。请从 CopyCat 电脑端导出完整的部署包。" \
                    "Couldn’t pull the image $IMAGE, and there is no bin/ folder to build it from. Export the full deployment package from CopyCat on your PC." >&2
                exit 1
            fi
            if [[ -z "$ARCH" ]]; then
                say "不支持的 CPU 架构：$(uname -m)（只提供 amd64 与 arm64）" \
                    "Unsupported CPU architecture: $(uname -m) (only amd64 and arm64 are available)" >&2
                exit 1
            fi
            say "拉取镜像失败，改用部署包里的程序在本机构建 $IMAGE ……" \
                "Couldn’t pull the image. Building $IMAGE here from the package instead..."
            $SUDO chmod 0755 bin/*/copycat-relay
            $SUDO docker build --build-arg "TARGETARCH=$ARCH" -t "$IMAGE" .
        fi
        $SUDO docker compose up -d
        if [[ $UFW -eq 1 ]]; then
            if command -v ufw-docker >/dev/null 2>&1; then
                $SUDO ufw-docker allow copycat-relay 8443/udp >/dev/null
                $SUDO ufw-docker allow copycat-relay 8443/tcp >/dev/null
            elif $SUDO grep -q "BEGIN UFW AND DOCKER" /etc/ufw/after.rules 2>/dev/null; then
                $SUDO ufw route allow proto udp from any to any port 8443 comment "copycat relay" >/dev/null
                $SUDO ufw route allow proto tcp from any to any port 8443 comment "copycat relay" >/dev/null
            fi
        fi
        sleep 2
        $SUDO docker compose logs --tail 5 relay
        LOGS=$(say "docker compose logs -f（在本目录执行）" "docker compose logs -f (run it in this folder)")
        ;;
    systemd)
        if ! command -v systemctl >/dev/null 2>&1; then
            say "这台服务器既没有 Docker 也没有 systemd，无法自动部署。" \
                "This server has neither Docker nor systemd, so it can’t be set up automatically." >&2
            exit 1
        fi
        if [[ -z "$ARCH" ]]; then
            say "不支持的 CPU 架构：$(uname -m)（只提供 amd64 与 arm64）" \
                "Unsupported CPU architecture: $(uname -m) (only amd64 and arm64 are available)" >&2
            exit 1
        fi
        if [[ ! -f "bin/$ARCH/copycat-relay" ]]; then
            say "目录中缺少 bin/$ARCH/copycat-relay，请从 CopyCat 电脑端导出完整的部署包。" \
                "bin/$ARCH/copycat-relay is missing. Export the full deployment package from CopyCat on your PC." >&2
            exit 1
        fi
        id copycat >/dev/null 2>&1 || $SUDO useradd --system --no-create-home --shell /usr/sbin/nologin copycat
        $SUDO install -m 0755 "bin/$ARCH/copycat-relay" /usr/local/bin/copycat-relay
        sed "s/0\.0\.0\.0:8443/0.0.0.0:$PORT/" copycat-relay.service | $SUDO tee /etc/systemd/system/copycat-relay.service >/dev/null
        $SUDO chmod 0644 /etc/systemd/system/copycat-relay.service
        printf 'COPYCAT_RELAY_KEY=%s\n' "$KEY" | $SUDO sh -c 'umask 077; cat > /etc/copycat-relay.env'
        $SUDO systemctl daemon-reload
        $SUDO systemctl enable copycat-relay >/dev/null 2>&1
        $SUDO systemctl restart copycat-relay
        sleep 2
        $SUDO systemctl --no-pager --lines=5 status copycat-relay || true
        LOGS="journalctl -u copycat-relay -f"
        ;;
    *)
        say "用法：bash setup.sh [docker|systemd]" \
            "Usage: bash setup.sh [docker|systemd]" >&2
        exit 1
        ;;
esac

echo
say "完成。中转服务器已在端口 $PORT 上运行（上面的日志中应有“中转服务器已启动”）。" \
    "Done. The relay is running on port $PORT. The log above should include “中转服务器已启动” (relay started)."
say "云服务商的安全组需放行 UDP $PORT 与 TCP $PORT；" \
    "Open UDP $PORT and TCP $PORT in your provider’s security group."
say "域名托管在 Cloudflare 时，中转子域名必须设为“仅 DNS”（灰色云朵）。" \
    "If your domain is on Cloudflare, set the relay’s record to “DNS only” (grey cloud)."
say "查看日志：$LOGS" "View logs: $LOGS"
if [[ $UFW -eq 0 ]]; then
    say "本机没有启用 ufw；如果使用 firewalld 等其他防火墙，需自行放行 UDP $PORT 与 TCP $PORT。" \
        "ufw isn’t active here. If you use another firewall such as firewalld, open UDP $PORT and TCP $PORT yourself."
fi
