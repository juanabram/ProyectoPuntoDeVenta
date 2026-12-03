use serde::{Deserialize, Serialize};

// Subcategoria de productos vinculada a una categoria del catalogo
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Subcategoria {
    pub id: i32,
    pub id_categoria: i32,
    pub nombre: String,
}

impl Subcategoria {
    pub fn new(id: i32, id_categoria: i32, nombre: impl Into<String>) -> Self {
        Self {
            id,
            id_categoria,
            nombre: nombre.into(),
        }
    }
}
