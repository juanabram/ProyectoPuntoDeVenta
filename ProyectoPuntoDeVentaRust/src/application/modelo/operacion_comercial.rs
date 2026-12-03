use chrono::NaiveDateTime;

// Contrato base para operaciones comerciales con folio, fecha y monto total (equivalente a clase abstracta Java)
pub trait OperacionComercial {
    fn get_tipo_operacion(&self) -> &'static str;
    fn generar_resumen(&self) -> String;
    fn get_folio(&self) -> &str;
    fn get_fecha_hora(&self) -> NaiveDateTime;
    fn get_total(&self) -> f64;
}
