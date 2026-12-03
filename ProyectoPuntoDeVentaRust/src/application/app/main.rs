use std::borrow::Cow;
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::thread;
use std::time::Duration;

use chrono::Local;
use tao::dpi::LogicalSize;
use tao::event::{Event, WindowEvent};
use tao::event_loop::{ControlFlow, EventLoopBuilder, EventLoopProxy};
use tao::window::WindowBuilder;
use wry::http::Response;
use wry::WebViewBuilder;

use crate::application::controlador::{Controlador, UiDispatcher, UserEvent};
use crate::application::modelo::datos::{BaseDatos, ConexionAccess, RepositorioDatos};
use crate::application::vista::VistaLoader;

struct TaoUiDispatcher {
    proxy: EventLoopProxy<UserEvent>,
}

impl UiDispatcher for TaoUiDispatcher {
    fn ejecutar_js(&self, script: String) {
        let _ = self.proxy.send_event(UserEvent::EjecutarJs(script));
    }

    fn solicitar_salir(&self) {
        let _ = self.proxy.send_event(UserEvent::Salir);
    }
}

pub fn localizar_raiz_proyecto() -> PathBuf {
    let mut candidatos = Vec::new();
    if let Ok(cwd) = std::env::current_dir() {
        candidatos.push(cwd.clone());
        let mut c: &Path = &cwd;
        for _ in 0..4 {
            if let Some(p) = c.parent() {
                candidatos.push(p.to_path_buf());
                c = p;
            }
        }
    }
    if let Ok(exe) = std::env::current_exe() {
        if let Some(dir) = exe.parent() {
            candidatos.push(dir.to_path_buf());
            let mut c: &Path = dir;
            for _ in 0..4 {
                if let Some(p) = c.parent() {
                    candidatos.push(p.to_path_buf());
                    c = p;
                }
            }
        }
    }
    candidatos.push(PathBuf::from(
        r"D:\archivos de codigo\ProyectoPuntoDeVentaRust",
    ));

    for dir in candidatos {
        if dir
            .join("src")
            .join("application")
            .join("vista")
            .join("PuntoDeVenta.xml")
            .is_file()
        {
            return dir;
        }
    }
    PathBuf::from(".")
}

pub fn iniciar() {
    let smoke_mode = std::env::args().any(|a| a == "--smoke-test");
    let raiz = localizar_raiz_proyecto();
    let vista_loader = VistaLoader::new(&raiz);
    let vista_cargada = vista_loader
        .cargar()
        .expect("No se pudo cargar PuntoDeVenta.xml y estilos.css");

    let ruta_bd = raiz.join("PuntoDeVenta.accdb");
    let conexion = if ruta_bd.is_file() {
        Arc::new(ConexionAccess::con_ruta(&ruta_bd))
    } else {
        Arc::new(ConexionAccess::new())
    };

    let bd = Arc::new(
        BaseDatos::con_conexion(conexion).expect("No se pudo conectar por ODBC a PuntoDeVenta.accdb"),
    );
    let repo = Arc::new(RepositorioDatos::new(bd));

    if smoke_mode {
        struct NoopUi;
        impl UiDispatcher for NoopUi {
            fn ejecutar_js(&self, _script: String) {}
            fn solicitar_salir(&self) {}
        }
        let ctrl = Controlador::new(repo, vista_cargada.ids_encontrados, &raiz, Arc::new(NoopUi));
        let faltantes = ctrl.verificar_vista_xml();
        let (_, total_prods, _) = ctrl.estado_resumen_debug();
        println!(
            "SMOKE_TEST_OK raiz={} productos={} faltantes_xml={}",
            raiz.display(),
            total_prods,
            faltantes.len()
        );
        return;
    }

    let event_loop = EventLoopBuilder::<UserEvent>::with_user_event().build();
    let proxy = event_loop.create_proxy();

    let ui: Arc<dyn UiDispatcher> = Arc::new(TaoUiDispatcher {
        proxy: proxy.clone(),
    });
    let ctrl = Arc::new(Controlador::new(
        repo,
        vista_cargada.ids_encontrados,
        &raiz,
        ui,
    ));

    let window = WindowBuilder::new()
        .with_title("Punto de Venta - Papelería (Rust)")
        .with_inner_size(LogicalSize::new(1240.0, 790.0))
        .with_min_inner_size(LogicalSize::new(980.0, 650.0))
        .build(&event_loop)
        .expect("No se pudo crear la ventana principal");

    let html_bytes: Vec<u8> = vista_cargada.html.into_bytes();
    let raiz_proto = raiz.clone();
    let ctrl_ipc = Arc::clone(&ctrl);

    let webview = WebViewBuilder::new()
        .with_custom_protocol("app".into(), move |_webview_id, request| {
            servir_recurso_app(request.uri().path(), &html_bytes, &raiz_proto)
        })
        .with_url("app://localhost/")
        .with_ipc_handler(move |req| {
            let body = req.body().clone();
            let c = Arc::clone(&ctrl_ipc);
            c.manejar_mensaje_raw(&body);
        })
        .build(&window)
        .expect("No se pudo inicializar WebView2");

    // Hilo de reloj en vivo cada segundo (actualiza lblFechaHora en barra superior)
    let proxy_reloj = proxy.clone();
    thread::Builder::new()
        .name("reloj-pos".to_string())
        .spawn(move || loop {
            thread::sleep(Duration::from_secs(1));
            let ahora = Local::now().format("%d/%m/%Y %H:%M:%S").to_string();
            if proxy_reloj.send_event(UserEvent::RelojTick(ahora)).is_err() {
                break;
            }
        })
        .ok();

    event_loop.run(move |event, _, control_flow| {
        *control_flow = ControlFlow::Wait;
        match event {
            Event::WindowEvent {
                event: WindowEvent::CloseRequested,
                ..
            } => {
                *control_flow = ControlFlow::Exit;
            }
            Event::UserEvent(UserEvent::EjecutarJs(script)) => {
                let _ = webview.evaluate_script(&script);
            }
            Event::UserEvent(UserEvent::RelojTick(hora)) => {
                let js = format!(
                    "window.posUI && window.posUI.setText('lblFechaHora', {});",
                    serde_json::to_string(&hora).unwrap_or_else(|_| "\"\"".into())
                );
                let _ = webview.evaluate_script(&js);
            }
            Event::UserEvent(UserEvent::Salir) => {
                *control_flow = ControlFlow::Exit;
            }
            _ => {}
        }
    });
}

fn servir_recurso_app(
    uri_path: &str,
    html_bytes: &[u8],
    raiz: &Path,
) -> Response<Cow<'static, [u8]>> {
    if uri_path == "/" || uri_path.is_empty() || uri_path == "/index.html" {
        return Response::builder()
            .header("Content-Type", "text/html; charset=utf-8")
            .body(Cow::Owned(html_bytes.to_vec()))
            .unwrap();
    }

    let ruta_archivo = if let Some(rel) = uri_path.strip_prefix("/imagenes/") {
        sanitizar_relativo(&raiz.join("imagenes"), rel)
    } else if let Some(rel) = uri_path.strip_prefix("/vista-imagenes/") {
        sanitizar_relativo(
            &raiz.join("src").join("application").join("vista").join("imagenes"),
            rel,
        )
    } else if uri_path == "/reportes/logo_papeleria.png" {
        Some(raiz.join("reportes").join("logo_papeleria.png"))
    } else {
        None
    };

    if let Some(p) = ruta_archivo {
        if let Ok(bytes) = fs::read(&p) {
            return Response::builder()
                .header("Content-Type", mime_por_extension(&p))
                .body(Cow::Owned(bytes))
                .unwrap();
        }
    }

    Response::builder()
        .status(404)
        .header("Content-Type", "text/plain; charset=utf-8")
        .body(Cow::Borrowed(b"Recurso no encontrado".as_slice()))
        .unwrap()
}

fn sanitizar_relativo(base: &Path, rel: &str) -> Option<PathBuf> {
    let decoded = decodificar_porcentaje(rel);
    let mut ruta = base.to_path_buf();
    for seg in decoded.split('/') {
        if seg.is_empty() || seg == "." || seg == ".." {
            continue;
        }
        ruta.push(seg);
    }
    if ruta.is_file() {
        Some(ruta)
    } else {
        None
    }
}

fn decodificar_porcentaje(s: &str) -> String {
    let mut bytes = Vec::with_capacity(s.len());
    let raw = s.as_bytes();
    let mut i = 0;
    while i < raw.len() {
        if raw[i] == b'%' && i + 2 < raw.len() {
            if let Ok(hex_str) = std::str::from_utf8(&raw[i + 1..i + 3]) {
                if let Ok(val) = u8::from_str_radix(hex_str, 16) {
                    bytes.push(val);
                    i += 3;
                    continue;
                }
            }
        }
        bytes.push(raw[i]);
        i += 1;
    }
    String::from_utf8_lossy(&bytes).to_string()
}

fn mime_por_extension(p: &Path) -> &'static str {
    match p
        .extension()
        .and_then(|e| e.to_str())
        .map(|s| s.to_lowercase())
        .as_deref()
    {
        Some("png") => "image/png",
        Some("jpg") | Some("jpeg") => "image/jpeg",
        Some("webp") => "image/webp",
        Some("svg") => "image/svg+xml",
        Some("css") => "text/css",
        _ => "application/octet-stream",
    }
}
