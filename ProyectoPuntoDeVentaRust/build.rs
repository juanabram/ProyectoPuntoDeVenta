use std::env;
use std::fs;
use std::path::{Path, PathBuf};

fn main() {
    println!("cargo:rerun-if-changed=build.rs");

    if env::var("CARGO_CFG_TARGET_OS").as_deref() != Ok("windows") {
        return;
    }

    let Ok(out_dir) = env::var("OUT_DIR") else {
        return;
    };
    let out_path = PathBuf::from(out_dir);

    // Localizar el directorio del perfil (<target>/<profile>) donde Cargo coloca el .exe y `build/`
    let Some(profile_dir) = out_path
        .ancestors()
        .find(|p| p.join("build").is_dir() && p.file_name().and_then(|n| n.to_str()) != Some("build"))
    else {
        return;
    };

    let arch_dir = match env::var("CARGO_CFG_TARGET_ARCH").as_deref() {
        Ok("x86_64") => "x64",
        Ok("x86") => "x86",
        Ok("aarch64") => "arm64",
        _ => "x64",
    };

    let build_root = profile_dir.join("build");
    if let Some(dll_src) = buscar_webview2_loader(&build_root, arch_dir) {
        let destino = profile_dir.join("WebView2Loader.dll");
        let _ = fs::copy(&dll_src, &destino);
        let destino_deps = profile_dir.join("deps").join("WebView2Loader.dll");
        if profile_dir.join("deps").is_dir() {
            let _ = fs::copy(&dll_src, &destino_deps);
        }
    }
}

fn buscar_webview2_loader(build_root: &Path, arch_dir: &str) -> Option<PathBuf> {
    let entries = fs::read_dir(build_root).ok()?;
    for entry in entries.flatten() {
        let p = entry.path();
        let name = p.file_name().and_then(|n| n.to_str()).unwrap_or("");
        if name.starts_with("webview2-com-sys") {
            let cand1 = p.join("out").join(arch_dir).join("WebView2Loader.dll");
            if cand1.is_file() {
                return Some(cand1);
            }
            if let Ok(sub_entries) = fs::read_dir(&p) {
                for sub in sub_entries.flatten() {
                    let cand2 = sub.path().join("out").join(arch_dir).join("WebView2Loader.dll");
                    if cand2.is_file() {
                        return Some(cand2);
                    }
                }
            }
        }
    }
    None
}
