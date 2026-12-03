pub mod servicio_devoluciones;
pub mod servicio_inventario;
pub mod servicio_productos;
pub mod servicio_ventas;

pub use servicio_devoluciones::ServicioDevoluciones;
pub use servicio_inventario::ServicioInventario;
pub use servicio_productos::ServicioProductos;
pub use servicio_ventas::{ServicioVentas, TotalesCarrito};
