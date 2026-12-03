use std::sync::Arc;

use chrono::Local;

use crate::application::modelo::datos::RepositorioDatos;
use crate::application::modelo::movimiento_inventario::MovimientoInventario;
use crate::application::modelo::servicio::servicio_ventas::ServicioVentas;

// Gestion de existencias, alertas de bajo stock y trazabilidad de movimientos.
pub struct ServicioInventario {
    repo: Arc<RepositorioDatos>,
}

impl ServicioInventario {
    pub fn new(repo: Arc<RepositorioDatos>) -> Self {
        Self { repo }
    }

    pub fn listar_inventario(
        &self,
        filtro_categoria_o_estado: Option<&str>,
        solo_bajo_stock: bool,
    ) -> Result<Vec<MovimientoInventario>, String> {
        let productos = self.repo.listar_todos_productos()?;
        let mut ultimos = self.repo.listar_ultimos_movimientos()?;

        let filtro = filtro_categoria_o_estado
            .map(str::trim)
            .filter(|s| !s.is_empty() && !s.eq_ignore_ascii_case("Todas las existencias"));

        let mut filas = Vec::with_capacity(productos.len());
        for p in productos {
            if ServicioVentas::es_codigo_servicio(&p.codigo) {
                continue;
            }
            if solo_bajo_stock && !p.is_bajo_stock() {
                continue;
            }
            if let Some(f) = filtro {
                if f.eq_ignore_ascii_case("Solo bajo stock") || f.eq_ignore_ascii_case("Crítico") {
                    if !p.is_bajo_stock() || p.stock <= 0 {
                        continue;
                    }
                } else if f.eq_ignore_ascii_case("Sin stock") {
                    if p.stock > 0 {
                        continue;
                    }
                } else if !p.categoria.eq_ignore_ascii_case(f) {
                    continue;
                }
            }

            let mut mov = ultimos.remove(&p.codigo).unwrap_or_else(|| {
                MovimientoInventario::from_resumen(
                    &p.codigo,
                    &p.nombre,
                    &p.categoria,
                    p.stock,
                    p.stock_minimo,
                    "Consulta Existencias",
                )
            });
            mov.producto = p.nombre;
            mov.categoria = p.categoria;
            mov.existencias = p.stock;
            mov.stock_minimo = p.stock_minimo;
            mov.actualizar_alerta();
            filas.push(mov);
        }

        Ok(filas)
    }

    pub fn contar_alertas_stock(&self) -> Result<(usize, usize), String> {
        let activos = self.repo.listar_productos_activos()?;
        let mut criticos = 0_usize;
        let mut agotados = 0_usize;
        for p in activos {
            if ServicioVentas::es_codigo_servicio(&p.codigo) {
                continue;
            }
            if p.stock <= 0 {
                agotados += 1;
            } else if p.is_bajo_stock() {
                criticos += 1;
            }
        }
        Ok((criticos, agotados))
    }

    pub fn aplicar_movimiento(
        &self,
        codigo: &str,
        tipo: &str,
        cantidad: i32,
        motivo: &str,
    ) -> Result<MovimientoInventario, String> {
        let prod = self
            .repo
            .buscar_producto_por_codigo(codigo)?
            .ok_or_else(|| format!("Producto '{codigo}' no encontrado."))?;
        if ServicioVentas::es_codigo_servicio(&prod.codigo) {
            return Err("Los servicios no manejan control físico de inventario.".to_string());
        }

        let tipo_norm = match tipo.trim().to_lowercase().as_str() {
            "entrada" => "Entrada",
            "salida" => "Salida",
            "ajuste" => "Ajuste",
            _ => return Err(format!("Tipo de movimiento no válido: {tipo}")),
        };

        let stock_previo = prod.stock;
        let (stock_nuevo, cant_reg) = match tipo_norm {
            "Entrada" => {
                if cantidad <= 0 {
                    return Err("La cantidad de entrada debe ser mayor a cero.".to_string());
                }
                (stock_previo + cantidad, cantidad)
            }
            "Salida" => {
                if cantidad <= 0 {
                    return Err("La cantidad de salida debe ser mayor a cero.".to_string());
                }
                if cantidad > stock_previo {
                    return Err(format!(
                        "No se pueden retirar {cantidad} unidades; existencias actuales: {stock_previo}."
                    ));
                }
                (stock_previo - cantidad, cantidad)
            }
            _ => {
                if cantidad < 0 {
                    return Err("El stock ajustado no puede ser negativo.".to_string());
                }
                (cantidad, (cantidad - stock_previo).abs())
            }
        };

        let mot = if motivo.trim().is_empty() {
            format!("{tipo_norm} manual de inventario")
        } else {
            motivo.trim().to_string()
        };

        let mov = MovimientoInventario::new(
            prod.codigo.clone(),
            prod.nombre.clone(),
            prod.categoria.clone(),
            tipo_norm,
            cant_reg,
            stock_previo,
            stock_nuevo,
            prod.stock_minimo,
            mot,
            Local::now().naive_local(),
        );

        let bd = Arc::clone(self.repo.base_datos());
        let cod_own = prod.codigo.clone();
        let mov_own = mov.clone();
        let fh = mov.fecha_hora.format("%Y-%m-%d %H:%M:%S").to_string();
        bd.en_transaccion(move |tx| {
            use crate::application::modelo::datos::SqlParam;
            tx.ejecutar(
                "UPDATE Productos SET Stock = ? WHERE Codigo = ?",
                vec![SqlParam::Int(stock_nuevo), SqlParam::Text(cod_own)],
            )?;
            tx.ejecutar(
                "INSERT INTO MovimientosInventario (Codigo, Producto, Tipo, Cantidad, ExistenciasPrevias, ExistenciasResultantes, Motivo, FechaHora) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                vec![
                    SqlParam::Text(mov_own.codigo),
                    SqlParam::Text(mov_own.producto),
                    SqlParam::Text(mov_own.tipo),
                    SqlParam::Int(mov_own.cantidad),
                    SqlParam::Int(mov_own.existencias_previas),
                    SqlParam::Int(mov_own.existencias),
                    SqlParam::Text(mov_own.motivo),
                    SqlParam::Text(fh),
                ],
            )
        })?;

        Ok(mov)
    }

    pub fn generar_reporte_stock_texto(&self) -> Result<String, String> {
        let items = self.listar_inventario(None, false)?;
        let (criticos, agotados) = self.contar_alertas_stock()?;
        let mut s = String::new();
        s.push_str("============================================================\n");
        s.push_str("         REPORTE RÁPIDO DE EXISTENCIAS DE INVENTARIO        \n");
        s.push_str("============================================================\n");
        s.push_str(&format!(
            "Fecha: {} | Productos: {} | Críticos: {} | Sin Stock: {}\n",
            Local::now().format("%d/%m/%Y %H:%M:%S"),
            items.len(),
            criticos,
            agotados
        ));
        s.push_str("------------------------------------------------------------\n");
        s.push_str("CÓDIGO     STOCK  MÍN  ALERTA         PRODUCTO\n");
        s.push_str("------------------------------------------------------------\n");
        for m in items {
            let nom: String = m.producto.chars().take(34).collect();
            s.push_str(&format!(
                "{:<10} {:>5}  {:>3}  {:<13} {}\n",
                m.codigo, m.existencias, m.stock_minimo, m.estado_alerta, nom
            ));
        }
        Ok(s)
    }
}
