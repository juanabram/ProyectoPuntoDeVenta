package application.modelo.servicio;

import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.imageio.ImageIO;

import application.modelo.datos.RepositorioDatos;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperPrintManager;
import net.sf.jasperreports.engine.JasperReport;

// Servicio de compilacion, vista previa y exportacion PDF con JasperReports
public class ServicioReportes {

    public static final String CARPETA_REPORTES = "reportes";
    public static final String ARCHIVO_LOGO = CARPETA_REPORTES + File.separator + "logo_papeleria.png";

    private static final DateTimeFormatter FMT_FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final DateTimeFormatter FMT_SQL_FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final RepositorioDatos repo = RepositorioDatos.getInstancia();
    private final Map<String, JasperReport> cacheCompilados = new ConcurrentHashMap<>();

    // Mapeo de los 13 reportes minimos obligatorios hacia sus plantillas .jrxml
    private static final Map<String, String> PLANTILLAS = new LinkedHashMap<>();
    static {
        PLANTILLAS.put("1. Inventario General", "inv_general.jrxml");
        PLANTILLAS.put("2. Inventario por Categoría", "inv_por_categoria.jrxml");
        PLANTILLAS.put("3. Inventario por Subcategoría", "inv_por_subcategoria.jrxml");
        PLANTILLAS.put("4. Productos con Bajo Stock", "inv_bajo_stock.jrxml");
        PLANTILLAS.put("5. Ventas Diarias", "vta_diarias.jrxml");
        PLANTILLAS.put("6. Ventas por Periodo", "vta_por_periodo.jrxml");
        PLANTILLAS.put("7. Ventas por Categoría", "vta_por_categoria.jrxml");
        PLANTILLAS.put("8. Productos Más Vendidos", "vta_mas_vendidos.jrxml");
        PLANTILLAS.put("9. Devoluciones por Periodo", "dev_por_periodo.jrxml");
        PLANTILLAS.put("10. Productos Devueltos", "dev_productos_devueltos.jrxml");
        PLANTILLAS.put("11. Resumen Ejecutivo - Ingresos por Periodo", "exe_ingresos_periodo.jrxml");
        PLANTILLAS.put("12. Resumen Ejecutivo - Comparativo Mensual", "exe_comparativo_mensual.jrxml");
        PLANTILLAS.put("13. Resumen Ejecutivo - Estadísticas Generales", "exe_estadisticas_generales.jrxml");
    }

    public String resolverPlantilla(String tipoReporte) {
        if (tipoReporte == null) {
            throw new IllegalArgumentException("Seleccione un tipo de reporte válido.");
        }
        String plantilla = PLANTILLAS.get(tipoReporte);
        if (plantilla != null) return plantilla;

        for (Map.Entry<String, String> entry : PLANTILLAS.entrySet()) {
            if (tipoReporte.equalsIgnoreCase(entry.getKey()) || tipoReporte.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        throw new IllegalArgumentException("No se encontró una plantilla .jrxml para el reporte: " + tipoReporte);
    }

    public Map<String, Object> construirParametros(String tipoReporte, LocalDate inicio, LocalDate fin,
                                                   String categoria, String subcategoria) {
        LocalDate fechaIni = (inicio != null) ? inicio : LocalDate.of(2000, 1, 1);
        LocalDate fechaFin = (fin != null) ? fin : LocalDate.of(2099, 12, 31);
        if (fechaFin.isBefore(fechaIni)) {
            LocalDate tmp = fechaIni;
            fechaIni = fechaFin;
            fechaFin = tmp;
        }

        LocalDate fechaDia = (inicio != null) ? inicio : LocalDate.now();
        String cat = (categoria != null && !categoria.trim().isEmpty()) ? categoria.trim() : "Todas las categorías";
        String sub = (subcategoria != null && !subcategoria.trim().isEmpty()) ? subcategoria.trim() : "Todas";

        StringBuilder descFiltro = new StringBuilder();
        if (tipoReporte != null && tipoReporte.startsWith("5.")) {
            descFiltro.append("Día: ").append(fechaDia.format(FMT_SQL_FECHA));
        } else if (inicio != null || fin != null) {
            descFiltro.append("Periodo: ")
                .append(inicio != null ? inicio.format(FMT_SQL_FECHA) : "Inicio")
                .append(" a ")
                .append(fin != null ? fin.format(FMT_SQL_FECHA) : "Hoy");
        } else {
            descFiltro.append("Periodo: Histórico completo");
        }

        if (!cat.equalsIgnoreCase("Todas las categorías")) {
            descFiltro.append(" | Cat: ").append(cat);
        }
        if (!sub.equalsIgnoreCase("Todas")) {
            descFiltro.append(" | Subcat: ").append(sub);
        }

        File logoFile = new File(ARCHIVO_LOGO);
        String rutaLogo = logoFile.exists() ? logoFile.getAbsolutePath() : ARCHIVO_LOGO;

        Map<String, Object> params = new HashMap<>();
        params.put("P_LOGO", rutaLogo);
        params.put("P_FECHA_INICIO", fechaIni.format(FMT_SQL_FECHA) + " 00:00:00");
        params.put("P_FECHA_FIN", fechaFin.format(FMT_SQL_FECHA) + " 23:59:59");
        params.put("P_FECHA_DIA", fechaDia.format(FMT_SQL_FECHA) + "%");
        params.put("P_CATEGORIA", cat);
        params.put("P_SUBCATEGORIA", sub);
        params.put("P_FILTRO_DESC", descFiltro.toString());
        return params;
    }

    public JasperPrint compilarYLlenar(String tipoReporte, LocalDate inicio, LocalDate fin,
                                       String categoria, String subcategoria) throws JRException {
        String archivoJrxml = resolverPlantilla(tipoReporte);
        File fileJrxml = new File(CARPETA_REPORTES, archivoJrxml);
        if (!fileJrxml.exists()) {
            throw new JRException("No se encontró la plantilla JRXML: " + fileJrxml.getAbsolutePath());
        }

        JasperReport compilado = cacheCompilados.get(archivoJrxml);
        if (compilado == null) {
            compilado = JasperCompileManager.compileReport(fileJrxml.getAbsolutePath());
            cacheCompilados.put(archivoJrxml, compilado);
        }

        Connection conexion = repo.obtenerConexionJDBC();
        if (conexion == null) {
            throw new JRException("No se pudo obtener la conexión JDBC activa desde RepositorioDatos.");
        }

        Map<String, Object> parametros = construirParametros(tipoReporte, inicio, fin, categoria, subcategoria);
        return JasperFillManager.fillReport(compilado, parametros, conexion);
    }

    // Renderiza una pagina del JasperPrint a una imagen JavaFX pura (sin Swing)
    public javafx.scene.image.Image renderizarPaginaJavaFX(JasperPrint print, int indicePagina, float zoom)
            throws JRException, IOException {
        if (print == null || print.getPages() == null || print.getPages().isEmpty()) {
            return null;
        }
        int idx = Math.max(0, Math.min(indicePagina, print.getPages().size() - 1));
        float escala = Math.max(0.5f, Math.min(zoom, 3.0f));

        Image awtImg = JasperPrintManager.printPageToImage(print, idx, escala);
        BufferedImage buffered;
        if (awtImg instanceof BufferedImage) {
            buffered = (BufferedImage) awtImg;
        } else {
            buffered = new BufferedImage(awtImg.getWidth(null), awtImg.getHeight(null), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = buffered.createGraphics();
            g.drawImage(awtImg, 0, 0, null);
            g.dispose();
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(buffered, "png", baos);
        return new javafx.scene.image.Image(new ByteArrayInputStream(baos.toByteArray()));
    }

    public void exportarAPDF(JasperPrint print, File archivoDestino) throws JRException {
        if (print == null) {
            throw new IllegalArgumentException("No hay ningún reporte compilado para exportar.");
        }
        if (archivoDestino == null) {
            throw new IllegalArgumentException("Debe seleccionar un archivo destino (.pdf).");
        }
        JasperExportManager.exportReportToPdfFile(print, archivoDestino.getAbsolutePath());
    }

    public String construirResumenDetalles(String tipoReporte, LocalDate inicio, LocalDate fin,
                                           String categoria, String subcategoria,
                                           JasperPrint print, File ultimoPdfExportado) {
        String plantilla = resolverPlantilla(tipoReporte);
        Map<String, Object> params = construirParametros(tipoReporte, inicio, fin, categoria, subcategoria);
        int paginas = (print != null && print.getPages() != null) ? print.getPages().size() : 0;

        StringBuilder sb = new StringBuilder();
        sb.append("Motor de Reportes : JasperReports 6.21.3 (Conexión JDBC real)\n");
        sb.append("Base de Datos     : ").append(RepositorioDatos.ARCHIVO_BD).append(" (Conexion_Access)\n");
        sb.append("Reporte           : ").append(tipoReporte).append("\n");
        sb.append("Plantilla JRXML   : ").append(CARPETA_REPORTES).append("/").append(plantilla).append("\n");
        sb.append("Logotipo          : ").append(params.get("P_LOGO")).append("\n");
        sb.append("Generado          : ").append(LocalDateTime.now().format(FMT_FECHA_HORA)).append("\n");
        sb.append("Filtros           : ").append(params.get("P_FILTRO_DESC")).append("\n");
        sb.append("Páginas generadas : ").append(paginas).append("\n");
        if (ultimoPdfExportado != null) {
            sb.append("Último PDF        : ").append(ultimoPdfExportado.getAbsolutePath()).append("\n");
        }
        return sb.toString();
    }

    public String sugerirNombrePdf(String tipoReporte) {
        String base = (tipoReporte == null ? "Reporte" : tipoReporte)
            .replaceAll("^\\d+\\.\\s*", "")
            .replaceAll("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ]+", "_")
            .replaceAll("^_|_$", "");
        String fecha = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        return base + "_" + fecha + ".pdf";
    }
}
