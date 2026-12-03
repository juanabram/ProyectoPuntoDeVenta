use chrono::{Local, NaiveDateTime};
use serde::{Deserialize, Serialize};

// Registro de entradas, salidas y ajustes de stock
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MovimientoInventario {
    pub codigo: String,
    pub producto: String,
    pub categoria: String,
    pub existencias: i32,
    pub stock_minimo: i32,
    pub estado_alerta: String,
    pub ultimo_movimiento: String,
    pub tipo: String,
    pub cantidad: i32,
    pub existencias_previas: i32,
    pub motivo: String,
    pub fecha_hora: NaiveDateTime,
}

impl MovimientoInventario {
    #[allow(clippy::too_many_arguments)]
    pub fn new(
        codigo: impl Into<String>,
        producto: impl Into<String>,
        categoria: impl Into<String>,
        tipo: impl Into<String>,
        cantidad: i32,
        existencias_previas: i32,
        existencias_resultantes: i32,
        stock_minimo: i32,
        motivo: impl Into<String>,
        fecha_hora: NaiveDateTime,
    ) -> Self {
        let tipo_str = tipo.into();
        let mot_str = motivo.into();
        let tipo_final = if tipo_str.trim().is_empty() {
            Self::inferir_tipo(&mot_str)
        } else {
            tipo_str.trim().to_string()
        };
        let mot_final = if mot_str.trim().is_empty() {
            tipo_final.clone()
        } else {
            mot_str.trim().to_string()
        };
        let resumen = Self::formatear_resumen_movimiento(&tipo_final, &mot_final, fecha_hora);

        let mut mov = Self {
            codigo: codigo.into(),
            producto: producto.into(),
            categoria: categoria.into(),
            existencias: existencias_resultantes,
            stock_minimo,
            estado_alerta: String::new(),
            ultimo_movimiento: resumen,
            tipo: tipo_final,
            cantidad: cantidad.max(0),
            existencias_previas: existencias_previas.max(0),
            motivo: mot_final,
            fecha_hora,
        };
        mov.actualizar_alerta();
        mov
    }

    pub fn from_resumen(
        codigo: impl Into<String>,
        producto: impl Into<String>,
        categoria: impl Into<String>,
        existencias: i32,
        stock_minimo: i32,
        tipo_movimiento: impl Into<String>,
    ) -> Self {
        let tm = tipo_movimiento.into();
        Self::new(
            codigo,
            producto,
            categoria,
            Self::inferir_tipo(&tm),
            0,
            existencias,
            existencias,
            stock_minimo,
            tm,
            Local::now().naive_local(),
        )
    }

    fn inferir_tipo(detalle: &str) -> String {
        let lower = detalle.trim().to_lowercase();
        if lower.starts_with("entrada") {
            "Entrada".to_string()
        } else if lower.starts_with("salida") {
            "Salida".to_string()
        } else {
            "Ajuste".to_string()
        }
    }

    fn formatear_resumen_movimiento(
        tipo: &str,
        motivo: &str,
        fecha_hora: NaiveDateTime,
    ) -> String {
        let base_trim = motivo.trim();
        let mut base = if base_trim.is_empty() {
            tipo.to_string()
        } else {
            base_trim.to_string()
        };
        if !tipo.is_empty()
            && !base.to_lowercase().starts_with(&tipo.to_lowercase())
            && !base.eq_ignore_ascii_case("Consulta Existencias")
        {
            base = format!("{}: {}", tipo, base);
        }
        format!("{} ({})", base, fecha_hora.format("%d/%m/%Y %H:%M"))
    }

    pub fn actualizar_alerta(&mut self) {
        if self.existencias <= 0 {
            self.estado_alerta = "SIN STOCK".to_string();
        } else if self.existencias <= self.stock_minimo {
            self.estado_alerta = format!("CRÍTICO ({})", self.existencias);
        } else {
            self.estado_alerta = "NORMAL".to_string();
        }
    }
}
