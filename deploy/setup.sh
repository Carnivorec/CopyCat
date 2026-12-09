#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

KEY=$(sed -nE 's/^ *COPYCAT_RELAY_KEY: *"([^"]*)".*$/\1/p' compose.yml | head -n1)
PORT=$(sed -nE 's/^ *- "([0-9]+):8443\/udp"$/\1/p' compose.yml | head -n1)
if [[ "$KEY" != ccr1-* ]]; then
    echo "compose.yml 中没有中转密钥（COPYCAT_RELAY_KEY）。" >&2
    echo "请在 CopyCat 电脑端“设置 → 中转服务器”中导出部署包，或把生成的密钥填入后重新运行。" >&2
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
                echo "拉取镜像 $IMAGE 失败，目录中也没有 bin/，无法在本机构建。请从 CopyCat 电脑端导出完整的部署包。" >&2
                exit 1
            fi
            if [[ -z "$ARCH" ]]; then
                echo "不支持的 CPU 架构：$(uname -m)（只提供 amd64 与 arm64）" >&2
                exit 1
            fi
            echo "拉取镜像失败，改用部署包里的程序在本机构建 $IMAGE ……"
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
        LOGS="docker compose logs -f（在本目录执行）"
        ;;
    systemd)
        if ! command -v systemctl >/dev/null 2>&1; then
            echo "这台服务器既没有 Docker 也没有 systemd，无法自动部署。" >&2
            exit 1
        fi
        if [[ -z "$ARCH" ]]; then
            echo "不支持的 CPU 架构：$(uname -m)（只提供 amd64 与 arm64）" >&2
            exit 1
        fi
        if [[ ! -f "bin/$ARCH/copycat-relay" ]]; then
            echo "目录中缺少 bin/$ARCH/copycat-relay，请从 CopyCat 电脑端导出完整的部署包。" >&2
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
        echo "用法：bash setup.sh [docker|systemd]" >&2
        exit 1
        ;;
esac

cat <<EOF

完成。中转服务器已在端口 $PORT 上运行（上面的日志中应有“中转服务器已启动”）。
云服务商的安全组需放行 UDP $PORT 与 TCP $PORT；
域名托管在 Cloudflare 时，中转子域名必须设为“仅 DNS”（灰色云朵）。
查看日志：$LOGS
EOF
if [[ $UFW -eq 0 ]]; then
    echo "本机没有启用 ufw；如果使用 firewalld 等其他防火墙，需自行放行 UDP $PORT 与 TCP $PORT。"
fi
