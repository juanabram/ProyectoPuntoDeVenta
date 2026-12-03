package application.modelo.reporte;

import java.io.File;
import java.sql.Connection;
import java.util.Map;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperPrint;

// Contrato POO para cualquier reporte generable mediante JasperReports
public interface IReporte {

    String getNombre();

    String getArchivoPlantilla();

    Map<String, Object> construirParametros();

    JasperPrint generar(Connection conexion) throws JRException;

    void exportarPdf(JasperPrint impresion, File archivoDestino) throws JRException;

    String sugerirNombrePdf();
}
