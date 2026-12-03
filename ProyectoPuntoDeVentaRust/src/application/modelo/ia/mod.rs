pub mod cliente_ollama;
pub mod servicio_inteligencia_negocio;

pub use cliente_ollama::ClienteOllama;
pub use servicio_inteligencia_negocio::{
    PrediccionAbastecimiento, ServicioInteligenciaNegocio, SugerenciaProducto,
};
