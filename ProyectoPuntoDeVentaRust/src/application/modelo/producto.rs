use serde::{Deserialize, Serialize};

// Articulo del catalogo del punto de venta
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Producto {
    pub codigo: String,
    pub nombre: String,
    pub categoria: String,
    pub subcategoria: String,
    pub precio: f64,
    pub stock: i32,
    pub stock_minimo: i32,
    pub estado: String,
    pub imagen: String,
}

impl Producto {
    #[allow(clippy::too_many_arguments)]
    pub fn new(
        codigo: impl Into<String>,
        nombre: impl Into<String>,
        categoria: impl Into<String>,
        subcategoria: impl Into<String>,
        precio: f64,
        stock: i32,
        stock_minimo: i32,
        estado: impl Into<String>,
    ) -> Self {
        let est = estado.into();
        Self {
            codigo: codigo.into(),
            nombre: nombre.into(),
            categoria: categoria.into(),
            subcategoria: subcategoria.into(),
            precio,
            stock,
            stock_minimo,
            estado: if est.trim().is_empty() {
                "Activo".to_string()
            } else {
                est
            },
            imagen: "default.png".to_string(),
        }
    }

    pub fn is_bajo_stock(&self) -> bool {
        self.stock <= self.stock_minimo
    }
}
