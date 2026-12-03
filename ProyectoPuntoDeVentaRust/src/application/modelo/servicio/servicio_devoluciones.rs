use std::sync::Arc;

use crate::application::modelo::datos::RepositorioDatos;
use crate::application::modelo::devolucion::Devolucion;
use crate::application::modelo::item_devolucion::ItemDevolucion;
use crate::application::modelo::servicio::servicio_ventas::ServicioVentas;
use crate::application::modelo::venta::Venta;

// Logica de negocio de devoluciones con control antiduplicado y reintegro de stock.
pub struct ServicioDevoluciones {
    repo: Arc<RepositorioDatos>,
}

impl ServicioDevoluciones {
    pub fn new(repo: Arc<RepositorioDatos>) -> Self {
        Self { repo }
    }

    pub fn buscar_ticket_para_devolucion(
        &self,
        folio: &str,
    ) -> Result<(Venta, Vec<ItemDevolucion>), String> {
        let folio_clean = folio.trim();
        if folio_clean.is_empty() {
            return Err("Ingrese el número de folio o ticket a consultar.".to_string());
        }
        let venta = self
            .repo
            .buscar_venta_con_detalle(folio_clean)?
            .ok_or_else(|| format!("No se encontró ninguna venta con folio '{folio_clean}'."))?;

        let ya_devueltas = self.repo.obtener_cantidades_ya_devueltas(&venta.folio)?;
        let factor_iva = if venta.subtotal > 0.0 && venta.iva > 0.0 {
            let neto_sin_iva = (venta.subtotal - venta.descuento_total).max(0.01);
            (neto_sin_iva + venta.iva) / neto_sin_iva
        } else {
            1.0
        };

        let items: Vec<ItemDevolucion> = venta
            .items
            .iter()
            .map(|iv| {
                let ya_dev = ya_devueltas.get(&iv.codigo).copied().unwrap_or(0);
                let unit_neto = if iv.cantidad > 0 {
                    (iv.importe / f64::from(iv.cantidad)) * factor_iva
                } else {
                    iv.precio * factor_iva
                };
                ItemDevolucion::new(
                    iv.codigo.clone(),
                    iv.descripcion.clone(),
                    unit_neto,
                    iv.cantidad,
                    ya_dev,
                    0,
                )
            })
            .collect();

        Ok((venta, items))
    }

    pub fn procesar_devolucion(
        &self,
        folio_venta: &str,
        cantidades_por_codigo: &[(String, i32)],
        motivo: &str,
        reintegrar_stock: bool,
    ) -> Result<Devolucion, String> {
        let (venta, mut items) = self.buscar_ticket_para_devolucion(folio_venta)?;
        let mut algun_item = false;

        for (cod, cant) in cantidades_por_codigo {
            let c = *cant;
            if c <= 0 {
                continue;
            }
            if let Some(item) = items
                .iter_mut()
                .find(|i| i.codigo.eq_ignore_ascii_case(cod))
            {
                if c > item.cant_disponible {
                    return Err(format!(
                        "No se pueden devolver {} pieza(s) de '{}'; máximo disponible por devolver: {}.",
                        c, item.descripcion, item.cant_disponible
                    ));
                }
                item.set_cant_devolver(c);
                algun_item = true;
            }
        }

        if !algun_item {
            return Err("Indique al menos una unidad mayor a cero para devolver.".to_string());
        }

        let items_devueltos: Vec<ItemDevolucion> = items
            .into_iter()
            .filter(|i| i.cant_devolver > 0)
            .collect();
        let total_reembolso = ItemDevolucion::redondear_moneda(
            items_devueltos.iter().map(|i| i.subtotal_reembolso).sum(),
        );

        let mut reintegros = Vec::new();
        if reintegrar_stock {
            for item in &items_devueltos {
                if !ServicioVentas::es_codigo_servicio(&item.codigo) {
                    if let Some(prod) = self.repo.buscar_producto_por_codigo(&item.codigo)? {
                        let nuevo = prod.stock + item.cant_devolver;
                        reintegros.push((
                            prod.codigo,
                            prod.nombre,
                            item.cant_devolver,
                            prod.stock,
                            nuevo,
                        ));
                    }
                }
            }
        }

        let folio_dev = self.repo.siguiente_folio_devolucion()?;
        let motivo_final = if motivo.trim().is_empty() {
            "Devolución en mostrador".to_string()
        } else {
            motivo.trim().to_string()
        };

        let devolucion = Devolucion::new(
            folio_dev,
            venta.folio,
            motivo_final,
            reintegrar_stock,
            total_reembolso,
            items_devueltos,
        );

        self.repo
            .registrar_devolucion_transaccional(&devolucion, reintegros)?;
        Ok(devolucion)
    }

    pub fn generar_comprobante_texto(&self, dev: &Devolucion) -> String {
        let mut s = String::new();
        s.push_str("============================================\n");
        s.push_str("        COMPROBANTE DE DEVOLUCIÓN           \n");
        s.push_str("============================================\n");
        s.push_str(&format!("Folio Devolución: {}\n", dev.folio_devolucion));
        s.push_str(&format!("Ticket Original:  {}\n", dev.folio_venta_original));
        s.push_str(&format!(
            "Fecha:            {}\n",
            dev.fecha_hora.format("%d/%m/%Y %H:%M:%S")
        ));
        s.push_str(&format!("Motivo:           {}\n", dev.motivo));
        s.push_str(&format!(
            "Reintegrar Stock: {}\n",
            if dev.reintegrar_inventario { "Sí" } else { "No" }
        ));
        s.push_str("--------------------------------------------\n");
        for i in &dev.items {
            s.push_str(&format!(
                "{:<3} x {:<25} ${:>9.2}\n",
                i.cant_devolver,
                i.descripcion.chars().take(25).collect::<String>(),
                i.subtotal_reembolso
            ));
        }
        s.push_str("--------------------------------------------\n");
        s.push_str(&format!(
            "TOTAL REEMBOLSADO:              ${:>9.2}\n",
            dev.total_reembolso
        ));
        s.push_str("============================================\n");
        s
    }
}
