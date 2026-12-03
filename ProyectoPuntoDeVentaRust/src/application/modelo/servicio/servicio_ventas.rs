use std::collections::HashMap;
use std::fs;
use std::path::Path;
use std::sync::Arc;

use chrono::Local;
use serde::{Deserialize, Serialize};

use crate::application::modelo::datos::RepositorioDatos;
use crate::application::modelo::item_venta::ItemVenta;
use crate::application::modelo::producto::Producto;
use crate::application::modelo::venta::Venta;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TotalesCarrito {
    pub num_lineas: usize,
    pub num_articulos: i32,
    pub subtotal: f64,
    pub descuento_total: f64,
    pub iva: f64,
    pub total: f64,
}

// Logica de negocio para el carrito de compras, servicios rapidos y cobro transaccional.
pub struct ServicioVentas {
    repo: Arc<RepositorioDatos>,
}

impl ServicioVentas {
    pub const IVA_PORCENTAJE: f64 = 0.16;

    pub fn new(repo: Arc<RepositorioDatos>) -> Self {
        Self { repo }
    }

    pub fn es_codigo_servicio(codigo: &str) -> bool {
        codigo.trim().to_uppercase().starts_with("SRV-")
    }

    pub fn buscar_producto(&self, codigo: &str) -> Result<Option<Producto>, String> {
        self.repo.buscar_producto_por_codigo(codigo)
    }

    pub fn agregar_producto_carrito(
        &self,
        carrito: &mut Vec<ItemVenta>,
        producto: &Producto,
        cantidad: i32,
    ) -> Result<usize, String> {
        if cantidad <= 0 {
            return Err("La cantidad debe ser mayor a cero.".to_string());
        }
        if !producto.estado.eq_ignore_ascii_case("Activo") {
            return Err(format!(
                "El producto '{}' ({}) está inactivo y no se puede vender.",
                producto.nombre, producto.codigo
            ));
        }

        let es_srv = Self::es_codigo_servicio(&producto.codigo);
        if let Some(pos) = carrito
            .iter()
            .position(|i| i.codigo.eq_ignore_ascii_case(&producto.codigo))
        {
            let nueva = carrito[pos].cantidad + cantidad;
            if !es_srv && nueva > producto.stock {
                return Err(format!(
                    "Stock insuficiente para '{}'. Disponibles: {}, solicitados: {}.",
                    producto.nombre, producto.stock, nueva
                ));
            }
            carrito[pos].set_cantidad(nueva);
            Ok(pos)
        } else {
            if !es_srv && cantidad > producto.stock {
                return Err(format!(
                    "Stock insuficiente para '{}'. Disponibles: {}, solicitados: {}.",
                    producto.nombre, producto.stock, cantidad
                ));
            }
            let num = (carrito.len() + 1) as i32;
            carrito.push(ItemVenta::new(
                num,
                producto.codigo.clone(),
                producto.nombre.clone(),
                producto.precio,
                cantidad,
                0.0,
            ));
            Ok(carrito.len() - 1)
        }
    }

    pub fn agregar_servicio_rapido(
        &self,
        carrito: &mut Vec<ItemVenta>,
        codigo: &str,
        descripcion: &str,
        precio: f64,
        cantidad: i32,
    ) -> Result<usize, String> {
        if cantidad <= 0 {
            return Err("La cantidad debe ser mayor a cero.".to_string());
        }
        if let Some(pos) = carrito
            .iter()
            .position(|i| i.codigo.eq_ignore_ascii_case(codigo))
        {
            let nueva = carrito[pos].cantidad + cantidad;
            carrito[pos].set_cantidad(nueva);
            Ok(pos)
        } else {
            let num = (carrito.len() + 1) as i32;
            carrito.push(ItemVenta::new(num, codigo, descripcion, precio, cantidad, 0.0));
            Ok(carrito.len() - 1)
        }
    }

    pub fn modificar_cantidad(
        &self,
        carrito: &mut Vec<ItemVenta>,
        indice: usize,
        nueva_cantidad: i32,
    ) -> Result<(), String> {
        let item = carrito
            .get(indice)
            .ok_or_else(|| "Seleccione un artículo del carrito.".to_string())?;
        if nueva_cantidad <= 0 {
            return Err("La cantidad debe ser mayor a cero.".to_string());
        }
        let cod = item.codigo.clone();
        if !Self::es_codigo_servicio(&cod) {
            if let Some(prod) = self.repo.buscar_producto_por_codigo(&cod)? {
                if nueva_cantidad > prod.stock {
                    return Err(format!(
                        "Stock insuficiente para '{}'. Disponibles: {}.",
                        prod.nombre, prod.stock
                    ));
                }
            }
        }
        let item_mut = &mut carrito[indice];
        let max_desc = ItemVenta::redondear_moneda(item_mut.precio * f64::from(nueva_cantidad));
        item_mut.set_cantidad(nueva_cantidad);
        if item_mut.descuento > max_desc {
            item_mut.set_descuento(max_desc);
        }
        Ok(())
    }

    pub fn aplicar_descuento(
        &self,
        carrito: &mut Vec<ItemVenta>,
        indice: usize,
        descuento: f64,
    ) -> Result<(), String> {
        let item = carrito
            .get_mut(indice)
            .ok_or_else(|| "Seleccione un artículo del carrito.".to_string())?;
        if descuento < 0.0 || !descuento.is_finite() {
            return Err("El descuento no puede ser negativo.".to_string());
        }
        let max_desc = ItemVenta::redondear_moneda(item.precio * f64::from(item.cantidad));
        if descuento > max_desc {
            return Err(format!(
                "El descuento (${descuento:.2}) no puede exceder el importe del artículo (${max_desc:.2})."
            ));
        }
        item.set_descuento(descuento);
        Ok(())
    }

    pub fn eliminar_item(&self, carrito: &mut Vec<ItemVenta>, indice: usize) -> Result<(), String> {
        if indice >= carrito.len() {
            return Err("Seleccione un artículo del carrito.".to_string());
        }
        carrito.remove(indice);
        for (i, item) in carrito.iter_mut().enumerate() {
            item.numero = (i + 1) as i32;
        }
        Ok(())
    }

    pub fn calcular_totales(&self, carrito: &[ItemVenta]) -> TotalesCarrito {
        let mut subtotal = 0.0_f64;
        let mut descuento_total = 0.0_f64;
        let mut num_articulos = 0_i32;

        for item in carrito {
            subtotal += item.precio * f64::from(item.cantidad);
            descuento_total += item.descuento;
            num_articulos += item.cantidad;
        }
        subtotal = ItemVenta::redondear_moneda(subtotal);
        descuento_total = ItemVenta::redondear_moneda(descuento_total);
        let base = (subtotal - descuento_total).max(0.0);
        let iva = ItemVenta::redondear_moneda(base * Self::IVA_PORCENTAJE);
        let total = ItemVenta::redondear_moneda(base + iva);

        TotalesCarrito {
            num_lineas: carrito.len(),
            num_articulos,
            subtotal,
            descuento_total,
            iva,
            total,
        }
    }

    pub fn liquidar_venta(
        &self,
        carrito: &[ItemVenta],
        cajero: &str,
        metodo_pago: &str,
        paga_con_in: f64,
    ) -> Result<Venta, String> {
        if carrito.is_empty() {
            return Err("El carrito de venta está vacío.".to_string());
        }
        let metodo = if metodo_pago.trim().is_empty() {
            "Efectivo".to_string()
        } else {
            metodo_pago.trim().to_string()
        };
        let totales = self.calcular_totales(carrito);
        let es_efectivo = metodo.eq_ignore_ascii_case("Efectivo");
        let paga_con = if es_efectivo {
            ItemVenta::redondear_moneda(paga_con_in)
        } else {
            totales.total
        };
        if es_efectivo && paga_con + 0.001 < totales.total {
            return Err(format!(
                "El pago recibido (${paga_con:.2}) es menor al total (${:.2}).",
                totales.total
            ));
        }
        let cambio = if es_efectivo {
            ItemVenta::redondear_moneda((paga_con - totales.total).max(0.0))
        } else {
            0.0
        };

        // Consolidar cantidades por codigo para validar stock contra BD fresca
        let mut requeridos: HashMap<String, i32> = HashMap::new();
        for item in carrito {
            if !Self::es_codigo_servicio(&item.codigo) {
                *requeridos.entry(item.codigo.clone()).or_insert(0) += item.cantidad;
            }
        }

        let mut ajustes_stock = Vec::new();
        for (codigo, cant_req) in requeridos {
            if let Some(prod) = self.repo.buscar_producto_por_codigo(&codigo)? {
                if cant_req > prod.stock {
                    return Err(format!(
                        "Stock insuficiente para '{}' ({}): disponibles {}, requeridos {}.",
                        prod.nombre, prod.codigo, prod.stock, cant_req
                    ));
                }
                let nuevo = prod.stock - cant_req;
                ajustes_stock.push((prod.codigo, prod.nombre, cant_req, prod.stock, nuevo));
            }
        }

        let folio = self.repo.siguiente_folio_venta()?;
        let cajero_limpio = if cajero.trim().is_empty() {
            "Caja Principal"
        } else {
            cajero.trim()
        };
        let venta = Venta::new(
            folio,
            cajero_limpio,
            carrito.to_vec(),
            totales.subtotal,
            totales.descuento_total,
            totales.iva,
            totales.total,
            metodo,
            paga_con,
            cambio,
        );

        self.repo
            .registrar_venta_transaccional(&venta, ajustes_stock)?;
        Ok(venta)
    }

    pub fn generar_ticket_texto(&self, venta: &Venta) -> String {
        let mut s = String::new();
        s.push_str("============================================\n");
        s.push_str("       PAPELERÍA & SERVICIOS PUNTO POS      \n");
        s.push_str("            TICKET DE COMPRA                \n");
        s.push_str("============================================\n");
        s.push_str(&format!("Folio:      {}\n", venta.folio));
        s.push_str(&format!(
            "Fecha:      {}\n",
            venta.fecha_hora.format("%d/%m/%Y %H:%M:%S")
        ));
        s.push_str(&format!("Cajero:     {}\n", venta.cajero));
        s.push_str(&format!("Método:     {}\n", venta.metodo_pago));
        s.push_str("--------------------------------------------\n");
        s.push_str("CANT  DESCRIPCIÓN               IMPORTE     \n");
        s.push_str("--------------------------------------------\n");
        for i in &venta.items {
            let desc: String = i.descripcion.chars().take(24).collect();
            s.push_str(&format!("{:<5} {:<24} ${:>9.2}\n", i.cantidad, desc, i.importe));
            if i.descuento > 0.0 {
                s.push_str(&format!("      Desc. aplicado: -${:.2}\n", i.descuento));
            }
        }
        s.push_str("--------------------------------------------\n");
        s.push_str(&format!("Subtotal:                       ${:>9.2}\n", venta.subtotal));
        s.push_str(&format!("Descuentos:                    -${:>9.2}\n", venta.descuento_total));
        s.push_str(&format!("IVA (16%):                      ${:>9.2}\n", venta.iva));
        s.push_str(&format!("TOTAL:                          ${:>9.2}\n", venta.total));
        s.push_str(&format!("Paga con:                       ${:>9.2}\n", venta.paga_con));
        s.push_str(&format!("Cambio:                         ${:>9.2}\n", venta.cambio));
        s.push_str("============================================\n");
        s.push_str("      ¡Gracias por su preferencia!          \n");
        s.push_str(&format!("Generado: {}\n", Local::now().format("%d/%m/%Y %H:%M")));
        s
    }

    pub fn guardar_documento_txt(ruta: &Path, contenido: &str) -> Result<(), String> {
        if let Some(padre) = ruta.parent() {
            fs::create_dir_all(padre)
                .map_err(|e| format!("No se pudo crear carpeta destino: {e}"))?;
        }
        fs::write(ruta, contenido).map_err(|e| format!("Error guardando documento TXT: {e}"))
    }
}
