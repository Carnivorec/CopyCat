use std::path::{Path, PathBuf};

use copycat_app::lang::{self, Lang};

const FILES: [(&str, &str); 4] = [
    ("setup.sh", include_str!("../../../deploy/setup.sh")),
    ("uninstall.sh", include_str!("../../../deploy/uninstall.sh")),
    ("Dockerfile", include_str!("../../../deploy/docker/Dockerfile")),
    ("copycat-relay.service", include_str!("../../../deploy/copycat-relay.service")),
];

fn localized(text: &str, lang: Lang) -> String {
    match lang {
        Lang::Zh => text.replace("COPYCAT_LANG:-en", "COPYCAT_LANG:-zh"),
        Lang::En => text.to_owned(),
    }
}

fn relay_binary(arch: &str, triple: &str) -> Result<PathBuf, String> {
    let exe = std::env::current_exe().map_err(|e| e.to_string())?;
    let dir = exe.parent().ok_or("找不到程序目录")?;
    [
        dir.join("relay").join(arch).join("copycat-relay"),
        dir.join("..").join(triple).join("release").join("copycat-relay"),
    ]
    .into_iter()
    .find(|p| p.is_file())
    .ok_or_else(|| format!("安装目录中缺少 {arch} 版中转服务器程序，请重新安装 CopyCat"))
}

pub fn export(parent: &Path, compose: &str) -> Result<PathBuf, String> {
    let binaries = [
        ("amd64", relay_binary("amd64", "x86_64-unknown-linux-musl")?),
        ("arm64", relay_binary("arm64", "aarch64-unknown-linux-musl")?),
    ];
    let out = parent.join("copycat-relay");
    let write = |name: &str, text: &str| {
        std::fs::write(out.join(name), text.replace("\r\n", "\n")).map_err(|e| format!("写入 {name} 失败：{e}"))
    };
    std::fs::create_dir_all(&out).map_err(|e| format!("无法创建部署包目录：{e}"))?;
    write("compose.yml", compose)?;
    for (name, text) in FILES {
        write(name, &localized(text, lang::current()))?;
    }
    for (arch, src) in binaries {
        let dir = out.join("bin").join(arch);
        std::fs::create_dir_all(&dir).map_err(|e| format!("无法创建 bin/{arch}：{e}"))?;
        std::fs::copy(&src, dir.join("copycat-relay")).map_err(|e| format!("复制 {arch} 版程序失败：{e}"))?;
    }
    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn scripts_follow_app_language() {
        for (name, text) in FILES.iter().filter(|(name, _)| name.ends_with(".sh")) {
            assert!(localized(text, Lang::En).contains("COPYCAT_LANG:-en"), "{name}");
            assert!(localized(text, Lang::Zh).contains("COPYCAT_LANG:-zh"), "{name}");
        }
    }
}
