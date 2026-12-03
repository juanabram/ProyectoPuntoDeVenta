use odbc_api::Connection;

// Contrato abstracto de conexion a la base de datos (equivale a ConexionBD.java)
pub trait ConexionBD: Send + Sync {
    fn conectar(&self) -> Result<Connection<'static>, String>;
    fn cadena_conexion(&self) -> String;
    fn ruta_bd(&self) -> String;
}
