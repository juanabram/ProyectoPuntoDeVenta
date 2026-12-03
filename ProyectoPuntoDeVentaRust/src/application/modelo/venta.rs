use chrono::{Local, NaiveDateTime};
use serde::{Deserialize, Serialize};

use super::item_venta::ItemVenta;
use super::operacion_comercial::OperacionComercial;

// Venta registrada con sus totales y articulos
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Venta {
    pub folio: String,
    pub fecha_hora: NaiveDateTime,
    pub cajero: String,
    pub items: Vec<ItemVenta>,
    pub subtotal: f64,
    pub descuento_total: f64,
    pub iva: f64,
    pub total: f64,
    pub metodo_pago: String,
    pub paga_con: f64,
    pub cambio: f64,
}

impl Venta {
    #[allow(clippy::too_many_arguments)]
    pub fn new(
        folio: impl Into<String>,
        cajero: impl Into<String>,
        items: Vec<ItemVenta>,
        subtotal: f64,
        descuento_total: f64,
        iva: f64,
        total: f64,
        metodo_pago: impl Into<String>,
        paga_con: f64,
        cambio: f64,
    ) -> Self {
        Self {
            folio: folio.into(),
            fecha_hora: Local::now().naive_local(),
            cajero: cajero.into(),
            items,
            subtotal,
            descuento_total,
            iva,
            total,
            metodo_pago: metodo_pago.into(),
            paga_con,
            cambio,
        }
    }
}

impl OperacionComercial for Venta {
    fn get_tipo_operacion(&self) -> &'static str {
        "VENTA"
    }

    fn generar_resumen(&self) -> String {
        format!(
            "{} {} | {} artículo(s) | Pago: {} | Total: ${:.2}",
            self.get_tipo_operacion(),
            self.folio,
            self.items.len(),
            self.metodo_pago,
            self.total
        )
    }

    fn get_folio(&self) -> &str {
        &self.folio
    }

    fn get_fecha_hora(&self) -> NaiveDateTime {
        self.fecha_hora
    }

    fn get_total(&self) -> f64 {
        self.total
    }
}
