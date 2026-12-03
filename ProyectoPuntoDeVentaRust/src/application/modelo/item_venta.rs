use serde::{Deserialize, Serialize};

// Fila de producto en el carrito de venta
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ItemVenta {
    pub numero: i32,
    pub codigo: String,
    pub descripcion: String,
    pub precio: f64,
    pub cantidad: i32,
    pub descuento: f64,
    pub importe: f64,
}

impl ItemVenta {
    pub fn new(
        numero: i32,
        codigo: impl Into<String>,
        descripcion: impl Into<String>,
        precio: f64,
        cantidad: i32,
        descuento: f64,
    ) -> Self {
        let mut item = Self {
            numero,
            codigo: codigo.into(),
            descripcion: descripcion.into(),
            precio: Self::redondear_moneda(precio),
            cantidad,
            descuento: Self::redondear_moneda(descuento),
            importe: 0.0,
        };
        item.recalcular_importe();
        item
    }

    pub fn redondear_moneda(valor: f64) -> f64 {
        (valor * 100.0).round() / 100.0
    }

    pub fn recalcular_importe(&mut self) {
        let subtotal_bruto = self.precio * f64::from(self.cantidad);
        self.importe = Self::redondear_moneda(subtotal_bruto - self.descuento).max(0.0);
    }

    pub fn set_cantidad(&mut self, cantidad: i32) {
        self.cantidad = cantidad;
        self.recalcular_importe();
    }

    pub fn set_descuento(&mut self, descuento: f64) {
        self.descuento = Self::redondear_moneda(descuento);
        self.recalcular_importe();
    }
}
