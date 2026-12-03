package application.modelo.servicio;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import application.modelo.Devolucion;
import application.modelo.ItemDevolucion;
import application.modelo.ItemVenta;
import application.modelo.Venta;
import application.modelo.datos.RepositorioDatos;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

// Logica de devoluciones, control anti-duplicados, calculo con descuento+IVA y comprobantes
public class ServicioDevoluciones {

    public static final List<String> MOTIVOS_DEVOLUCION = List.of(
        "Artículo defectuoso / tinta seca",
        "Tipo de rayado o medida incorrecta",
        "Empaque roto / dañado",
        "Cambio de artículo",
        "Cobro incorrecto"
    );

    private final RepositorioDatos repo;
    private final ObservableList<ItemDevolucion> itemsDevolucion = FXCollections.observableArrayList();
    private String folioVentaActual;

    public ServicioDevoluciones() {
        this(RepositorioDatos.getInstancia());
    }

    public ServicioDevoluciones(RepositorioDatos repositorio) {
        this.repo = repositorio;
    }

    public ObservableList<ItemDevolucion> getItemsDevolucion() {
        return itemsDevolucion;
    }

    public String getFolioVentaActual() {
        return folioVentaActual;
    }

    private static double redondear2(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }

    public int obtenerCantidadYaDevuelta(String folioVenta, String codigoProducto) {
        if (folioVenta == null || codigoProducto == null) return 0;
        String codigoLimpio = codigoProducto.trim();
        int totalDevuelto = 0;
        for (Devolucion dev : repo.listarDevolucionesPorVenta(folioVenta)) {
            for (ItemDevolucion item : dev.getItems()) {
                if (item.getCodigo() != null && item.getCodigo().equalsIgnoreCase(codigoLimpio)) {
                    totalDevuelto += item.getCantDevolver();
                }
            }
        }
        return totalDevuelto;
    }

    public boolean ventaYaDevueltaCompletamente() {
        if (itemsDevolucion.isEmpty()) return false;
        for (ItemDevolucion item : itemsDevolucion) {
            if (item.getCantDisponible() > 0) return false;
        }
        return true;
    }

    public Venta buscarVenta(String folio) {
        itemsDevolucion.clear();
        folioVentaActual = null;
        if (folio == null || folio.trim().isEmpty()) return null;

        Venta v = repo.buscarVentaPorFolio(folio.trim());
        if (v != null) {
            folioVentaActual = v.getFolio();
            double factorIva = 1.0 + ServicioVentas.TASA_IVA;
            for (ItemVenta item : v.getItems()) {
                int cantComprada = item.getCantidad();
                int yaDevuelta = obtenerCantidadYaDevuelta(v.getFolio(), item.getCodigo());
                // Precio unitario efectivo pagado por el cliente (aplicando descuento proporcional + IVA 16%)
                double importeNetoSinIva = Math.max(0.0, item.getImporte());
                double precioUnitarioReembolso = (cantComprada > 0)
                    ? (importeNetoSinIva / cantComprada) * factorIva
                    : 0.0;

                itemsDevolucion.add(new ItemDevolucion(
                    item.getCodigo(),
                    item.getDescripcion(),
                    precioUnitarioReembolso,
                    cantComprada,
                    yaDevuelta,
                    0
                ));
            }
        }
        return v;
    }

    public double calcularTotalReembolso() {
        double total = 0.0;
        for (ItemDevolucion item : itemsDevolucion) {
            total += item.getSubtotalReembolso();
        }
        return redondear2(total);
    }

    public void actualizarCantidadDevolver(ItemDevolucion item, int cantidad) throws IllegalArgumentException {
        if (item == null) {
            throw new IllegalArgumentException("Seleccione un artículo válido.");
        }
        int disponible = item.getCantDisponible();
        if (disponible <= 0) {
            throw new IllegalArgumentException(
                "Todas las unidades compradas de '" + item.getDescripcion() + "' ya fueron devueltas.");
        }
        if (cantidad < 0 || cantidad > disponible) {
            throw new IllegalArgumentException("La cantidad a devolver debe estar entre 0 y " + disponible + ".");
        }
        item.setCantDevolver(cantidad);
    }

    public void guardarComprobanteTexto(File destino, String contenido) throws IOException {
        if (destino == null) {
            throw new IllegalArgumentException("Seleccione un archivo de destino válido.");
        }
        Files.writeString(destino.toPath(), contenido != null ? contenido : "", StandardCharsets.UTF_8);
    }

    public Devolucion procesarDevolucion(String folioVenta, String motivo, boolean reintegrarStock) throws IllegalArgumentException {
        if (itemsDevolucion.isEmpty()) {
            throw new IllegalArgumentException("No hay ticket de venta cargado para procesar.");
        }

        String folioEfectivo = (folioVentaActual != null && !folioVentaActual.isEmpty())
            ? folioVentaActual
            : (folioVenta != null ? folioVenta.trim() : "");
        if (folioEfectivo.isEmpty()) {
            throw new IllegalArgumentException("El folio de venta original es obligatorio.");
        }

        if (ventaYaDevueltaCompletamente()) {
            throw new IllegalArgumentException("Todos los artículos del ticket " + folioEfectivo + " ya fueron devueltos previamente.");
        }

        List<ItemDevolucion> itemsEfectivos = new ArrayList<>();
        for (ItemDevolucion item : itemsDevolucion) {
            if (item.getCantDevolver() > 0) {
                int yaDevuelta = obtenerCantidadYaDevuelta(folioEfectivo, item.getCodigo());
                int disponible = Math.max(0, item.getCantComprada() - yaDevuelta);
                if (item.getCantDevolver() > disponible) {
                    throw new IllegalArgumentException(
                        "La cantidad a devolver de '" + item.getDescripcion() + "' (" + item.getCantDevolver()
                        + ") supera las unidades disponibles (" + disponible + ", ya devueltas: " + yaDevuelta + ").");
                }
                itemsEfectivos.add(item);
            }
        }

        if (itemsEfectivos.isEmpty()) {
            throw new IllegalArgumentException("Debe especificar al menos una unidad a devolver en algún producto.");
        }

        double total = calcularTotalReembolso();
        String folioDev = repo.siguienteFolioDevolucion();

        Devolucion dev = new Devolucion(
            folioDev, folioEfectivo,
            motivo != null && !motivo.trim().isEmpty() ? motivo.trim() : "Devolución en ventanilla",
            reintegrarStock, total, itemsEfectivos
        );

        boolean guardada = repo.registrarDevolucion(dev);
        if (!guardada) {
            throw new IllegalStateException("No se pudo registrar la devolución en la base de datos. La transacción fue revertida.");
        }

        itemsDevolucion.clear();
        folioVentaActual = null;
        return dev;
    }

    public String generarTextoComprobante(Devolucion dev) {
        StringBuilder sb = new StringBuilder();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
        sb.append("============================================\n");
        sb.append("                 PAPELERÍA                  \n");
        sb.append("        COMPROBANTE DE DEVOLUCIÓN           \n");
        sb.append("============================================\n");
        sb.append("Folio Devolución : ").append(dev.getFolioDevolucion()).append("\n");
        sb.append("Ticket Original  : ").append(dev.getFolioVentaOriginal()).append("\n");
        sb.append("Fecha/Hora       : ").append(dev.getFechaHora().format(fmt)).append("\n");
        sb.append("Motivo           : ").append(dev.getMotivo()).append("\n");
        sb.append("Reintegro Stock  : ").append(dev.isReintegrarInventario() ? "Sí (reintegrado)" : "No").append("\n");
        sb.append("--------------------------------------------\n");
        sb.append(String.format("%-18s %4s %9s %9s\n", "PRODUCTO", "DEV", "P.U.(IVA)", "REEMBOLSO"));
        sb.append("--------------------------------------------\n");
        for (ItemDevolucion item : dev.getItems()) {
            String desc = item.getDescripcion();
            if (desc.length() > 18) desc = desc.substring(0, 18);
            sb.append(String.format("%-18s %4d %9.2f %9.2f\n",
                desc, item.getCantDevolver(), item.getPrecio(), item.getSubtotalReembolso()));
        }
        sb.append("--------------------------------------------\n");
        sb.append(String.format("TOTAL REEMBOLSADO : $%10.2f\n", dev.getTotalReembolso()));
        sb.append("============================================\n");
        sb.append("     NOTA DE CRÉDITO / REEMBOLSO EMITIDO    \n");
        sb.append("============================================\n");
        return sb.toString();
    }
}
