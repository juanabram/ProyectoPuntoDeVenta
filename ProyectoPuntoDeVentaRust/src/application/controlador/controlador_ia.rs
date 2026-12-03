use std::sync::{Arc, Mutex};
use std::thread;

use serde::Serialize;

use super::controlador::UiDispatcher;
use super::vista_controlador::VistaControlador;
use crate::application::modelo::ia::ServicioInteligenciaNegocio;
use crate::application::modelo::item_venta::ItemVenta;

#[derive(Serialize)]
pub struct CeldaTabla {
    pub text: String,
    #[serde(skip_serializing_if = "is_false")]
    pub num: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub badge: Option<String>,
    #[serde(rename = "qtyInput", skip_serializing_if = "is_false")]
    pub qty_input: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub value: Option<i32>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub max: Option<i32>,
}

fn is_false(b: &bool) -> bool {
    !*b
}

impl CeldaTabla {
    pub fn texto(t: impl Into<String>) -> Self {
        Self {
            text: t.into(),
            num: false,
            badge: None,
            qty_input: false,
            value: None,
            max: None,
        }
    }

    pub fn num(t: impl Into<String>) -> Self {
        Self {
            text: t.into(),
            num: true,
            badge: None,
            qty_input: false,
            value: None,
            max: None,
        }
    }

    pub fn badge(t: impl Into<String>, cls: impl Into<String>) -> Self {
        Self {
            text: t.into(),
            num: false,
            badge: Some(cls.into()),
            qty_input: false,
            value: None,
            max: None,
        }
    }
}

#[derive(Serialize)]
pub struct FilaTabla {
    pub key: String,
    pub cells: Vec<CeldaTabla>,
}

// Controlador asincrono del modulo Asistente IA, chat y recomendaciones en vivo.
pub struct ControladorIA {
    servicio_ia: Arc<ServicioInteligenciaNegocio>,
    ui: Arc<dyn UiDispatcher>,
    chat_historial: Arc<Mutex<String>>,
}

impl ControladorIA {
    pub const MARCA_ANALISIS: &'static str = "\n\n--- ANÁLISIS INTELIGENTE IA ---\n";

    pub fn new(servicio_ia: Arc<ServicioInteligenciaNegocio>, ui: Arc<dyn UiDispatcher>) -> Self {
        let bienvenida = "Asistente POS listo. Pregunta sobre resurtido, ventas, devoluciones o cualquier artículo del catálogo.";
        Self {
            servicio_ia,
            ui,
            chat_historial: Arc::new(Mutex::new(bienvenida.to_string())),
        }
    }

    pub fn actualizar_estado_ia_async(&self) {
        let ia = Arc::clone(&self.servicio_ia);
        let ui = Arc::clone(&self.ui);
        thread::spawn(move || {
            let (online, desc) = ia.estado_motor_ia();
            let txt = if online {
                format!("Estado IA: En línea — {desc}")
            } else {
                format!("Estado IA: {desc}")
            };
            ui.ejecutar_js(VistaControlador::js_set_text("lblEstadoIA", &txt));
        });
    }

    pub fn analizar_abastecimiento_async(&self) {
        let ia = Arc::clone(&self.servicio_ia);
        let ui = Arc::clone(&self.ui);
        ui.ejecutar_js(format!(
            "{}{}",
            VistaControlador::js_set_disabled("btnAnalizarInventarioIA", true),
            VistaControlador::js_set_text("lblEstadoIA", "Analizando consumo y cobertura de inventario...")
        ));

        thread::spawn(move || {
            let mut scripts = Vec::new();
            match ia.analizar_abastecimiento() {
                Ok(preds) => {
                    let urg = preds.iter().filter(|p| p.prioridad == "URGENTE").count();
                    let pro = preds.iter().filter(|p| p.prioridad == "PRONTO").count();
                    let filas: Vec<FilaTabla> = preds
                        .into_iter()
                        .take(120)
                        .map(|p| {
                            let badge_cls = match p.prioridad.as_str() {
                                "URGENTE" => "badge-urgente",
                                "PRONTO" => "badge-pronto",
                                _ => "badge-estable",
                            };
                            FilaTabla {
                                key: p.codigo.clone(),
                                cells: vec![
                                    CeldaTabla::texto(p.codigo),
                                    CeldaTabla::texto(p.producto),
                                    CeldaTabla::num(p.stock.to_string()),
                                    CeldaTabla::num(p.minimo.to_string()),
                                    CeldaTabla::num(format!("{:.2}", p.venta_dia)),
                                    CeldaTabla::num(if p.sugerido > 0 {
                                        format!("+{} uds", p.sugerido)
                                    } else {
                                        "—".to_string()
                                    }),
                                    CeldaTabla::badge(p.prioridad, badge_cls),
                                ],
                            }
                        })
                        .collect();

                    scripts.push(VistaControlador::js_set_table_rows(
                        "tblReabastecimiento",
                        &filas,
                        None,
                        "Sin predicciones disponibles",
                    ));
                    scripts.push(VistaControlador::js_set_text(
                        "lblEstadoIA",
                        &format!("Análisis actualizado: {urg} urgente(s), {pro} pronto(s)"),
                    ));
                }
                Err(err) => {
                    scripts.push(VistaControlador::js_toast(
                        &format!("Error en análisis IA: {err}"),
                        "err",
                    ));
                }
            }
            scripts.push(VistaControlador::js_set_disabled("btnAnalizarInventarioIA", false));
            ui.ejecutar_js(scripts.join("\n"));
        });
    }

    pub fn generar_diagnostico_async(&self) {
        let ia = Arc::clone(&self.servicio_ia);
        let ui = Arc::clone(&self.ui);
        ui.ejecutar_js(format!(
            "{}{}",
            VistaControlador::js_set_disabled("btnGenerarDiagnosticoIA", true),
            VistaControlador::js_set_value("txtResumenIA", "Generando diagnóstico ejecutivo con métricas reales...")
        ));

        thread::spawn(move || {
            let mut scripts = Vec::new();
            match ia.generar_resumen_ejecutivo() {
                Ok(res) => scripts.push(VistaControlador::js_set_value("txtResumenIA", &res)),
                Err(e) => scripts.push(VistaControlador::js_set_value(
                    "txtResumenIA",
                    &format!("No se pudo generar el diagnóstico: {e}"),
                )),
            }
            scripts.push(VistaControlador::js_set_disabled("btnGenerarDiagnosticoIA", false));
            ui.ejecutar_js(scripts.join("\n"));
        });
    }

    pub fn enviar_consulta_chat_async(&self, pregunta: String) {
        let q = pregunta.trim().to_string();
        if q.is_empty() {
            return;
        }

        let historial_prev = {
            let mut guard = self.chat_historial.lock().unwrap();
            guard.push_str(&format!("\n\nTú: {q}"));
            guard.clone()
        };

        self.ui.ejecutar_js(format!(
            "{}{}{}",
            VistaControlador::js_set_value("txtPreguntaIA", ""),
            VistaControlador::js_set_value("txtChatHistorialIA", &format!("{historial_prev}\nAsistente: Analizando...")),
            VistaControlador::js_set_disabled("btnConsultarIA", true)
        ));

        let ia = Arc::clone(&self.servicio_ia);
        let ui = Arc::clone(&self.ui);
        let hist_arc = Arc::clone(&self.chat_historial);
        thread::spawn(move || {
            let resp_txt = ia.responder_consulta_chat(&q);
            let hist_nuevo = {
                let mut guard = hist_arc.lock().unwrap();
                guard.push_str(&format!("\nAsistente: {resp_txt}"));
                guard.clone()
            };
            ui.ejecutar_js(format!(
                "{}{}",
                VistaControlador::js_set_value("txtChatHistorialIA", &hist_nuevo),
                VistaControlador::js_set_disabled("btnConsultarIA", false)
            ));
        });
    }

    pub fn recomendar_carrito_async(&self, carrito: Vec<ItemVenta>) {
        if carrito.is_empty() {
            self.ui.ejecutar_js(VistaControlador::js_set_ai_chips::<crate::application::modelo::ia::SugerenciaProducto>(&[]));
            return;
        }
        let ia = Arc::clone(&self.servicio_ia);
        let ui = Arc::clone(&self.ui);
        thread::spawn(move || {
            let sugs = ia.recomendar_para_carrito(&carrito, 3);
            ui.ejecutar_js(VistaControlador::js_set_ai_chips(&sugs));
        });
    }

    pub fn analizar_reporte_async(
        &self,
        clave: String,
        titulo: String,
        detalles_base: String,
        filas_resumen: Vec<String>,
    ) {
        let ia = Arc::clone(&self.servicio_ia);
        let ui = Arc::clone(&self.ui);
        let base_sin_prev = detalles_base
            .split(Self::MARCA_ANALISIS)
            .next()
            .unwrap_or(&detalles_base)
            .to_string();

        ui.ejecutar_js(format!(
            "{}{}",
            VistaControlador::js_set_disabled("btnAnalizarReporteIA", true),
            VistaControlador::js_set_text("lblEstadoReporte", "Analizando reporte con IA...")
        ));

        thread::spawn(move || {
            let analisis = ia.analizar_reporte_seleccionado(&clave, &titulo, &filas_resumen);
            let nuevo_detalle = format!("{base_sin_prev}{}{analisis}", Self::MARCA_ANALISIS);
            ui.ejecutar_js(format!(
                "{}{}{}",
                VistaControlador::js_set_value("txtDetallesReporte", &nuevo_detalle),
                VistaControlador::js_set_text("lblEstadoReporte", "Análisis IA completado."),
                VistaControlador::js_set_disabled("btnAnalizarReporteIA", false)
            ));
        });
    }

    pub fn historial_inicial(&self) -> String {
        self.chat_historial.lock().unwrap().clone()
    }
}
