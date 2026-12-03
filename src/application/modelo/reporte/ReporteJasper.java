package application.modelo.reporte;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Representacion de los 13 reportes obligatorios del sistema mediante clase concreta
public class ReporteJasper extends ReporteBase {

    public enum Tipo {
        INVENTARIO_GENERAL("1. Inventario General", "inv_general.jrxml"),
        INVENTARIO_CATEGORIA("2. Inventario por Categoría", "inv_por_categoria.jrxml"),
        INVENTARIO_SUBCATEGORIA("3. Inventario por Subcategoría", "inv_por_subcategoria.jrxml"),
        BAJO_STOCK("4. Productos con Bajo Stock", "inv_bajo_stock.jrxml"),
        VENTAS_DIARIAS("5. Ventas Diarias", "vta_diarias.jrxml"),
        VENTAS_PERIODO("6. Ventas por Periodo", "vta_por_periodo.jrxml"),
        VENTAS_CATEGORIA("7. Ventas por Categoría", "vta_por_categoria.jrxml"),
        MAS_VENDIDOS("8. Productos Más Vendidos", "vta_mas_vendidos.jrxml"),
        DEVOLUCIONES_PERIODO("9. Devoluciones por Periodo", "dev_por_periodo.jrxml"),
        PRODUCTOS_DEVUELTOS("10. Productos Devueltos", "dev_productos_devueltos.jrxml"),
        INGRESOS_PERIODO("11. Resumen Ejecutivo - Ingresos por Periodo", "exe_ingresos_periodo.jrxml"),
        COMPARATIVO_MENSUAL("12. Resumen Ejecutivo - Comparativo Mensual", "exe_comparativo_mensual.jrxml"),
        ESTADISTICAS_GENERALES("13. Resumen Ejecutivo - Estadísticas Generales", "exe_estadisticas_generales.jrxml");

        private final String titulo;
        private final String archivoJrxml;

        Tipo(String titulo, String archivoJrxml) {
            this.titulo = titulo;
            this.archivoJrxml = archivoJrxml;
        }

        public String getTitulo() { return titulo; }
        public String getArchivoJrxml() { return archivoJrxml; }

        public static Tipo desdeTitulo(String nombreReporte) {
            if (nombreReporte == null || nombreReporte.trim().isEmpty()) {
                throw new IllegalArgumentException("Seleccione un tipo de reporte válido.");
            }
            String seleccion = nombreReporte.trim();
            for (Tipo tipo : values()) {
                if (seleccion.equalsIgnoreCase(tipo.titulo) || seleccion.contains(tipo.titulo)) {
                    return tipo;
                }
            }
            throw new IllegalArgumentException("No existe una plantilla registrada para el reporte: " + nombreReporte);
        }
    }

    private final Tipo tipo;
    private final String categoria;
    private final String subcategoria;

    public ReporteJasper(Tipo tipo, LocalDate fechaInicio, LocalDate fechaFin,
                         String categoria, String subcategoria) {
        super(fechaInicio, fechaFin);
        this.tipo = tipo;
        this.categoria = (categoria != null && !categoria.trim().isEmpty())
            ? categoria.trim() : "Todas las categorías";
        this.subcategoria = (subcategoria != null && !subcategoria.trim().isEmpty())
            ? subcategoria.trim() : "Todas";
    }

    public static ReporteJasper crear(String nombreReporte, LocalDate fechaInicio, LocalDate fechaFin,
                                      String categoria, String subcategoria) {
        return new ReporteJasper(Tipo.desdeTitulo(nombreReporte), fechaInicio, fechaFin, categoria, subcategoria);
    }

    public static List<String> obtenerCatalogoNombres() {
        List<String> nombres = new ArrayList<>();
        for (Tipo tipo : Tipo.values()) {
            nombres.add(tipo.getTitulo());
        }
        return nombres;
    }

    private LocalDate obtenerFechaDia() {
        return (fechaInicio != null) ? fechaInicio : LocalDate.now();
    }

    public Tipo getTipo() {
        return tipo;
    }

    @Override
    public String getNombre() {
        return tipo.getTitulo();
    }

    @Override
    public String getArchivoPlantilla() {
        return tipo.getArchivoJrxml();
    }

    @Override
    protected String construirDescripcionFiltros() {
        StringBuilder descripcion = new StringBuilder();
        if (tipo == Tipo.VENTAS_DIARIAS) {
            descripcion.append("Día: ").append(obtenerFechaDia().format(FMT_SQL_FECHA));
        } else {
            descripcion.append(describirPeriodo());
        }
        if (!categoria.equalsIgnoreCase("Todas las categorías")) {
            descripcion.append(" | Cat: ").append(categoria);
        }
        if (!subcategoria.equalsIgnoreCase("Todas")) {
            descripcion.append(" | Subcat: ").append(subcategoria);
        }
        return descripcion.toString();
    }

    @Override
    protected void agregarParametrosEspecificos(Map<String, Object> parametros) {
        parametros.put("P_FECHA_DIA", obtenerFechaDia().format(FMT_SQL_FECHA) + "%");
        parametros.put("P_CATEGORIA", categoria);
        parametros.put("P_SUBCATEGORIA", subcategoria);
    }
}
