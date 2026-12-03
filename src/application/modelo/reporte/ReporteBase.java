package application.modelo.reporte;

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
import java.util.Locale;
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

// Clase abstracta base para compilacion, llenado JDBC, vista previa JavaFX y exportacion PDF
public abstract class ReporteBase implements IReporte {

    public static final String CARPETA_REPORTES = "reportes";
    public static final String ARCHIVO_LOGO = CARPETA_REPORTES + File.separator + "logo_papeleria.png";

    protected static final DateTimeFormatter FMT_SQL_FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter FMT_ARCHIVO_FECHA = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter FMT_FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final Map<String, JasperReport> CACHE_COMPILADOS = new ConcurrentHashMap<>();

    private static final float ZOOM_INICIAL = 1.35f;
    private static final float ZOOM_MINIMO = 0.75f;
    private static final float ZOOM_MAXIMO = 2.50f;
    private static final float ZOOM_PASO = 0.20f;

    protected final LocalDate fechaInicio;
    protected final LocalDate fechaFin;

    private final Map<String, javafx.scene.image.Image> cachePaginas = new HashMap<>();
    private JasperPrint impresionActual;
    private int paginaActual = 0;
    private float zoomActual = ZOOM_INICIAL;
    private File ultimoPdfExportado;

    protected ReporteBase(LocalDate fechaInicio, LocalDate fechaFin) {
        if (fechaInicio != null && fechaFin != null && fechaFin.isBefore(fechaInicio)) {
            this.fechaInicio = fechaFin;
            this.fechaFin = fechaInicio;
        } else {
            this.fechaInicio = fechaInicio;
            this.fechaFin = fechaFin;
        }
    }

    protected abstract String construirDescripcionFiltros();

    protected abstract void agregarParametrosEspecificos(Map<String, Object> parametros);

    protected LocalDate getFechaInicioEfectiva() {
        return (fechaInicio != null) ? fechaInicio : LocalDate.of(2000, 1, 1);
    }

    protected LocalDate getFechaFinEfectiva() {
        return (fechaFin != null) ? fechaFin : LocalDate.of(2099, 12, 31);
    }

    protected String describirPeriodo() {
        if (fechaInicio != null || fechaFin != null) {
            return "Periodo: "
                + (fechaInicio != null ? fechaInicio.format(FMT_SQL_FECHA) : "Inicio")
                + " a "
                + (fechaFin != null ? fechaFin.format(FMT_SQL_FECHA) : "Hoy");
        }
        return "Periodo: Histórico completo";
    }

    @Override
    public Map<String, Object> construirParametros() {
        File archivoLogo = new File(ARCHIVO_LOGO);
        String rutaLogo = archivoLogo.exists() ? archivoLogo.getAbsolutePath() : ARCHIVO_LOGO;

        Map<String, Object> parametros = new HashMap<>();
        parametros.put("P_LOGO", rutaLogo);
        parametros.put("P_FECHA_INICIO", getFechaInicioEfectiva().format(FMT_SQL_FECHA) + " 00:00:00");
        parametros.put("P_FECHA_FIN", getFechaFinEfectiva().format(FMT_SQL_FECHA) + " 23:59:59");
        parametros.put("P_FILTRO_DESC", construirDescripcionFiltros());
        agregarParametrosEspecificos(parametros);
        return parametros;
    }

    @Override
    public JasperPrint generar(Connection conexion) throws JRException {
        if (conexion == null) {
            throw new JRException("No se pudo obtener una conexión JDBC activa.");
        }
        String plantilla = getArchivoPlantilla();
        File archivoJrxml = new File(CARPETA_REPORTES, plantilla);
        if (!archivoJrxml.exists()) {
            throw new JRException("No se encontró la plantilla JRXML: " + archivoJrxml.getAbsolutePath());
        }

        JasperReport compilado = CACHE_COMPILADOS.get(plantilla);
        if (compilado == null) {
            compilado = JasperCompileManager.compileReport(archivoJrxml.getAbsolutePath());
            CACHE_COMPILADOS.put(plantilla, compilado);
        }

        return JasperFillManager.fillReport(compilado, construirParametros(), conexion);
    }

    @Override
    public void exportarPdf(JasperPrint impresion, File archivoDestino) throws JRException {
        if (impresion == null) {
            throw new IllegalArgumentException("No hay ningún reporte compilado para exportar.");
        }
        if (archivoDestino == null) {
            throw new IllegalArgumentException("Debe seleccionar un archivo destino (.pdf).");
        }
        JasperExportManager.exportReportToPdfFile(impresion, archivoDestino.getAbsolutePath());
    }

    @Override
    public String sugerirNombrePdf() {
        String base = getNombre()
            .replaceAll("^\\d+\\.\\s*", "")
            .replaceAll("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ]+", "_")
            .replaceAll("^_|_$", "");
        return base + "_" + LocalDate.now().format(FMT_ARCHIVO_FECHA) + ".pdf";
    }

    public JasperPrint generar() throws JRException {
        return generar(RepositorioDatos.getInstancia().obtenerConexionJDBC());
    }

    public static File normalizarArchivoPdf(File destino) {
        if (destino == null) return null;
        if (!destino.getName().toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            return new File(destino.getParentFile(), destino.getName() + ".pdf");
        }
        return destino;
    }

    // Genera el reporte con la conexion activa y opcionalmente exporta a PDF
    public void ejecutar(File archivoPdfDestino) throws JRException {
        JasperPrint impresion = generar();
        File destinoFinal = normalizarArchivoPdf(archivoPdfDestino);
        if (destinoFinal != null) {
            exportarPdf(impresion, destinoFinal);
            this.ultimoPdfExportado = destinoFinal;
        }
        this.impresionActual = impresion;
        this.cachePaginas.clear();
        this.paginaActual = 0;
    }

    public boolean tienePaginas() {
        return getTotalPaginas() > 0;
    }

    public int getTotalPaginas() {
        return (impresionActual != null && impresionActual.getPages() != null)
            ? impresionActual.getPages().size() : 0;
    }

    public int getPaginaActual() {
        return paginaActual;
    }

    public File getUltimoPdfExportado() {
        return ultimoPdfExportado;
    }

    public boolean puedeRetrocederPagina() {
        return tienePaginas() && paginaActual > 0;
    }

    public boolean puedeAvanzarPagina() {
        return tienePaginas() && paginaActual < getTotalPaginas() - 1;
    }

    public boolean paginaAnterior() {
        if (!puedeRetrocederPagina()) return false;
        paginaActual--;
        return true;
    }

    public boolean paginaSiguiente() {
        if (!puedeAvanzarPagina()) return false;
        paginaActual++;
        return true;
    }

    public boolean disminuirZoom() {
        if (!tienePaginas() || zoomActual <= ZOOM_MINIMO) return false;
        zoomActual = Math.max(ZOOM_MINIMO, zoomActual - ZOOM_PASO);
        return true;
    }

    public boolean aumentarZoom() {
        if (!tienePaginas() || zoomActual >= ZOOM_MAXIMO) return false;
        zoomActual = Math.min(ZOOM_MAXIMO, zoomActual + ZOOM_PASO);
        return true;
    }

    public javafx.scene.image.Image renderizarPaginaActual() throws JRException, IOException {
        if (!tienePaginas()) return null;
        int total = getTotalPaginas();
        paginaActual = Math.max(0, Math.min(paginaActual, total - 1));
        String clave = paginaActual + "@" + Math.round(zoomActual * 100);
        javafx.scene.image.Image imagen = cachePaginas.get(clave);
        if (imagen == null) {
            imagen = renderizarPaginaJavaFX(impresionActual, paginaActual, zoomActual);
            if (imagen != null) cachePaginas.put(clave, imagen);
        }
        return imagen;
    }

    public String construirResumenDetalles() {
        return construirResumenDetalles(impresionActual, ultimoPdfExportado);
    }

    public String construirResumenDetalles(JasperPrint impresion, File ultimoPdfExportado) {
        Map<String, Object> parametros = construirParametros();
        int paginas = (impresion != null && impresion.getPages() != null) ? impresion.getPages().size() : 0;

        StringBuilder detalle = new StringBuilder();
        detalle.append("Motor de Reportes : JasperReports 6.21.3 (Conexión JDBC real)\n");
        detalle.append("Clase de Reporte  : ").append(getClass().getSimpleName()).append("\n");
        detalle.append("Base de Datos     : ").append(RepositorioDatos.ARCHIVO_BD).append(" (Conexion_Access)\n");
        detalle.append("Reporte           : ").append(getNombre()).append("\n");
        detalle.append("Plantilla JRXML   : ").append(CARPETA_REPORTES).append("/").append(getArchivoPlantilla()).append("\n");
        detalle.append("Logotipo          : ").append(parametros.get("P_LOGO")).append("\n");
        detalle.append("Generado          : ").append(LocalDateTime.now().format(FMT_FECHA_HORA)).append("\n");
        detalle.append("Filtros           : ").append(parametros.get("P_FILTRO_DESC")).append("\n");
        detalle.append("Páginas generadas : ").append(paginas).append("\n");
        if (ultimoPdfExportado != null) {
            detalle.append("Último PDF        : ").append(ultimoPdfExportado.getAbsolutePath()).append("\n");
        }
        return detalle.toString();
    }

    // Renderiza una pagina del JasperPrint a una imagen JavaFX pura (sin Swing)
    public static javafx.scene.image.Image renderizarPaginaJavaFX(JasperPrint impresion, int indicePagina, float zoom)
            throws JRException, IOException {
        if (impresion == null || impresion.getPages() == null || impresion.getPages().isEmpty()) {
            return null;
        }
        int indice = Math.max(0, Math.min(indicePagina, impresion.getPages().size() - 1));
        float escala = Math.max(0.5f, Math.min(zoom, 3.0f));

        Image imagenAwt = JasperPrintManager.printPageToImage(impresion, indice, escala);
        BufferedImage imagenBuffer;
        if (imagenAwt instanceof BufferedImage) {
            imagenBuffer = (BufferedImage) imagenAwt;
        } else {
            imagenBuffer = new BufferedImage(imagenAwt.getWidth(null), imagenAwt.getHeight(null), BufferedImage.TYPE_INT_ARGB);
            Graphics2D graficos = imagenBuffer.createGraphics();
            graficos.drawImage(imagenAwt, 0, 0, null);
            graficos.dispose();
        }

        ByteArrayOutputStream flujoSalida = new ByteArrayOutputStream();
        ImageIO.write(imagenBuffer, "png", flujoSalida);
        return new javafx.scene.image.Image(new ByteArrayInputStream(flujoSalida.toByteArray()));
    }
}
