use std::collections::{HashMap, HashSet};
use std::sync::Arc;

use chrono::Local;
use serde::{Deserialize, Serialize};

use super::cliente_ollama::ClienteOllama;
use crate::application::modelo::datos::repositorio_datos::{normalizar_texto, RepositorioDatos};
use crate::application::modelo::item_venta::ItemVenta;
use crate::application::modelo::producto::Producto;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PrediccionAbastecimiento {
    pub codigo: String,
    pub producto: String,
    pub categoria: String,
    pub stock: i32,
    pub minimo: i32,
    pub venta_dia: f64,
    pub dias_cobertura: i32,
    pub sugerido: i32,
    pub prioridad: String,
    pub motivo: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SugerenciaProducto {
    pub codigo: String,
    pub nombre: String,
    pub categoria: String,
    pub precio: f64,
    pub stock: i32,
    pub confianza: f64,
    pub razon: String,
}

// Reglas de afinidad semantica para papelería cuando el historial aun es reducido
const AFINIDAD_CATEGORIAS: &[(&str, &[&str])] = &[
    ("cuadernos", &["escritura", "boligrafos", "plumas", "marcatextos", "carpetas"]),
    ("escritura", &["cuadernos", "libretas", "correctores", "borradores", "papel"]),
    ("papel", &["toner", "cartuchos", "carpetas", "folders", "engrapadoras", "adhesivos"]),
    ("arte", &["pinturas", "pinceles", "cartulina", "adhesivos", "tijeras"]),
    ("manualidades", &["adhesivos", "pegamentos", "papel", "tijeras", "listones"]),
    ("oficina", &["organizacion", "carpetas", "clips", "grapas", "notas", "escritura"]),
    ("geometria", &["cuadernos", "lapices", "borradores", "colores"]),
    ("mochilas", &["estuches", "loncheras", "cuadernos", "escritura"]),
    ("calculadoras", &["cuadernos", "escritura", "geometria", "pilas"]),
];

// Motor hibrido de analitica comercial, pronostico de demanda y recomendaciones IA.
pub struct ServicioInteligenciaNegocio {
    repo: Arc<RepositorioDatos>,
    ollama: Arc<ClienteOllama>,
}

impl ServicioInteligenciaNegocio {
    pub fn new(repo: Arc<RepositorioDatos>, ollama: Arc<ClienteOllama>) -> Self {
        Self { repo, ollama }
    }

    pub fn estado_motor_ia(&self) -> (bool, String) {
        if self.ollama.esta_disponible() {
            (true, self.ollama.get_proveedor())
        } else {
            (false, "Motor Local (Heurístico Estadístico)".to_string())
        }
    }

    pub fn analizar_abastecimiento(&self) -> Result<Vec<PrediccionAbastecimiento>, String> {
        let productos = self.repo.listar_productos_activos()?;
        let ventas = self.repo.listar_ventas()?;
        let movimientos = self.repo.listar_historial_movimientos()?;

        let ahora = Local::now().naive_local();
        let mut consumo_por_codigo: HashMap<String, f64> = HashMap::new();
        let mut dias_observados = 14.0_f64;

        if let Some(primera_fecha) = ventas.iter().map(|v| v.fecha_hora).min() {
            let diff = (ahora - primera_fecha).num_days().max(1) as f64;
            dias_observados = diff.clamp(1.0, 30.0);
        }

        for v in &ventas {
            let edad_dias = (ahora - v.fecha_hora).num_days().max(0) as f64;
            if edad_dias <= 30.0 {
                // Mayor peso a ventas recientes
                let peso = if edad_dias <= 7.0 { 1.35 } else { 1.0 };
                for item in &v.items {
                    *consumo_por_codigo.entry(item.codigo.clone()).or_insert(0.0) +=
                        f64::from(item.cantidad) * peso;
                }
            }
        }

        for m in &movimientos {
            if m.tipo.eq_ignore_ascii_case("Salida")
                && !m.motivo.to_lowercase().starts_with("venta ")
            {
                *consumo_por_codigo.entry(m.codigo.clone()).or_insert(0.0) +=
                    f64::from(m.cantidad) * 0.5;
            }
        }

        let mut predicciones = Vec::with_capacity(productos.len());
        for p in productos {
            if p.codigo.to_uppercase().starts_with("SRV-") {
                continue;
            }
            let total_ponderado = consumo_por_codigo.get(&p.codigo).copied().unwrap_or(0.0);
            let mut venta_dia = if total_ponderado > 0.0 {
                (total_ponderado / dias_observados * 100.0).round() / 100.0
            } else {
                // Estimacion base proporcional al punto de reorden para catalogo inicial sin historial de ventas
                let base = (f64::from(p.stock_minimo.max(2)) / 14.0 * 100.0).round() / 100.0;
                base.max(0.15)
            };
            venta_dia = venta_dia.max(0.05);

            let dias_cobertura = if p.stock <= 0 {
                0
            } else {
                (f64::from(p.stock) / venta_dia).round().clamp(0.0, 999.0) as i32
            };

            let umbral_pronto = ((f64::from(p.stock_minimo) * 1.4).ceil() as i32).max(p.stock_minimo + 2);
            let (prioridad, motivo) = if p.stock <= 0 {
                ("URGENTE".to_string(), "Producto agotado (0 existencias)".to_string())
            } else if p.stock <= p.stock_minimo || dias_cobertura <= 3 {
                (
                    "URGENTE".to_string(),
                    format!("Stock ({}) en nivel crítico <= mínimo ({})", p.stock, p.stock_minimo),
                )
            } else if p.stock <= umbral_pronto || dias_cobertura <= 7 {
                (
                    "PRONTO".to_string(),
                    format!("Cobertura estimada ~{} día(s)", dias_cobertura),
                )
            } else {
                ("ESTABLE".to_string(), "Existencias saludables".to_string())
            };

            let sugerido = if prioridad == "ESTABLE" {
                0
            } else {
                let meta_dias = (venta_dia * 14.0).ceil() as i32;
                let meta_minimo = (p.stock_minimo * 2).max(p.stock_minimo + 6);
                let objetivo = meta_dias.max(meta_minimo);
                (objetivo - p.stock).max(1)
            };

            predicciones.push(PrediccionAbastecimiento {
                codigo: p.codigo,
                producto: p.nombre,
                categoria: p.categoria,
                stock: p.stock,
                minimo: p.stock_minimo,
                venta_dia,
                dias_cobertura,
                sugerido,
                prioridad,
                motivo,
            });
        }

        predicciones.sort_by(|a, b| {
            let r_a = ranking_prioridad(&a.prioridad);
            let r_b = ranking_prioridad(&b.prioridad);
            r_a.cmp(&r_b)
                .then_with(|| (a.stock - a.minimo).cmp(&(b.stock - b.minimo)))
                .then_with(|| b.sugerido.cmp(&a.sugerido))
        });

        Ok(predicciones)
    }

    pub fn generar_resumen_ejecutivo(&self) -> Result<String, String> {
        let contexto = self.construir_contexto_tienda()?;
        let sistema = "Eres el analista comercial experto de una papelería y centro de copiado. \
            Responde en español claro, directo y accionable con viñetas cortas basadas exclusivamente \
            en las métricas proporcionadas. No inventes cifras.";
        let prompt = format!(
            "Con base en estos datos reales de la tienda, redacta un diagnóstico ejecutivo en 3 secciones breves \
            (1. Salud del Inventario, 2. Desempeño de Ventas y Devoluciones, 3. Tres acciones recomendadas hoy):\n\n{}",
            contexto
        );

        if let Some(resp) = self.ollama.generar(sistema, &prompt) {
            return Ok(format!(
                "[Generado con {}]\n\n{}",
                self.ollama.get_proveedor(),
                resp
            ));
        }

        self.generar_resumen_local()
    }

    pub fn recomendar_para_carrito(
        &self,
        carrito: &[ItemVenta],
        max_sugerencias: usize,
    ) -> Vec<SugerenciaProducto> {
        if carrito.is_empty() || max_sugerencias == 0 {
            return Vec::new();
        }
        let Ok(productos) = self.repo.listar_productos_activos() else {
            return Vec::new();
        };
        let ventas = self.repo.listar_ventas().unwrap_or_default();

        let codigos_en_carrito: HashSet<String> =
            carrito.iter().map(|i| i.codigo.to_uppercase()).collect();
        let prod_por_cod: HashMap<String, &Producto> = productos
            .iter()
            .map(|p| (p.codigo.to_uppercase(), p))
            .collect();

        let mut puntajes: HashMap<String, (f64, String)> = HashMap::new();

        // 1. Regla de co-ocurrencia historica (Market Basket)
        for v in &ventas {
            let cods_ticket: HashSet<String> =
                v.items.iter().map(|i| i.codigo.to_uppercase()).collect();
            let coinciden = cods_ticket
                .iter()
                .filter(|c| codigos_en_carrito.contains(*c))
                .count();
            if coinciden > 0 {
                for cand in cods_ticket {
                    if !codigos_en_carrito.contains(&cand) {
                        let entry = puntajes
                            .entry(cand)
                            .or_insert_with(|| (0.0, "Frecuentemente comprado junto".to_string()));
                        entry.0 += 3.0 * coinciden as f64;
                    }
                }
            }
        }

        // 2. Afinidad de categorias del dominio papelero
        let mut categorias_afines: Vec<(String, String)> = Vec::new();
        for item in carrito {
            let cat_origen = prod_por_cod
                .get(&item.codigo.to_uppercase())
                .map(|p| p.categoria.clone())
                .unwrap_or_else(|| item.descripcion.clone());
            let cat_norm = normalizar_texto(&cat_origen);
            for (clave, destinos) in AFINIDAD_CATEGORIAS {
                if cat_norm.contains(clave) {
                    for dest in *destinos {
                        categorias_afines.push(((*dest).to_string(), cat_origen.clone()));
                    }
                }
            }
        }

        for p in &productos {
            if p.stock <= 0 {
                continue;
            }
            let cod_up = p.codigo.to_uppercase();
            if codigos_en_carrito.contains(&cod_up) || cod_up.starts_with("SRV-") {
                continue;
            }
            let hay_txt = normalizar_texto(&format!("{} {} {}", p.categoria, p.subcategoria, p.nombre));
            for (dest_kw, cat_orig) in &categorias_afines {
                if hay_txt.contains(dest_kw) {
                    let entry = puntajes.entry(cod_up.clone()).or_insert_with(|| {
                        (0.0, format!("Complementa artículos de {}", cat_orig))
                    });
                    entry.0 += 1.5;
                    break;
                }
            }
        }

        let mut sugerencias: Vec<SugerenciaProducto> = puntajes
            .into_iter()
            .filter_map(|(cod_up, (score, razon))| {
                let p = prod_por_cod.get(&cod_up)?;
                if p.stock <= 0 {
                    return None;
                }
                Some(SugerenciaProducto {
                    codigo: p.codigo.clone(),
                    nombre: p.nombre.clone(),
                    categoria: p.categoria.clone(),
                    precio: p.precio,
                    stock: p.stock,
                    confianza: score,
                    razon,
                })
            })
            .collect();

        sugerencias.sort_by(|a, b| {
            b.confianza
                .partial_cmp(&a.confianza)
                .unwrap_or(std::cmp::Ordering::Equal)
                .then_with(|| b.stock.cmp(&a.stock))
        });
        sugerencias.truncate(max_sugerencias);
        sugerencias
    }

    pub fn responder_consulta_chat(&self, pregunta: &str) -> String {
        let q = pregunta.trim();
        if q.is_empty() {
            return "Escribe una consulta sobre inventario, ventas o recomendaciones.".to_string();
        }

        let contexto = self.construir_contexto_tienda().unwrap_or_default();
        let catalogo_filtrado = self.buscar_menciones_en_catalogo(q);

        if self.ollama.esta_disponible() {
            let sistema = "Eres el asistente inteligente de un Punto de Venta de Papelería. \
                Contesta de manera breve, precisa y en español usando únicamente los datos reales proporcionados.";
            let mensaje = if catalogo_filtrado.is_empty() {
                format!("Datos actuales del negocio:\n{}\n\nPregunta del usuario: {}", contexto, q)
            } else {
                format!(
                    "Datos actuales del negocio:\n{}\n\nCoincidencias en catálogo:\n{}\n\nPregunta: {}",
                    contexto, catalogo_filtrado, q
                )
            };
            if let Some(resp) = self.ollama.generar(sistema, &mensaje) {
                return resp;
            }
        }

        self.responder_local(q, &catalogo_filtrado)
    }

    pub fn analizar_reporte_seleccionado(
        &self,
        clave_reporte: &str,
        titulo: &str,
        filas_texto: &[String],
    ) -> String {
        let mut muestra = String::new();
        for (idx, f) in filas_texto.iter().take(25).enumerate() {
            muestra.push_str(&format!("{}. {}\n", idx + 1, f));
        }
        if muestra.is_empty() {
            muestra = "El reporte actual no devolvió filas en el rango seleccionado.".to_string();
        }

        if self.ollama.esta_disponible() {
            let sistema = "Eres analista financiero y operativo de una papelería. Resume hallazgos clave y acciones sugeridas en español.";
            let prompt = format!(
                "Analiza el reporte «{}» ({}):\n{}\nIndica 3 conclusiones concretas y 2 recomendaciones.",
                titulo, clave_reporte, muestra
            );
            if let Some(resp) = self.ollama.generar(sistema, &prompt) {
                return format!("[Análisis IA - {}]\n\n{}", self.ollama.get_proveedor(), resp);
            }
        }

        let total_filas = filas_texto.len();
        let preview_lines: Vec<&str> = filas_texto.iter().take(5).map(String::as_str).collect();
        format!(
            "[Análisis Local del Reporte: {}]\n\
            • Plantilla analizada: {}\n\
            • Registros evaluados: {}\n\
            • Primeros registros destacados:\n  - {}\n\n\
            Recomendación: Verifique los registros con menor margen/existencia y exporte a PDF para respaldo gerencial.",
            titulo,
            clave_reporte,
            total_filas,
            if preview_lines.is_empty() {
                "Sin filas para mostrar".to_string()
            } else {
                preview_lines.join("\n  - ")
            }
        )
    }

    fn construir_contexto_tienda(&self) -> Result<String, String> {
        let prods = self.repo.listar_productos_activos()?;
        let ventas = self.repo.listar_ventas()?;
        let devs = self.repo.listar_devoluciones()?;

        let valor_inv: f64 = prods.iter().map(|p| p.precio * f64::from(p.stock.max(0))).sum();
        let bajo_stock: Vec<&Producto> = prods.iter().filter(|p| p.is_bajo_stock()).collect();
        let sin_stock = prods.iter().filter(|p| p.stock <= 0).count();

        let total_ingresos: f64 = ventas.iter().map(|v| v.total).sum();
        let total_reembolsos: f64 = devs.iter().map(|d| d.total_reembolso).sum();
        let ticket_prom = if ventas.is_empty() {
            0.0
        } else {
            total_ingresos / ventas.len() as f64
        };

        let mut unidades_vendidas: HashMap<String, (String, i32, f64)> = HashMap::new();
        for v in &ventas {
            for i in &v.items {
                let entry = unidades_vendidas
                    .entry(i.codigo.clone())
                    .or_insert_with(|| (i.descripcion.clone(), 0, 0.0));
                entry.1 += i.cantidad;
                entry.2 += i.importe;
            }
        }
        let mut top: Vec<(String, i32, f64)> = unidades_vendidas.into_values().collect();
        top.sort_by(|a, b| b.1.cmp(&a.1));

        let mut s = format!(
            "- Productos activos: {} | Valor inventario: ${:.2}\n\
             - Alertas de bajo stock: {} (de ellos {} en 0 unidades)\n\
             - Ventas acumuladas: {} | Ingresos brutos: ${:.2} | Ticket promedio: ${:.2}\n\
             - Devoluciones: {} | Total reembolsado: ${:.2} | Neto: ${:.2}\n",
            prods.len(),
            valor_inv,
            bajo_stock.len(),
            sin_stock,
            ventas.len(),
            total_ingresos,
            ticket_prom,
            devs.len(),
            total_reembolsos,
            total_ingresos - total_reembolsos
        );

        if !bajo_stock.is_empty() {
            s.push_str("- Productos prioritarios a resurtir:\n");
            for p in bajo_stock.iter().take(6) {
                s.push_str(&format!(
                    "  * [{}] {} (Stock: {}, Mínimo: {})\n",
                    p.codigo, p.nombre, p.stock, p.stock_minimo
                ));
            }
        }
        if !top.is_empty() {
            s.push_str("- Top productos más vendidos:\n");
            for (nom, cant, imp) in top.iter().take(5) {
                s.push_str(&format!("  * {} — {} uds (${:.2})\n", nom, cant, imp));
            }
        }
        Ok(s)
    }

    fn generar_resumen_local(&self) -> Result<String, String> {
        let prods = self.repo.listar_productos_activos()?;
        let preds = self.analizar_abastecimiento()?;
        let ventas = self.repo.listar_ventas()?;
        let devs = self.repo.listar_devoluciones()?;

        let urgentes: Vec<&PrediccionAbastecimiento> =
            preds.iter().filter(|p| p.prioridad == "URGENTE").collect();
        let prontos: Vec<&PrediccionAbastecimiento> =
            preds.iter().filter(|p| p.prioridad == "PRONTO").collect();
        let valor_inv: f64 = prods.iter().map(|p| p.precio * f64::from(p.stock.max(0))).sum();
        let ingresos: f64 = ventas.iter().map(|v| v.total).sum();
        let reembolsos: f64 = devs.iter().map(|d| d.total_reembolso).sum();

        let mut txt = format!(
            "[Diagnóstico Ejecutivo Local]\n\
            1. INVENTARIO ({} artículos activos | Valor ${:.2}):\n\
               • {} producto(s) con prioridad URGENTE de resurtido.\n\
               • {} producto(s) con reposición PRONTO sugerida.\n\n",
            prods.len(),
            valor_inv,
            urgentes.len(),
            prontos.len()
        );

        if !urgentes.is_empty() {
            txt.push_str("   Artículos críticos principales:\n");
            for u in urgentes.iter().take(5) {
                txt.push_str(&format!(
                    "   - {} ({}): Stock {}, Mín {}, Pedir +{} uds\n",
                    u.producto, u.codigo, u.stock, u.minimo, u.sugerido
                ));
            }
            txt.push('\n');
        }

        txt.push_str(&format!(
            "2. VENTAS Y DEVOLUCIONES:\n\
               • Tickets emitidos: {} | Ingresos: ${:.2}\n\
               • Devoluciones: {} | Reembolsos: ${:.2} | Neto: ${:.2}\n\n\
            3. RECOMENDACIONES INMEDIATAS:\n\
               • Priorice la orden de compra para los {} artículos URGENTES.\n\
               • Mantenga activos los combos de servicios rápidos y venta cruzada en caja.",
            ventas.len(),
            ingresos,
            devs.len(),
            reembolsos,
            ingresos - reembolsos,
            urgentes.len()
        ));

        Ok(txt)
    }

    fn buscar_menciones_en_catalogo(&self, pregunta: &str) -> String {
        let Ok(prods) = self.repo.listar_todos_productos() else {
            return String::new();
        };
        let norm_q = normalizar_texto(pregunta);
        let tokens: Vec<&str> = norm_q
            .split_whitespace()
            .filter(|w| w.len() >= 3)
            .collect();
        if tokens.is_empty() {
            return String::new();
        }
        let mut coincidencias = Vec::new();
        for p in &prods {
            let txt = normalizar_texto(&format!("{} {} {} {}", p.codigo, p.nombre, p.categoria, p.subcategoria));
            let score = tokens.iter().filter(|t| txt.contains(**t)).count();
            if score > 0 {
                coincidencias.push((score, p));
            }
        }
        coincidencias.sort_by(|a, b| b.0.cmp(&a.0));
        coincidencias
            .into_iter()
            .take(5)
            .map(|(_, p)| {
                format!(
                    "- [{}] {} ({}) | Precio: ${:.2} | Stock: {} (Mín: {})",
                    p.codigo, p.nombre, p.categoria, p.precio, p.stock, p.stock_minimo
                )
            })
            .collect::<Vec<_>>()
            .join("\n")
    }

    fn responder_local(&self, pregunta: &str, menciones: &str) -> String {
        let q = normalizar_texto(pregunta);

        if q.contains("resurtir") || q.contains("reabastecer") || q.contains("bajo stock") || q.contains("agotad") {
            if let Ok(preds) = self.analizar_abastecimiento() {
                let criticos: Vec<_> = preds.into_iter().filter(|p| p.prioridad != "ESTABLE").take(8).collect();
                if criticos.is_empty() {
                    return "Todo el inventario se encuentra en nivel ESTABLE respecto a su mínimo configurado.".to_string();
                }
                let lines: Vec<String> = criticos
                    .iter()
                    .map(|c| {
                        format!(
                            "• [{}] {} ({}) — Stock: {}/{} | Pedir: +{} uds",
                            c.prioridad, c.producto, c.codigo, c.stock, c.minimo, c.sugerido
                        )
                    })
                    .collect();
                return format!("Artículos sugeridos para resurtir hoy:\n{}", lines.join("\n"));
            }
        }

        if q.contains("mas vendido") || q.contains("top") || q.contains("popular") {
            let ventas = self.repo.listar_ventas().unwrap_or_default();
            if ventas.is_empty() {
                return "Aún no hay ventas registradas en el historial. En cuanto realices los primeros cobros en caja aparecerá el ranking de más vendidos.".to_string();
            }
            let mut conteo: HashMap<String, (String, i32, f64)> = HashMap::new();
            for v in ventas {
                for i in v.items {
                    let e = conteo.entry(i.codigo).or_insert((i.descripcion, 0, 0.0));
                    e.1 += i.cantidad;
                    e.2 += i.importe;
                }
            }
            let mut top: Vec<_> = conteo.into_values().collect();
            top.sort_by(|a, b| b.1.cmp(&a.1));
            let lines: Vec<String> = top
                .into_iter()
                .take(5)
                .enumerate()
                .map(|(idx, (nom, u, imp))| format!("{}. {} — {} unidades (${:.2})", idx + 1, nom, u, imp))
                .collect();
            return format!("Productos más vendidos:\n{}", lines.join("\n"));
        }

        if q.contains("resumen") || q.contains("venta") || q.contains("ingreso") || q.contains("hoy") || q.contains("devolucion") {
            return self
                .generar_resumen_local()
                .unwrap_or_else(|e| format!("No se pudo calcular el resumen: {e}"));
        }

        if !menciones.is_empty() {
            return format!("Artículos encontrados en el catálogo:\n{}", menciones);
        }

        self.generar_resumen_local()
            .unwrap_or_else(|_| "Consulta procesada. Prueba preguntar por resurtido, ventas o un artículo específico.".to_string())
    }
}

fn ranking_prioridad(p: &str) -> u8 {
    match p {
        "URGENTE" => 0,
        "PRONTO" => 1,
        _ => 2,
    }
}
