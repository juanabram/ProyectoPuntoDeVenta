pub mod i_reporte;
pub mod reporte_base;
pub mod reporte_jasper;

pub use i_reporte::IReporte;
pub use reporte_base::{ParametrosReporte, ResultadoReporte};
pub use reporte_jasper::{ReporteJasper, CATALOGO_REPORTES};
