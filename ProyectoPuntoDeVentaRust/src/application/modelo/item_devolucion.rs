use serde::{Deserialize, Serialize};

// Fila de articulo en la tabla de devoluciones
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ItemDevolucion {
    pub codigo: String,
    pub descripcion: String,
    pub precio: f64,
    pub precio_exacto: f64,
    pub cant_comprada: i32,
    pub cant_ya_devuelta: i32,
    pub cant_devolver: i32,
    pub cant_disponible: i32,
    pub subtotal_reembolso: f64,
}

impl ItemDevolucion {
    pub fn new(
        codigo: impl Into<String>,
        descripcion: impl Into<String>,
        precio_unitario_reembolso: f64,
        cant_comprada: i32,
        cant_ya_devuelta: i32,
        cant_devolver: i32,
    ) -> Self {
        let exacto = precio_unitario_reembolso.max(0.0);
        let ya_dev = cant_ya_devuelta.max(0);
        let disp = (cant_comprada - ya_dev).max(0);
        let mut item = Self {
            codigo: codigo.into(),
            descripcion: descripcion.into(),
            precio: Self::redondear_moneda(exacto),
            precio_exacto: exacto,
            cant_comprada,
            cant_ya_devuelta: ya_dev,
            cant_devolver,
            cant_disponible: disp,
            subtotal_reembolso: 0.0,
        };
        item.recalcular_reembolso();
        item
    }

    pub fn redondear_moneda(valor: f64) -> f64 {
        (valor * 100.0).round() / 100.0
    }

    pub fn recalcular_reembolso(&mut self) {
        self.cant_disponible = (self.cant_comprada - self.cant_ya_devuelta).max(0);
        self.subtotal_reembolso =
            Self::redondear_moneda(self.precio_exacto * f64::from(self.cant_devolver));
    }

    pub fn set_cant_devolver(&mut self, valor: i32) {
        self.cant_devolver = valor;
        self.recalcular_reembolso();
    }
}
