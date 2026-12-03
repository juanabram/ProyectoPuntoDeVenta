# Punto de Venta - Papelería (Versión Rust)

Migración en **Rust** del sistema Punto de Venta manteniendo la arquitectura original por capas (`app`, `controlador`, `modelo/{datos,ia,reporte,servicio}`, `vista`), reutilizando la misma base de datos Access (`PuntoDeVenta.accdb`) y las vistas convertidas a XML (`src/application/vista/PuntoDeVenta.xml` + `estilos.css`).

## Estructura del Proyecto

- `src/main.rs` y `src/application/app/main.rs`: Punto de entrada desktop con `tao` + `wry` (Edge WebView2) y reloj en vivo.
- `src/application/vista/`: `PuntoDeVenta.xml`, `estilos.css` y `vista_loader.rs` (cargador XML/CSS en tiempo de ejecución).
- `src/application/controlador/`: `Controlador`, `VistaControlador` y `ControladorIA`.
- `src/application/modelo/datos/`: `ConexionBD`, `ConexionAccess`, `BaseDatos` y `RepositorioDatos` mediante `odbc-api` (driver ODBC Access 64 bits).
- `src/application/modelo/servicio/`: `ServicioVentas`, `ServicioProductos`, `ServicioInventario` y `ServicioDevoluciones`.
- `src/application/modelo/ia/`: `ClienteOllama` (`qwen3.5:2b`) y `ServicioInteligenciaNegocio` con motor heurístico local de respaldo.
- `src/application/modelo/reporte/`: `IReporte`, `ReporteBase` y `ReporteJasper` para las 13 plantillas `.jrxml`, vista previa paginada y exportación PDF con `printpdf`.

## Requisitos y Ejecución

1. Windows con driver **Microsoft Access Database Engine (ODBC 64 bits)** y **Microsoft Edge WebView2 Runtime**.
2. Toolchain Rust (`x86_64-pc-windows-gnu` o MSVC).
3. Ejecutar desde esta carpeta:

```powershell
cargo test
cargo run
```

También puedes iniciar directamente con `.\Ejecutar_POS.bat`.
