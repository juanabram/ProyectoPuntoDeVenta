use chrono::{Local, NaiveDateTime};
use serde::{Deserialize, Serialize};

use super::item_devolucion::ItemDevolucion;
use super::operacion_comercial::OperacionComercial;

// Comprobante de devolucion y reembolso
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Devolucion {
    pub folio_devolucion: String,
    pub folio_venta_original: String,
    pub fecha_hora: NaiveDateTime,
    pub motivo: String,
    pub reintegrar_inventario: bool,
    pub total_reembolso: f64,
    pub items: Vec<ItemDevolucion>,
}

impl Devolucion {
    pub fn new(
        folio_devolucion: impl Into<String>,
        folio_venta_original: impl Into<String>,
        motivo: impl Into<String>,
        reintegrar_inventario: bool,
        total_reembolso: f64,
        items: Vec<ItemDevolucion>,
    ) -> Self {
        Self {
            folio_devolucion: folio_devolucion.into(),
            folio_venta_original: folio_venta_original.into(),
            fecha_hora: Local::now().naive_local(),
            motivo: motivo.into(),
            reintegrar_inventario,
            total_reembolso,
            items,
        }
    }
}

impl OperacionComercial for Devolucion {
    fn get_tipo_operacion(&self) -> &'static str {
        "DEVOLUCIÓN"
    }

    fn generar_resumen(&self) -> String {
        format!(
            "{} {} (Ticket {}) | {} artículo(s) | Reembolso: ${:.2}",
            self.get_tipo_operacion(),
            self.folio_devolucion,
            self.folio_venta_original,
            self.items.len(),
            self.total_reembolso
        )
    }

    fn get_folio(&self) -> &str {
        &self.folio_devolucion
    }

    fn get_fecha_hora(&self) -> NaiveDateTime {
        self.fecha_hora
    }

    fn get_total(&self) -> f64 {
        self.total_reembolso
    }
}
