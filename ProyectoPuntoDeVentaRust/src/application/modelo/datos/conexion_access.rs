use std::path::{Path, PathBuf};
use std::sync::OnceLock;

use odbc_api::{Connection, ConnectionOptions, Environment};

use super::conexion_bd::ConexionBD;

// Unica instancia global de entorno ODBC por proceso (requisito de odbc-api).
static ODBC_ENV: OnceLock<Result<Environment, String>> = OnceLock::new();

fn obtener_entorno() -> Result<&'static Environment, String> {
    let res = ODBC_ENV.get_or_init(|| {
        Environment::new().map_err(|e| format!("No se pudo inicializar entorno ODBC: {e}"))
    });
    match res {
        Ok(env) => Ok(env),
        Err(msg) => Err(msg.clone()),
    }
}

// Implementacion de conexion ODBC a Microsoft Access (.accdb / .mdb).
#[derive(Debug, Clone)]
pub struct ConexionAccess {
    ruta_archivo: PathBuf,
}

impl ConexionAccess {
    pub const DRIVER_ACCESS: &'static str = "Microsoft Access Driver (*.mdb, *.accdb)";

    pub fn new() -> Self {
        Self {
            ruta_archivo: Self::localizar_bd_defecto(),
        }
    }

    pub fn con_ruta(ruta: impl Into<PathBuf>) -> Self {
        Self {
            ruta_archivo: ruta.into(),
        }
    }

    pub fn localizar_bd_defecto() -> PathBuf {
        let mut candidatos: Vec<PathBuf> = Vec::new();
        if let Ok(env_ruta) = std::env::var("POS_DB_PATH") {
            let trimmed = env_ruta.trim();
            if !trimmed.is_empty() {
                candidatos.push(PathBuf::from(trimmed));
            }
        }
        if let Ok(cwd) = std::env::current_dir() {
            candidatos.push(cwd.join("PuntoDeVenta.accdb"));
            let mut cursor: &Path = &cwd;
            for _ in 0..4 {
                if let Some(padre) = cursor.parent() {
                    candidatos.push(padre.join("PuntoDeVenta.accdb"));
                    cursor = padre;
                }
            }
        }
        if let Ok(exe) = std::env::current_exe() {
            if let Some(dir) = exe.parent() {
                candidatos.push(dir.join("PuntoDeVenta.accdb"));
                let mut cursor: &Path = dir;
                for _ in 0..4 {
                    if let Some(padre) = cursor.parent() {
                        candidatos.push(padre.join("PuntoDeVenta.accdb"));
                        cursor = padre;
                    }
                }
            }
        }
        candidatos.push(PathBuf::from(
            r"D:\archivos de codigo\ProyectoPuntoDeVentaRust\PuntoDeVenta.accdb",
        ));

        for ruta in candidatos {
            if ruta.is_file() {
                return dunce_o_normal(&ruta);
            }
        }
        PathBuf::from("PuntoDeVenta.accdb")
    }
}

impl Default for ConexionAccess {
    fn default() -> Self {
        Self::new()
    }
}

impl ConexionBD for ConexionAccess {
    fn conectar(&self) -> Result<Connection<'static>, String> {
        if !self.ruta_archivo.exists() {
            return Err(format!(
                "No se encontró la base de datos Access en: {}",
                self.ruta_archivo.display()
            ));
        }
        let env = obtener_entorno()?;
        let conn_str = self.cadena_conexion();
        env.connect_with_connection_string(&conn_str, ConnectionOptions::default())
            .map_err(|e| {
                format!(
                    "Error conectando con ODBC Access ({}): {e}",
                    self.ruta_archivo.display()
                )
            })
    }

    fn cadena_conexion(&self) -> String {
        format!(
            "Driver={{{}}};Dbq={};ExtendedAnsiSQL=1;",
            Self::DRIVER_ACCESS,
            dunce_o_normal(&self.ruta_archivo).display()
        )
    }

    fn ruta_bd(&self) -> String {
        dunce_o_normal(&self.ruta_archivo).display().to_string()
    }
}

fn dunce_o_normal(path: &Path) -> PathBuf {
    let abs = std::fs::canonicalize(path).unwrap_or_else(|_| path.to_path_buf());
    let s = abs.to_string_lossy();
    if let Some(stripped) = s.strip_prefix(r"\\?\") {
        PathBuf::from(stripped)
    } else {
        abs
    }
}
