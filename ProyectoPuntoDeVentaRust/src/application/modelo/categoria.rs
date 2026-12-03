use serde::{Deserialize, Serialize};

// Categoria de productos del catalogo
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Categoria {
    pub id: i32,
    pub nombre: String,
    pub descripcion: String,
    pub subcategorias: Vec<String>,
}

impl Categoria {
    pub fn new(id: i32, nombre: impl Into<String>, descripcion: impl Into<String>) -> Self {
        Self {
            id,
            nombre: nombre.into(),
            descripcion: descripcion.into(),
            subcategorias: Vec::new(),
        }
    }

    pub fn with_subcategorias(
        id: i32,
        nombre: impl Into<String>,
        descripcion: impl Into<String>,
        subcategorias: Vec<String>,
    ) -> Self {
        Self {
            id,
            nombre: nombre.into(),
            descripcion: descripcion.into(),
            subcategorias,
        }
    }
}
