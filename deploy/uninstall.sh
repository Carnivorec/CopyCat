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

PURGE=0
case "${1:-}" in
    "") ;;
    --purge) PURGE=1 ;;
    *)
        say "用法：bash uninstall.sh [--purge]" \
            "Usage: bash uninstall.sh [--purge]" >&2
        exit 1
        ;;
esac

SUDO=""
[[ $EUID -ne 0 ]] && SUDO="sudo"
FOUND=0

if command -v docker >/dev/null 2>&1 && [[ -n "$($SUDO docker ps -aq -f name=^copycat-relay$ 2>/dev/null)" ]]; then
    FOUND=1
    IMAGE=$($SUDO docker inspect -f '{{.Config.Image}}' copycat-relay)
    if [[ -f compose.yml ]] && $SUDO docker compose version >/dev/null 2>&1; then
        $SUDO docker compose down
    fi
    $SUDO docker rm -f copycat-relay >/dev/null 2>&1 || true
    if [[ $PURGE -eq 1 ]]; then
        $SUDO docker image rm "$IMAGE" >/dev/null 2>&1 || true
        if [[ -d data ]]; then
            $SUDO rm -rf ./data
        fi
    fi
    say "已移除 Docker 容器 copycat-relay。" \
        "Removed the Docker container copycat-relay."
fi

if [[ -f /etc/systemd/system/copycat-relay.service ]]; then
    FOUND=1
    $SUDO systemctl disable --now copycat-relay >/dev/null 2>&1 || true
    $SUDO rm -f /etc/systemd/system/copycat-relay.service /etc/copycat-relay.env /usr/local/bin/copycat-relay
    $SUDO systemctl daemon-reload
    $SUDO systemctl reset-failed copycat-relay >/dev/null 2>&1 || true
    if [[ "$(getent passwd copycat | cut -d: -f7)" == /usr/sbin/nologin ]]; then
        $SUDO userdel copycat
    fi
    if [[ $PURGE -eq 1 ]]; then
        $SUDO rm -rf /var/lib/copycat-relay
    fi
    say "已移除 systemd 服务 copycat-relay。" \
        "Removed the systemd service copycat-relay."
fi

if command -v ufw >/dev/null 2>&1 && $SUDO ufw status | grep -q "Status: active"; then
    RULES=$($SUDO ufw status numbered | sed -nE 's/^\[ *([0-9]+)\].*# (allow copycat-relay(\/v6)?( .*)?|copycat relay)$/\1/p' | sort -rn)
    for n in $RULES; do
        $SUDO ufw --force delete "$n" >/dev/null
    done
    if [[ -n "$RULES" ]]; then
        COUNT=$(wc -w <<<"$RULES")
        say "已删除 ufw 中的 $COUNT 条放行规则。" "Removed ufw rules: $COUNT."
    fi
fi

if [[ $FOUND -eq 0 ]]; then
    say "本机上没有找到已部署的 CopyCat 中转服务器。" \
        "No CopyCat relay found on this server."
    exit 0
fi

echo
if [[ $PURGE -eq 1 ]]; then
    say "卸载完成，数据与镜像已删除，部署包目录可以直接删除。" \
        "Uninstalled. The data and image are deleted, and you can delete this folder too."
elif [[ -d data ]]; then
    say "卸载完成，数据保留在本目录的 data 文件夹中，想留着数据就不要删除本目录（重新运行 setup.sh 即可恢复）；要连同数据一起删除，运行 bash uninstall.sh --purge。" \
        "Uninstalled. Your data is still in the data folder here, so keep this folder if you want it (run setup.sh again to restore). To delete the data too, run bash uninstall.sh --purge."
else
    say "卸载完成，数据已保留（重新运行 setup.sh 即可恢复）；要连同数据一起删除，运行 bash uninstall.sh --purge。" \
        "Uninstalled. Your data is kept (run setup.sh again to restore). To delete it too, run bash uninstall.sh --purge."
fi
say "别忘了在云服务商的安全组中撤销对中转端口的放行。" \
    "Remember to close the relay port in your provider’s security group."
