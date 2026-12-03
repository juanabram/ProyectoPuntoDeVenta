use super::reporte_base::{ParametrosReporte, ResultadoReporte};

// Contrato base para generacion de reportes (equivale a IReporte.java).
pub trait IReporte {
    fn generar(&self, params: &ParametrosReporte) -> Result<ResultadoReporte, String>;
}
