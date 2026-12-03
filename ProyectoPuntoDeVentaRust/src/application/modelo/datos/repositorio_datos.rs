use std::collections::HashMap;
use std::sync::Arc;

use chrono::{Local, NaiveDateTime};
use unicode_normalization::UnicodeNormalization;

use super::base_datos::{BaseDatos, SqlParam};
use crate::application::modelo::categoria::Categoria;
use crate::application::modelo::devolucion::Devolucion;
use crate::application::modelo::item_devolucion::ItemDevolucion;
use crate::application::modelo::item_venta::ItemVenta;
use crate::application::modelo::movimiento_inventario::MovimientoInventario;
use crate::application::modelo::producto::Producto;
use crate::application::modelo::subcategoria::Subcategoria;
use crate::application::modelo::venta::Venta;

// Repositorio de acceso a datos para Categorias, Subcategorias, Productos, Ventas, Devoluciones e Inventario.
#[derive(Clone)]
pub struct RepositorioDatos {
    bd: Arc<BaseDatos>,
}

impl RepositorioDatos {
    pub fn new(bd: Arc<BaseDatos>) -> Self {
        Self { bd }
    }

    pub fn base_datos(&self) -> &Arc<BaseDatos> {
        &self.bd
    }

    // ==================== CATEGORIAS Y SUBCATEGORIAS ====================

    pub fn listar_categorias(&self) -> Result<Vec<Categoria>, String> {
        let filas_cat = self.bd.consultar(
            "SELECT Id, Nombre, Descripcion FROM Categorias ORDER BY Id ASC",
            vec![],
        )?;
        let filas_sub = self.bd.consultar(
            "SELECT Id, IdCategoria, Nombre FROM Subcategorias ORDER BY Id ASC",
            vec![],
        )?;

        let mut subs_por_cat: HashMap<i32, Vec<String>> = HashMap::new();
        for f in filas_sub {
            let id_cat = parse_i32(f.get(1));
            let nombre = texto(f.get(2));
            if id_cat > 0 && !nombre.is_empty() {
                subs_por_cat.entry(id_cat).or_default().push(nombre);
            }
        }

        let mut categorias = Vec::with_capacity(filas_cat.len());
        for f in filas_cat {
            let id = parse_i32(f.first());
            let nombre = texto(f.get(1));
            let descripcion = texto(f.get(2));
            let subs = subs_por_cat.remove(&id).unwrap_or_default();
            categorias.push(Categoria::with_subcategorias(id, nombre, descripcion, subs));
        }
        Ok(categorias)
    }

    pub fn listar_subcategorias(&self, id_categoria: Option<i32>) -> Result<Vec<Subcategoria>, String> {
        let filas = match id_categoria {
            Some(id_cat) => self.bd.consultar(
                "SELECT Id, IdCategoria, Nombre FROM Subcategorias WHERE IdCategoria = ? ORDER BY Nombre ASC",
                vec![SqlParam::Int(id_cat)],
            )?,
            None => self.bd.consultar(
                "SELECT Id, IdCategoria, Nombre FROM Subcategorias ORDER BY IdCategoria ASC, Nombre ASC",
                vec![],
            )?,
        };
        Ok(filas
            .into_iter()
            .map(|f| Subcategoria::new(parse_i32(f.first()), parse_i32(f.get(1)), texto(f.get(2))))
            .collect())
    }

    pub fn buscar_categoria_por_nombre(&self, nombre: &str) -> Result<Option<Categoria>, String> {
        let todas = self.listar_categorias()?;
        let obj_norm = normalizar_texto(nombre);
        Ok(todas
            .into_iter()
            .find(|c| normalizar_texto(&c.nombre) == obj_norm))
    }

    pub fn agregar_categoria(&self, nombre: &str, descripcion: &str) -> Result<Categoria, String> {
        let nombre_limpio = nombre.trim();
        if nombre_limpio.is_empty() {
            return Err("El nombre de la categoría no puede estar vacío.".to_string());
        }
        if self.buscar_categoria_por_nombre(nombre_limpio)?.is_some() {
            return Err(format!("Ya existe la categoría '{nombre_limpio}'."));
        }

        let desc_limpia = descripcion.trim().to_string();
        let bd = Arc::clone(&self.bd);
        let nom_own = nombre_limpio.to_string();
        let desc_own = desc_limpia.clone();

        let nuevo_id = bd.en_transaccion(move |tx| {
            let max_filas = tx.consultar("SELECT MAX(Id) FROM Categorias", vec![])?;
            let max_id = max_filas
                .first()
                .and_then(|f| f.first())
                .and_then(|o| o.as_deref())
                .and_then(|s| s.trim().parse::<i32>().ok())
                .unwrap_or(0);
            let next_id = max_id + 1;
            tx.ejecutar(
                "INSERT INTO Categorias (Id, Nombre, Descripcion) VALUES (?, ?, ?)",
                vec![
                    SqlParam::Int(next_id),
                    SqlParam::Text(nom_own),
                    SqlParam::Text(desc_own),
                ],
            )?;
            Ok(next_id)
        })?;

        Ok(Categoria::new(nuevo_id, nombre_limpio, desc_limpia))
    }

    pub fn actualizar_categoria(
        &self,
        id: i32,
        nombre_nuevo: &str,
        descripcion_nueva: &str,
    ) -> Result<(), String> {
        let nom = nombre_nuevo.trim().to_string();
        if nom.is_empty() {
            return Err("El nombre de la categoría es obligatorio.".to_string());
        }
        let desc = descripcion_nueva.trim().to_string();

        self.bd.en_transaccion(move |tx| {
            let actual = tx.consultar(
                "SELECT Nombre FROM Categorias WHERE Id = ?",
                vec![SqlParam::Int(id)],
            )?;
            let nombre_anterior = actual
                .first()
                .map(|f| texto(f.first()))
                .unwrap_or_default();

            tx.ejecutar(
                "UPDATE Categorias SET Nombre = ?, Descripcion = ? WHERE Id = ?",
                vec![
                    SqlParam::Text(nom.clone()),
                    SqlParam::Text(desc),
                    SqlParam::Int(id),
                ],
            )?;
            if !nombre_anterior.is_empty() && nombre_anterior != nom {
                tx.ejecutar(
                    "UPDATE Productos SET Categoria = ? WHERE Categoria = ?",
                    vec![SqlParam::Text(nom), SqlParam::Text(nombre_anterior)],
                )?;
            }
            Ok(())
        })
    }

    pub fn eliminar_categoria(&self, id: i32) -> Result<(), String> {
        self.bd.en_transaccion(move |tx| {
            let cat = tx.consultar(
                "SELECT Nombre FROM Categorias WHERE Id = ?",
                vec![SqlParam::Int(id)],
            )?;
            if let Some(fila) = cat.first() {
                let nombre = texto(fila.first());
                let prods = tx.consultar(
                    "SELECT COUNT(*) FROM Productos WHERE Categoria = ?",
                    vec![SqlParam::Text(nombre)],
                )?;
                let count = prods
                    .first()
                    .and_then(|f| f.first())
                    .and_then(|o| o.as_deref())
                    .and_then(|s| s.trim().parse::<i32>().ok())
                    .unwrap_or(0);
                if count > 0 {
                    return Err(format!(
                        "No se puede eliminar la categoría porque tiene {count} producto(s) asociado(s)."
                    ));
                }
            }
            tx.ejecutar(
                "DELETE FROM Subcategorias WHERE IdCategoria = ?",
                vec![SqlParam::Int(id)],
            )?;
            tx.ejecutar(
                "DELETE FROM Categorias WHERE Id = ?",
                vec![SqlParam::Int(id)],
            )?;
            Ok(())
        })
    }

    pub fn agregar_subcategoria(&self, id_categoria: i32, nombre: &str) -> Result<(), String> {
        let nom = nombre.trim().to_string();
        if nom.is_empty() {
            return Err("El nombre de la subcategoría es obligatorio.".to_string());
        }
        let existentes = self.listar_subcategorias(Some(id_categoria))?;
        let norm = normalizar_texto(&nom);
        if existentes.iter().any(|s| normalizar_texto(&s.nombre) == norm) {
            return Err(format!("La subcategoría '{nom}' ya existe en esta categoría."));
        }
        self.bd.ejecutar(
            "INSERT INTO Subcategorias (IdCategoria, Nombre) VALUES (?, ?)",
            vec![SqlParam::Int(id_categoria), SqlParam::Text(nom)],
        )
    }

    pub fn actualizar_subcategoria(
        &self,
        id_subcategoria: i32,
        nuevo_nombre: &str,
    ) -> Result<(), String> {
        let nom = nuevo_nombre.trim().to_string();
        if nom.is_empty() {
            return Err("El nombre de la subcategoría es obligatorio.".to_string());
        }
        self.bd.en_transaccion(move |tx| {
            let prev = tx.consultar(
                "SELECT s.Nombre, c.Nombre FROM Subcategorias s INNER JOIN Categorias c ON s.IdCategoria = c.Id WHERE s.Id = ?",
                vec![SqlParam::Int(id_subcategoria)],
            )?;
            tx.ejecutar(
                "UPDATE Subcategorias SET Nombre = ? WHERE Id = ?",
                vec![SqlParam::Text(nom.clone()), SqlParam::Int(id_subcategoria)],
            )?;
            if let Some(fila) = prev.first() {
                let viejo_nom = texto(fila.first());
                let cat_nom = texto(fila.get(1));
                if !viejo_nom.is_empty() && viejo_nom != nom {
                    tx.ejecutar(
                        "UPDATE Productos SET Subcategoria = ? WHERE Categoria = ? AND Subcategoria = ?",
                        vec![
                            SqlParam::Text(nom),
                            SqlParam::Text(cat_nom),
                            SqlParam::Text(viejo_nom),
                        ],
                    )?;
                }
            }
            Ok(())
        })
    }

    pub fn eliminar_subcategoria(&self, id_subcategoria: i32) -> Result<(), String> {
        self.bd.en_transaccion(move |tx| {
            let info = tx.consultar(
                "SELECT s.Nombre, c.Nombre FROM Subcategorias s INNER JOIN Categorias c ON s.IdCategoria = c.Id WHERE s.Id = ?",
                vec![SqlParam::Int(id_subcategoria)],
            )?;
            if let Some(fila) = info.first() {
                let sub = texto(fila.first());
                let cat = texto(fila.get(1));
                let prods = tx.consultar(
                    "SELECT COUNT(*) FROM Productos WHERE Categoria = ? AND Subcategoria = ?",
                    vec![SqlParam::Text(cat), SqlParam::Text(sub)],
                )?;
                let count = prods
                    .first()
                    .and_then(|f| f.first())
                    .and_then(|o| o.as_deref())
                    .and_then(|s| s.trim().parse::<i32>().ok())
                    .unwrap_or(0);
                if count > 0 {
                    return Err(format!(
                        "No se puede eliminar la subcategoría porque tiene {count} producto(s) asociado(s)."
                    ));
                }
            }
            tx.ejecutar(
                "DELETE FROM Subcategorias WHERE Id = ?",
                vec![SqlParam::Int(id_subcategoria)],
            )
        })
    }

    // ==================== PRODUCTOS ====================

    pub fn listar_todos_productos(&self) -> Result<Vec<Producto>, String> {
        let filas = self.bd.consultar(
            "SELECT Codigo, Nombre, Categoria, Subcategoria, Precio, Stock, StockMinimo, Estado, Imagen FROM Productos ORDER BY Codigo ASC",
            vec![],
        )?;
        Ok(filas.into_iter().map(map_producto).collect())
    }

    pub fn listar_productos_activos(&self) -> Result<Vec<Producto>, String> {
        let filas = self.bd.consultar(
            "SELECT Codigo, Nombre, Categoria, Subcategoria, Precio, Stock, StockMinimo, Estado, Imagen FROM Productos WHERE Estado = 'Activo' ORDER BY Codigo ASC",
            vec![],
        )?;
        Ok(filas.into_iter().map(map_producto).collect())
    }

    pub fn buscar_producto_por_codigo(&self, codigo: &str) -> Result<Option<Producto>, String> {
        let cod = codigo.trim();
        if cod.is_empty() {
            return Ok(None);
        }
        let fila = self.bd.buscar_uno(
            "SELECT Codigo, Nombre, Categoria, Subcategoria, Precio, Stock, StockMinimo, Estado, Imagen FROM Productos WHERE Codigo = ?",
            vec![SqlParam::Text(cod.to_string())],
        )?;
        if let Some(f) = fila {
            return Ok(Some(map_producto(f)));
        }
        // Fallback insensible a mayusculas en memoria sobre catalogo completo
        let todos = self.listar_todos_productos()?;
        Ok(todos
            .into_iter()
            .find(|p| p.codigo.eq_ignore_ascii_case(cod)))
    }

    pub fn buscar_productos(
        &self,
        filtro: &str,
        categoria: Option<&str>,
        subcategoria: Option<&str>,
        solo_activos: bool,
    ) -> Result<Vec<Producto>, String> {
        let base = if solo_activos {
            self.listar_productos_activos()?
        } else {
            self.listar_todos_productos()?
        };
        let filtro_norm = normalizar_texto(filtro);
        let cat_norm = categoria
            .map(|s| s.trim())
            .filter(|s| !s.is_empty() && !s.eq_ignore_ascii_case("Todas las categorías") && !s.eq_ignore_ascii_case("Todas"))
            .map(normalizar_texto);
        let sub_norm = subcategoria
            .map(|s| s.trim())
            .filter(|s| !s.is_empty() && !s.eq_ignore_ascii_case("Todas"))
            .map(normalizar_texto);

        Ok(base
            .into_iter()
            .filter(|p| {
                if let Some(ref c) = cat_norm {
                    if normalizar_texto(&p.categoria) != *c {
                        return false;
                    }
                }
                if let Some(ref s) = sub_norm {
                    if normalizar_texto(&p.subcategoria) != *s {
                        return false;
                    }
                }
                if !filtro_norm.is_empty() {
                    let match_txt = normalizar_texto(&p.codigo).contains(&filtro_norm)
                        || normalizar_texto(&p.nombre).contains(&filtro_norm)
                        || normalizar_texto(&p.categoria).contains(&filtro_norm)
                        || normalizar_texto(&p.subcategoria).contains(&filtro_norm);
                    if !match_txt {
                        return false;
                    }
                }
                true
            })
            .collect())
    }

    pub fn siguiente_codigo_disponible(&self, es_servicio: bool) -> Result<String, String> {
        let prefijo = if es_servicio { "SER-" } else { "PAP-" };
        let filas = self.bd.consultar("SELECT Codigo FROM Productos", vec![])?;
        let mut max_num = 0_i32;
        for f in filas {
            let cod = texto(f.first()).to_uppercase();
            if let Some(rest) = cod.strip_prefix(prefijo) {
                if let Ok(n) = rest.trim().parse::<i32>() {
                    if n > max_num {
                        max_num = n;
                    }
                }
            }
        }
        Ok(format!("{prefijo}{:04}", max_num + 1))
    }

    pub fn guardar_producto(&self, producto: &Producto) -> Result<(), String> {
        let existe = self
            .bd
            .existe(
                "SELECT Codigo FROM Productos WHERE Codigo = ?",
                vec![SqlParam::Text(producto.codigo.clone())],
            )?;
        let imagen = if producto.imagen.trim().is_empty() {
            "default.png".to_string()
        } else {
            producto.imagen.trim().to_string()
        };
        let estado = if producto.estado.trim().is_empty() {
            "Activo".to_string()
        } else {
            producto.estado.trim().to_string()
        };

        if existe {
            self.bd.ejecutar(
                "UPDATE Productos SET Nombre = ?, Categoria = ?, Subcategoria = ?, Precio = ?, Stock = ?, StockMinimo = ?, Estado = ?, Imagen = ? WHERE Codigo = ?",
                vec![
                    SqlParam::Text(producto.nombre.clone()),
                    SqlParam::Text(producto.categoria.clone()),
                    SqlParam::Text(producto.subcategoria.clone()),
                    SqlParam::Double(producto.precio),
                    SqlParam::Int(producto.stock),
                    SqlParam::Int(producto.stock_minimo),
                    SqlParam::Text(estado),
                    SqlParam::Text(imagen),
                    SqlParam::Text(producto.codigo.clone()),
                ],
            )
        } else {
            let ahora = Local::now().format("%Y-%m-%d %H:%M:%S").to_string();
            self.bd.ejecutar(
                "INSERT INTO Productos (Codigo, Nombre, Categoria, Subcategoria, Precio, Stock, StockMinimo, Estado, Imagen, FechaRegistro) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                vec![
                    SqlParam::Text(producto.codigo.clone()),
                    SqlParam::Text(producto.nombre.clone()),
                    SqlParam::Text(producto.categoria.clone()),
                    SqlParam::Text(producto.subcategoria.clone()),
                    SqlParam::Double(producto.precio),
                    SqlParam::Int(producto.stock),
                    SqlParam::Int(producto.stock_minimo),
                    SqlParam::Text(estado),
                    SqlParam::Text(imagen),
                    SqlParam::Text(ahora),
                ],
            )
        }
    }

    pub fn eliminar_producto(&self, codigo: &str) -> Result<(), String> {
        self.bd.ejecutar(
            "DELETE FROM Productos WHERE Codigo = ?",
            vec![SqlParam::Text(codigo.trim().to_string())],
        )
    }

    pub fn actualizar_stock(&self, codigo: &str, nuevo_stock: i32) -> Result<(), String> {
        self.bd.ejecutar(
            "UPDATE Productos SET Stock = ? WHERE Codigo = ?",
            vec![SqlParam::Int(nuevo_stock.max(0)), SqlParam::Text(codigo.trim().to_string())],
        )
    }

    // ==================== MOVIMIENTOS DE INVENTARIO ====================

    pub fn registrar_movimiento(&self, mov: &MovimientoInventario) -> Result<(), String> {
        let fh = mov.fecha_hora.format("%Y-%m-%d %H:%M:%S").to_string();
        self.bd.ejecutar(
            "INSERT INTO MovimientosInventario (Codigo, Producto, Tipo, Cantidad, ExistenciasPrevias, ExistenciasResultantes, Motivo, FechaHora) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            vec![
                SqlParam::Text(mov.codigo.clone()),
                SqlParam::Text(mov.producto.clone()),
                SqlParam::Text(mov.tipo.clone()),
                SqlParam::Int(mov.cantidad),
                SqlParam::Int(mov.existencias_previas),
                SqlParam::Int(mov.existencias),
                SqlParam::Text(mov.motivo.clone()),
                SqlParam::Text(fh),
            ],
        )
    }

    pub fn listar_ultimos_movimientos(&self) -> Result<HashMap<String, MovimientoInventario>, String> {
        // Mapa codigo -> movimiento mas reciente ordenando ASC para sobreescribir con el ultimo
        let filas = self.bd.consultar(
            "SELECT Codigo, Producto, Tipo, Cantidad, ExistenciasPrevias, ExistenciasResultantes, Motivo, FechaHora FROM MovimientosInventario ORDER BY Id ASC",
            vec![],
        )?;
        let prods = self.listar_todos_productos()?;
        let mut prod_map: HashMap<String, &Producto> = HashMap::new();
        for p in &prods {
            prod_map.insert(p.codigo.clone(), p);
        }

        let mut mapa = HashMap::new();
        for f in filas {
            let codigo = texto(f.first());
            let producto = texto(f.get(1));
            let tipo = texto(f.get(2));
            let cantidad = parse_i32(f.get(3));
            let prev = parse_i32(f.get(4));
            let res = parse_i32(f.get(5));
            let motivo = texto(f.get(6));
            let fh = parse_fecha(f.get(7));
            let (cat, min) = prod_map
                .get(&codigo)
                .map(|p| (p.categoria.clone(), p.stock_minimo))
                .unwrap_or_else(|| ("General".to_string(), 5));
            let mov = MovimientoInventario::new(
                codigo.clone(),
                producto,
                cat,
                tipo,
                cantidad,
                prev,
                res,
                min,
                motivo,
                fh,
            );
            mapa.insert(codigo, mov);
        }
        Ok(mapa)
    }

    pub fn listar_historial_movimientos(&self) -> Result<Vec<MovimientoInventario>, String> {
        let filas = self.bd.consultar(
            "SELECT Codigo, Producto, Tipo, Cantidad, ExistenciasPrevias, ExistenciasResultantes, Motivo, FechaHora FROM MovimientosInventario ORDER BY Id DESC",
            vec![],
        )?;
        let prods = self.listar_todos_productos()?;
        let mut prod_map: HashMap<String, &Producto> = HashMap::new();
        for p in &prods {
            prod_map.insert(p.codigo.clone(), p);
        }

        Ok(filas
            .into_iter()
            .map(|f| {
                let codigo = texto(f.first());
                let (cat, min) = prod_map
                    .get(&codigo)
                    .map(|p| (p.categoria.clone(), p.stock_minimo))
                    .unwrap_or_else(|| ("General".to_string(), 5));
                MovimientoInventario::new(
                    codigo,
                    texto(f.get(1)),
                    cat,
                    texto(f.get(2)),
                    parse_i32(f.get(3)),
                    parse_i32(f.get(4)),
                    parse_i32(f.get(5)),
                    min,
                    texto(f.get(6)),
                    parse_fecha(f.get(7)),
                )
            })
            .collect())
    }

    // ==================== VENTAS ====================

    pub fn siguiente_folio_venta(&self) -> Result<String, String> {
        let filas = self.bd.consultar("SELECT Folio FROM Ventas", vec![])?;
        let next = calcular_siguiente_correlativo(&filas, &["VTA-", "V-"]);
        Ok(format!("VTA-{next:05}"))
    }

    pub fn registrar_venta_transaccional(
        &self,
        venta: &Venta,
        ajustes_stock: Vec<(String, String, i32, i32, i32)>,
    ) -> Result<(), String> {
        let v = venta.clone();
        self.bd.en_transaccion(move |tx| {
            let fh = v.fecha_hora.format("%Y-%m-%d %H:%M:%S").to_string();
            tx.ejecutar(
                "INSERT INTO Ventas (Folio, FechaHora, Cajero, Subtotal, Descuento, Iva, Total, MetodoPago, PagaCon, Cambio) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                vec![
                    SqlParam::Text(v.folio.clone()),
                    SqlParam::Text(fh.clone()),
                    SqlParam::Text(v.cajero.clone()),
                    SqlParam::Double(v.subtotal),
                    SqlParam::Double(v.descuento_total),
                    SqlParam::Double(v.iva),
                    SqlParam::Double(v.total),
                    SqlParam::Text(v.metodo_pago.clone()),
                    SqlParam::Double(v.paga_con),
                    SqlParam::Double(v.cambio),
                ],
            )?;

            for item in &v.items {
                tx.ejecutar(
                    "INSERT INTO DetalleVentas (Folio, NumeroItem, Codigo, Descripcion, Precio, Cantidad, Descuento, Importe) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    vec![
                        SqlParam::Text(v.folio.clone()),
                        SqlParam::Int(item.numero),
                        SqlParam::Text(item.codigo.clone()),
                        SqlParam::Text(item.descripcion.clone()),
                        SqlParam::Double(item.precio),
                        SqlParam::Int(item.cantidad),
                        SqlParam::Double(item.descuento),
                        SqlParam::Double(item.importe),
                    ],
                )?;
            }

            let motivo_vta = format!("Venta {}", v.folio);
            for (codigo, nombre, cant, stock_prev, stock_nuevo) in ajustes_stock {
                tx.ejecutar(
                    "UPDATE Productos SET Stock = ? WHERE Codigo = ?",
                    vec![SqlParam::Int(stock_nuevo), SqlParam::Text(codigo.clone())],
                )?;
                tx.ejecutar(
                    "INSERT INTO MovimientosInventario (Codigo, Producto, Tipo, Cantidad, ExistenciasPrevias, ExistenciasResultantes, Motivo, FechaHora) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    vec![
                        SqlParam::Text(codigo),
                        SqlParam::Text(nombre),
                        SqlParam::Text("Salida".to_string()),
                        SqlParam::Int(cant),
                        SqlParam::Int(stock_prev),
                        SqlParam::Int(stock_nuevo),
                        SqlParam::Text(motivo_vta.clone()),
                        SqlParam::Text(fh.clone()),
                    ],
                )?;
            }
            Ok(())
        })
    }

    pub fn listar_ventas(&self) -> Result<Vec<Venta>, String> {
        let filas_v = self.bd.consultar(
            "SELECT Folio, FechaHora, Cajero, Subtotal, Descuento, Iva, Total, MetodoPago, PagaCon, Cambio FROM Ventas ORDER BY FechaHora DESC",
            vec![],
        )?;
        let filas_d = self.bd.consultar(
            "SELECT Folio, NumeroItem, Codigo, Descripcion, Precio, Cantidad, Descuento FROM DetalleVentas ORDER BY Folio ASC, NumeroItem ASC",
            vec![],
        )?;

        let mut detalles_por_folio: HashMap<String, Vec<ItemVenta>> = HashMap::new();
        for f in filas_d {
            let folio = texto(f.first());
            let item = ItemVenta::new(
                parse_i32(f.get(1)),
                texto(f.get(2)),
                texto(f.get(3)),
                parse_f64(f.get(4)),
                parse_i32(f.get(5)),
                parse_f64(f.get(6)),
            );
            detalles_por_folio.entry(folio).or_default().push(item);
        }

        let mut ventas = Vec::with_capacity(filas_v.len());
        for f in filas_v {
            let folio = texto(f.first());
            let items = detalles_por_folio.remove(&folio).unwrap_or_default();
            ventas.push(Venta {
                folio,
                fecha_hora: parse_fecha(f.get(1)),
                cajero: texto(f.get(2)),
                items,
                subtotal: parse_f64(f.get(3)),
                descuento_total: parse_f64(f.get(4)),
                iva: parse_f64(f.get(5)),
                total: parse_f64(f.get(6)),
                metodo_pago: texto(f.get(7)),
                paga_con: parse_f64(f.get(8)),
                cambio: parse_f64(f.get(9)),
            });
        }
        Ok(ventas)
    }

    pub fn buscar_venta_con_detalle(&self, folio: &str) -> Result<Option<Venta>, String> {
        let f_clean = folio.trim();
        if f_clean.is_empty() {
            return Ok(None);
        }
        let ventas = self.listar_ventas()?;
        Ok(ventas
            .into_iter()
            .find(|v| v.folio.eq_ignore_ascii_case(f_clean)))
    }

    // ==================== DEVOLUCIONES ====================

    pub fn siguiente_folio_devolucion(&self) -> Result<String, String> {
        let filas = self.bd.consultar("SELECT FolioDevolucion FROM Devoluciones", vec![])?;
        let next = calcular_siguiente_correlativo(&filas, &["DEV-", "D-"]);
        Ok(format!("DEV-{next:05}"))
    }

    pub fn obtener_cantidades_ya_devueltas(
        &self,
        folio_venta: &str,
    ) -> Result<HashMap<String, i32>, String> {
        let devs = self.bd.consultar(
            "SELECT FolioDevolucion FROM Devoluciones WHERE FolioVenta = ?",
            vec![SqlParam::Text(folio_venta.trim().to_string())],
        )?;
        let mut acumulado: HashMap<String, i32> = HashMap::new();
        for f in devs {
            let folio_dev = texto(f.first());
            if folio_dev.is_empty() {
                continue;
            }
            let detalles = self.bd.consultar(
                "SELECT Codigo, CantidadDevuelta FROM DetalleDevoluciones WHERE FolioDevolucion = ?",
                vec![SqlParam::Text(folio_dev)],
            )?;
            for d in detalles {
                let cod = texto(d.first());
                let cant = parse_i32(d.get(1));
                *acumulado.entry(cod).or_insert(0) += cant;
            }
        }
        Ok(acumulado)
    }

    pub fn registrar_devolucion_transaccional(
        &self,
        dev: &Devolucion,
        reintegros: Vec<(String, String, i32, i32, i32)>,
    ) -> Result<(), String> {
        let d = dev.clone();
        self.bd.en_transaccion(move |tx| {
            let fh = d.fecha_hora.format("%Y-%m-%d %H:%M:%S").to_string();
            let flag_reint = if d.reintegrar_inventario { "Sí" } else { "No" };
            tx.ejecutar(
                "INSERT INTO Devoluciones (FolioDevolucion, FolioVenta, FechaHora, Motivo, ReintegrarStock, TotalReembolso) VALUES (?, ?, ?, ?, ?, ?)",
                vec![
                    SqlParam::Text(d.folio_devolucion.clone()),
                    SqlParam::Text(d.folio_venta_original.clone()),
                    SqlParam::Text(fh.clone()),
                    SqlParam::Text(d.motivo.clone()),
                    SqlParam::Text(flag_reint.to_string()),
                    SqlParam::Double(d.total_reembolso),
                ],
            )?;

            for item in &d.items {
                if item.cant_devolver <= 0 {
                    continue;
                }
                tx.ejecutar(
                    "INSERT INTO DetalleDevoluciones (FolioDevolucion, Codigo, Descripcion, Precio, CantidadComprada, CantidadDevuelta, SubtotalReembolso) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    vec![
                        SqlParam::Text(d.folio_devolucion.clone()),
                        SqlParam::Text(item.codigo.clone()),
                        SqlParam::Text(item.descripcion.clone()),
                        SqlParam::Double(item.precio),
                        SqlParam::Int(item.cant_comprada),
                        SqlParam::Int(item.cant_devolver),
                        SqlParam::Double(item.subtotal_reembolso),
                    ],
                )?;
            }

            if d.reintegrar_inventario {
                let motivo_dev = format!("Devolución {}", d.folio_devolucion);
                for (codigo, nombre, cant, stock_prev, stock_nuevo) in reintegros {
                    tx.ejecutar(
                        "UPDATE Productos SET Stock = ? WHERE Codigo = ?",
                        vec![SqlParam::Int(stock_nuevo), SqlParam::Text(codigo.clone())],
                    )?;
                    tx.ejecutar(
                        "INSERT INTO MovimientosInventario (Codigo, Producto, Tipo, Cantidad, ExistenciasPrevias, ExistenciasResultantes, Motivo, FechaHora) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        vec![
                            SqlParam::Text(codigo),
                            SqlParam::Text(nombre),
                            SqlParam::Text("Entrada".to_string()),
                            SqlParam::Int(cant),
                            SqlParam::Int(stock_prev),
                            SqlParam::Int(stock_nuevo),
                            SqlParam::Text(motivo_dev.clone()),
                            SqlParam::Text(fh.clone()),
                        ],
                    )?;
                }
            }
            Ok(())
        })
    }

    pub fn listar_devoluciones(&self) -> Result<Vec<Devolucion>, String> {
        let filas_d = self.bd.consultar(
            "SELECT FolioDevolucion, FolioVenta, FechaHora, Motivo, ReintegrarStock, TotalReembolso FROM Devoluciones ORDER BY FechaHora DESC",
            vec![],
        )?;
        let filas_det = self.bd.consultar(
            "SELECT FolioDevolucion, Codigo, Descripcion, Precio, CantidadComprada, CantidadDevuelta, SubtotalReembolso FROM DetalleDevoluciones ORDER BY Id ASC",
            vec![],
        )?;

        let mut det_map: HashMap<String, Vec<ItemDevolucion>> = HashMap::new();
        for f in filas_det {
            let folio_dev = texto(f.first());
            let codigo = texto(f.get(1));
            let desc = texto(f.get(2));
            let precio = parse_f64(f.get(3));
            let comprada = parse_i32(f.get(4));
            let devuelta = parse_i32(f.get(5));
            let subtotal = parse_f64(f.get(6));
            let mut item = ItemDevolucion::new(codigo, desc, precio, comprada, 0, devuelta);
            if subtotal > 0.0 {
                item.subtotal_reembolso = subtotal;
            }
            det_map.entry(folio_dev).or_default().push(item);
        }

        let mut lista = Vec::with_capacity(filas_d.len());
        for f in filas_d {
            let folio_dev = texto(f.first());
            let reint = {
                let s = texto(f.get(4)).to_lowercase();
                s == "sí" || s == "si" || s == "true" || s == "1"
            };
            let items = det_map.remove(&folio_dev).unwrap_or_default();
            lista.push(Devolucion {
                folio_devolucion: folio_dev,
                folio_venta_original: texto(f.get(1)),
                fecha_hora: parse_fecha(f.get(2)),
                motivo: texto(f.get(3)),
                reintegrar_inventario: reint,
                total_reembolso: parse_f64(f.get(5)),
                items,
            });
        }
        Ok(lista)
    }

    pub fn estadisticas_resumen(&self) -> Result<(usize, usize, f64), String> {
        let prods = self.listar_productos_activos()?;
        let ventas = self.listar_ventas()?;
        let total_ventas: f64 = ventas.iter().map(|v| v.total).sum();
        Ok((prods.len(), ventas.len(), total_ventas))
    }
}

// ==================== HELPERS DE PARSEO Y NORMALIZACION ====================

pub fn normalizar_texto(texto_in: &str) -> String {
    texto_in
        .trim()
        .nfd()
        .filter(|c| !unicode_normalization::char::is_combining_mark(*c))
        .collect::<String>()
        .to_lowercase()
}

fn texto(celda: Option<&Option<String>>) -> String {
    celda
        .and_then(|o| o.as_deref())
        .map(str::trim)
        .unwrap_or("")
        .to_string()
}

fn parse_i32(celda: Option<&Option<String>>) -> i32 {
    let s = texto(celda);
    if s.is_empty() {
        return 0;
    }
    if let Ok(v) = s.parse::<i32>() {
        v
    } else if let Ok(f) = s.replace(',', ".").parse::<f64>() {
        f.round() as i32
    } else {
        0
    }
}

fn parse_f64(celda: Option<&Option<String>>) -> f64 {
    let s = texto(celda);
    if s.is_empty() {
        return 0.0;
    }
    s.replace(',', ".").parse::<f64>().unwrap_or(0.0)
}

fn parse_fecha(celda: Option<&Option<String>>) -> NaiveDateTime {
    let s = texto(celda);
    for fmt in [
        "%Y-%m-%d %H:%M:%S",
        "%Y-%m-%d %H:%M",
        "%d/%m/%Y %H:%M:%S",
        "%d/%m/%Y %H:%M",
        "%Y-%m-%dT%H:%M:%S",
    ] {
        if let Ok(dt) = NaiveDateTime::parse_from_str(&s, fmt) {
            return dt;
        }
    }
    Local::now().naive_local()
}

fn map_producto(f: Vec<Option<String>>) -> Producto {
    let img = texto(f.get(8));
    Producto {
        codigo: texto(f.first()),
        nombre: texto(f.get(1)),
        categoria: texto(f.get(2)),
        subcategoria: texto(f.get(3)),
        precio: parse_f64(f.get(4)),
        stock: parse_i32(f.get(5)),
        stock_minimo: parse_i32(f.get(6)),
        estado: {
            let e = texto(f.get(7));
            if e.is_empty() {
                "Activo".to_string()
            } else {
                e
            }
        },
        imagen: if img.is_empty() {
            "default.png".to_string()
        } else {
            img
        },
    }
}

fn calcular_siguiente_correlativo(filas: &[Vec<Option<String>>], prefijos: &[&str]) -> i32 {
    let mut max_num = 0_i32;
    for f in filas {
        let val = texto(f.first()).to_uppercase();
        let mut digitos: Option<&str> = None;
        for pref in prefijos {
            if let Some(rest) = val.strip_prefix(pref) {
                digitos = Some(rest);
                break;
            }
        }
        let cand = digitos.unwrap_or_else(|| {
            val.rsplit('-').next().unwrap_or(val.as_str())
        });
        if let Ok(n) = cand.trim().parse::<i32>() {
            if n > max_num {
                max_num = n;
            }
        }
    }
    max_num + 1
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn prueba_odbc_lectura_y_transaccion_rollback() {
        let bd = Arc::new(BaseDatos::new().expect("Debe conectar por ODBC a PuntoDeVenta.accdb"));
        let repo = RepositorioDatos::new(Arc::clone(&bd));

        let cats = repo.listar_categorias().expect("listar_categorias");
        assert_eq!(cats.len(), 20, "Debe haber 20 categorias");

        let subs = repo.listar_subcategorias(None).expect("listar_subcategorias");
        assert_eq!(subs.len(), 40, "Debe haber 40 subcategorias");

        let prods = repo.listar_todos_productos().expect("listar_todos_productos");
        assert_eq!(prods.len(), 400, "Debe haber 400 productos");

        let p1 = repo
            .buscar_producto_por_codigo("PAP-0001")
            .expect("buscar_producto_por_codigo")
            .expect("PAP-0001 debe existir");
        assert!((p1.precio - 42.5).abs() < 0.01);
        assert!(p1.nombre.contains("Cuaderno"));

        // Prueba transaccional con rollback: no altera PuntoDeVenta.accdb al finalizar.
        let cod_tmp = "TEST-ODBC-9999".to_string();
        let res: Result<(), String> = bd.en_transaccion(move |tx| {
            tx.ejecutar(
                "INSERT INTO Productos (Codigo, Nombre, Categoria, Subcategoria, Precio, Stock, StockMinimo, Estado, Imagen, FechaRegistro) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                vec![
                    SqlParam::Text(cod_tmp.clone()),
                    SqlParam::Text("Producto Temporal Test".to_string()),
                    SqlParam::Text("Cuadernos y Libretas".to_string()),
                    SqlParam::Text("Cuadernos Profesionales".to_string()),
                    SqlParam::Double(99.75),
                    SqlParam::Int(12),
                    SqlParam::Int(3),
                    SqlParam::Text("Activo".to_string()),
                    SqlParam::Text("default.png".to_string()),
                    SqlParam::Text("2026-12-02 21:00:00".to_string()),
                ],
            )?;
            let check = tx.consultar(
                "SELECT Nombre, Precio, Stock FROM Productos WHERE Codigo = ?",
                vec![SqlParam::Text(cod_tmp.clone())],
            )?;
            assert_eq!(check.len(), 1);
            tx.ejecutar(
                "UPDATE Productos SET Stock = ?, Precio = ? WHERE Codigo = ?",
                vec![SqlParam::Int(20), SqlParam::Double(120.5), SqlParam::Text(cod_tmp)],
            )?;
            Err("ROLLBACK_INTENCIONAL".to_string())
        });
        assert_eq!(res, Err("ROLLBACK_INTENCIONAL".to_string()));

        // Verificar que tras rollback NO quedo guardado
        let tras = repo
            .buscar_producto_por_codigo("TEST-ODBC-9999")
            .expect("verificacion post rollback");
        assert!(tras.is_none(), "El rollback ODBC debe revertir el INSERT");
    }
}

