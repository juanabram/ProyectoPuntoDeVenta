use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

use serde::{Deserialize, Serialize};

// Cliente local de Ollama (por defecto http://localhost:11434 con qwen3.5:2b).
// Si Ollama no esta activo o falla, devuelve None para usar el motor local.
pub struct ClienteOllama {
    host: String,
    modelo: String,
    cache_ping: Mutex<Option<(bool, Instant)>>,
}

#[derive(Serialize)]
struct ChatMensaje<'a> {
    role: &'a str,
    content: &'a str,
}

#[derive(Serialize)]
struct ChatOptions {
    temperature: f32,
    num_predict: i32,
    num_ctx: i32,
}

#[derive(Serialize)]
struct ChatRequest<'a> {
    model: &'a str,
    stream: bool,
    think: bool,
    options: ChatOptions,
    messages: Vec<ChatMensaje<'a>>,
}

#[derive(Deserialize)]
struct ChatResponse {
    message: Option<ChatResponseMsg>,
    response: Option<String>,
}

#[derive(Deserialize)]
struct ChatResponseMsg {
    content: Option<String>,
}

fn agente_http() -> &'static ureq::Agent {
    static AGENTE: OnceLock<ureq::Agent> = OnceLock::new();
    AGENTE.get_or_init(|| {
        ureq::AgentBuilder::new()
            .timeout_connect(Duration::from_secs(2))
            .timeout_read(Duration::from_secs(45))
            .build()
    })
}

impl ClienteOllama {
    pub const MODELO_DEFECTO: &'static str = "qwen3.5:2b";
    const HOST_DEFECTO: &'static str = "http://localhost:11434";
    const VIGENCIA_PING_SEGS: u64 = 10;

    pub fn new() -> Self {
        let host = Self::entorno("OLLAMA_HOST", Self::HOST_DEFECTO);
        let modelo = Self::entorno("OLLAMA_MODEL", Self::MODELO_DEFECTO);
        Self::con_config(&host, &modelo)
    }

    pub fn con_config(host: &str, modelo: &str) -> Self {
        let mut h = host.trim().to_string();
        if !h.starts_with("http") {
            h = format!("http://{}", h);
        }
        while h.ends_with('/') {
            h.pop();
        }
        Self {
            host: h,
            modelo: modelo.trim().to_string(),
            cache_ping: Mutex::new(None),
        }
    }

    fn entorno(nombre: &str, defecto: &str) -> String {
        match std::env::var(nombre) {
            Ok(v) if !v.trim().is_empty() => v.trim().to_string(),
            _ => defecto.to_string(),
        }
    }

    pub fn get_proveedor(&self) -> String {
        format!("Ollama ({})", self.modelo)
    }

    pub fn esta_disponible(&self) -> bool {
        if let Ok(guard) = self.cache_ping.lock() {
            if let Some((activo, instante)) = *guard {
                if instante.elapsed() < Duration::from_secs(Self::VIGENCIA_PING_SEGS) {
                    return activo;
                }
            }
        }

        let url = format!("{}/api/tags", self.host);
        let activo = agente_http()
            .get(&url)
            .timeout(Duration::from_secs(2))
            .call()
            .map(|r| (200..300).contains(&r.status()))
            .unwrap_or(false);

        if let Ok(mut guard) = self.cache_ping.lock() {
            *guard = Some((activo, Instant::now()));
        }
        activo
    }

    pub fn generar(&self, instruccion_sistema: &str, mensaje_usuario: &str) -> Option<String> {
        if mensaje_usuario.trim().is_empty() || !self.esta_disponible() {
            return None;
        }
        let url = format!("{}/api/chat", self.host);
        let cuerpo = ChatRequest {
            model: &self.modelo,
            stream: false,
            think: false,
            options: ChatOptions {
                temperature: 0.3,
                num_predict: 700,
                num_ctx: 4096,
            },
            messages: vec![
                ChatMensaje {
                    role: "system",
                    content: instruccion_sistema,
                },
                ChatMensaje {
                    role: "user",
                    content: mensaje_usuario,
                },
            ],
        };

        let json_body = serde_json::to_string(&cuerpo).ok()?;
        let resp = agente_http()
            .post(&url)
            .set("Content-Type", "application/json")
            .send_string(&json_body)
            .ok()?;

        if !(200..300).contains(&resp.status()) {
            return None;
        }
        let body = resp.into_string().ok()?;
        let parsed: ChatResponse = serde_json::from_str(&body).ok()?;
        let contenido = parsed
            .message
            .and_then(|m| m.content)
            .or(parsed.response)?;
        let limpio = contenido.trim().to_string();
        if limpio.is_empty() {
            None
        } else {
            Some(limpio)
        }
    }
}

impl Default for ClienteOllama {
    fn default() -> Self {
        Self::new()
    }
}
