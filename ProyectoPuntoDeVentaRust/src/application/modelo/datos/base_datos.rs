use std::sync::mpsc::{self, Sender};
use std::sync::Arc;
use std::thread;

use odbc_api::parameter::InputParameter;
use odbc_api::{Connection, Cursor, IntoParameter, ResultSetMetadata};

use super::conexion_access::ConexionAccess;
use super::conexion_bd::ConexionBD;

// Tipo de parametro SQL tipado para consultas ODBC en Microsoft Access.
#[derive(Debug, Clone)]
pub enum SqlParam {
    Text(String),
    Int(i32),
    Double(f64),
    NullText,
}

impl SqlParam {
    fn into_boxed(self) -> Box<dyn InputParameter> {
        match self {
            SqlParam::Text(s) => Box::new(s.into_parameter()),
            SqlParam::Int(i) => Box::new(i.into_parameter()),
            SqlParam::Double(d) => Box::new(d.into_parameter()),
            SqlParam::NullText => Box::new(Option::<String>::None.into_parameter()),
        }
    }
}

impl From<&str> for SqlParam {
    fn from(v: &str) -> Self {
        SqlParam::Text(v.to_string())
    }
}

impl From<String> for SqlParam {
    fn from(v: String) -> Self {
        SqlParam::Text(v)
    }
}

impl From<i32> for SqlParam {
    fn from(v: i32) -> Self {
        SqlParam::Int(v)
    }
}

impl From<f64> for SqlParam {
    fn from(v: f64) -> Self {
        SqlParam::Double(v)
    }
}

type Fila = Vec<Option<String>>;
type Job = Box<dyn FnOnce(&mut Connection<'static>) + Send + 'static>;

// Motor ODBC ejecutado en un hilo dedicado para serializar el driver Access ACEODBC de forma segura.
#[derive(Clone)]
pub struct BaseDatos {
    sender: Sender<Job>,
    ruta_bd: String,
}

pub struct TxSession<'a> {
    conn: &'a mut Connection<'static>,
}

impl<'a> TxSession<'a> {
    pub fn consultar(&self, sql: &str, params: Vec<SqlParam>) -> Result<Vec<Fila>, String> {
        ejecutar_consulta_conn(self.conn, sql, params)
    }

    pub fn ejecutar(&self, sql: &str, params: Vec<SqlParam>) -> Result<(), String> {
        ejecutar_accion_conn(self.conn, sql, params)
    }
}

impl BaseDatos {
    pub fn new() -> Result<Self, String> {
        Self::con_conexion(Arc::new(ConexionAccess::new()))
    }

    pub fn con_conexion(conexion: Arc<dyn ConexionBD>) -> Result<Self, String> {
        let ruta_bd = conexion.ruta_bd();
        let conn = conexion.conectar()?;
        let (tx, rx) = mpsc::channel::<Job>();
        let conex_clone = Arc::clone(&conexion);

        thread::Builder::new()
            .name("odbc-access-worker".to_string())
            .spawn(move || {
                let mut conn_opt: Option<Connection<'static>> = Some(conn);
                while let Ok(job) = rx.recv() {
                    if conn_opt.is_none() {
                        if let Ok(nueva) = conex_clone.conectar() {
                            conn_opt = Some(nueva);
                        }
                    }
                    if let Some(ref mut active_conn) = conn_opt {
                        job(active_conn);
                    }
                }
            })
            .map_err(|e| format!("Error iniciando hilo de base de datos: {e}"))?;

        Ok(Self { sender: tx, ruta_bd })
    }

    pub fn ruta_bd(&self) -> &str {
        &self.ruta_bd
    }

    fn dispatch<R, F>(&self, f: F) -> Result<R, String>
    where
        R: Send + 'static,
        F: FnOnce(&mut Connection<'static>) -> Result<R, String> + Send + 'static,
    {
        let (resp_tx, resp_rx) = mpsc::sync_channel(1);
        self.sender
            .send(Box::new(move |conn| {
                let res = f(conn);
                let _ = resp_tx.send(res);
            }))
            .map_err(|e| format!("Canal de base de datos cerrado: {e}"))?;

        resp_rx
            .recv()
            .map_err(|e| format!("Error esperando respuesta de base de datos: {e}"))?
    }

    pub fn consultar(&self, sql: &str, params: Vec<SqlParam>) -> Result<Vec<Fila>, String> {
        let sql_own = sql.to_string();
        self.dispatch(move |conn| ejecutar_consulta_conn(conn, &sql_own, params))
    }

    pub fn consultar_con_columnas(
        &self,
        sql: &str,
        params: Vec<SqlParam>,
    ) -> Result<(Vec<String>, Vec<Fila>), String> {
        let sql_own = sql.to_string();
        self.dispatch(move |conn| ejecutar_consulta_con_columnas_conn(conn, &sql_own, params))
    }

    pub fn buscar_uno(&self, sql: &str, params: Vec<SqlParam>) -> Result<Option<Fila>, String> {
        let mut filas = self.consultar(sql, params)?;
        if filas.is_empty() {
            Ok(None)
        } else {
            Ok(Some(filas.swap_remove(0)))
        }
    }

    pub fn existe(&self, sql: &str, params: Vec<SqlParam>) -> Result<bool, String> {
        Ok(self.buscar_uno(sql, params)?.is_some())
    }

    pub fn ejecutar(&self, sql: &str, params: Vec<SqlParam>) -> Result<(), String> {
        let sql_own = sql.to_string();
        self.dispatch(move |conn| ejecutar_accion_conn(conn, &sql_own, params))
    }

    pub fn en_transaccion<R, F>(&self, op: F) -> Result<R, String>
    where
        R: Send + 'static,
        F: FnOnce(&TxSession<'_>) -> Result<R, String> + Send + 'static,
    {
        self.dispatch(move |conn| {
            conn.set_autocommit(false)
                .map_err(|e| format!("Error iniciando transaccion ODBC: {e}"))?;
            let tx = TxSession { conn };
            match op(&tx) {
                Ok(valor) => {
                    tx.conn
                        .commit()
                        .map_err(|e| format!("Error haciendo commit ODBC: {e}"))?;
                    let _ = tx.conn.set_autocommit(true);
                    Ok(valor)
                }
                Err(err) => {
                    let _ = tx.conn.rollback();
                    let _ = tx.conn.set_autocommit(true);
                    Err(err)
                }
            }
        })
    }
}

fn ejecutar_accion_conn(
    conn: &Connection<'static>,
    sql: &str,
    params: Vec<SqlParam>,
) -> Result<(), String> {
    let boxed: Vec<Box<dyn InputParameter>> = params.into_iter().map(|p| p.into_boxed()).collect();
    conn.execute(sql, boxed.as_slice(), None)
        .map(|_| ())
        .map_err(|e| format!("Error SQL ({sql}): {e}"))
}

fn ejecutar_consulta_conn(
    conn: &Connection<'static>,
    sql: &str,
    params: Vec<SqlParam>,
) -> Result<Vec<Fila>, String> {
    let (_, filas) = ejecutar_consulta_con_columnas_conn(conn, sql, params)?;
    Ok(filas)
}

fn ejecutar_consulta_con_columnas_conn(
    conn: &Connection<'static>,
    sql: &str,
    params: Vec<SqlParam>,
) -> Result<(Vec<String>, Vec<Fila>), String> {
    let boxed: Vec<Box<dyn InputParameter>> = params.into_iter().map(|p| p.into_boxed()).collect();
    let cursor_opt = conn
        .execute(sql, boxed.as_slice(), None)
        .map_err(|e| format!("Error consulta SQL ({sql}): {e}"))?;

    let mut columnas = Vec::new();
    let mut filas = Vec::new();

    if let Some(mut cursor) = cursor_opt {
        let num_cols = cursor
            .num_result_cols()
            .map_err(|e| format!("Error leyendo numero de columnas ODBC: {e}"))?;
        for col_idx in 1..=(num_cols as u16) {
            let nombre = cursor
                .col_name(col_idx)
                .unwrap_or_else(|_| format!("Col{col_idx}"));
            columnas.push(nombre);
        }

        let mut buf: Vec<u16> = Vec::with_capacity(256);
        while let Some(mut row) = cursor
            .next_row()
            .map_err(|e| format!("Error iterando filas ODBC: {e}"))?
        {
            let mut fila = Vec::with_capacity(num_cols as usize);
            for col_idx in 1..=(num_cols as u16) {
                buf.clear();
                let not_null = row
                    .get_wide_text(col_idx, &mut buf)
                    .map_err(|e| format!("Error leyendo celda col {col_idx}: {e}"))?;
                if not_null {
                    // Quitar posible terminador nulo final del buffer UTF-16.
                    while buf.last() == Some(&0) {
                        buf.pop();
                    }
                    fila.push(Some(String::from_utf16_lossy(&buf)));
                } else {
                    fila.push(None);
                }
            }
            filas.push(fila);
        }
    }

    Ok((columnas, filas))
}
