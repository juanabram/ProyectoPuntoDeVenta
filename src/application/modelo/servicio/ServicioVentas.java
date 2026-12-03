package application.modelo.servicio;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import application.modelo.ItemVenta;
import application.modelo.Producto;
import application.modelo.Venta;
import application.modelo.datos.RepositorioDatos;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

// Manejo del carrito, calculo de totales, pagos, servicios rapidos y cobro de ventas
public class ServicioVentas {

    public static final double TASA_IVA = 0.16;
    public static final String PREFIJO_SERVICIO = "SRV-";
    public static final String METODO_EFECTIVO = "Efectivo";
    public static final List<String> METODOS_PAGO = List.of(
        METODO_EFECTIVO, "Tarjeta de Débito", "Tarjeta de Crédito", "Transferencia Bancaria"
    );

    // Servicios rapidos de papeleria disponibles en mostrador
    public enum ServicioRapido {
        COPIA_BN("SRV-COP-BN", "Copia Blanco y Negro", 1.50),
        IMPRESION_COLOR("SRV-IMP-COL", "Impresión a Color", 5.00),
        ENGARGOLADO("SRV-ENG", "Servicio de Engargolado", 35.00),
        ENMICADO("SRV-ENM", "Servicio de Enmicado", 15.00);

        private final String codigo;
        private final String descripcion;
        private final double precio;

        ServicioRapido(String codigo, String descripcion, double precio) {
            this.codigo = codigo;
            this.descripcion = descripcion;
            this.precio = precio;
        }

        public String getCodigo() { return codigo; }
        public String getDescripcion() { return descripcion; }
        public double getPrecio() { return precio; }
    }

    private final RepositorioDatos repo;
    private final ObservableList<ItemVenta> carrito = FXCollections.observableArrayList();
    private String ultimoTicketGenerado;

    public ServicioVentas() {
        this(RepositorioDatos.getInstancia());
    }

    public ServicioVentas(RepositorioDatos repositorio) {
        this.repo = repositorio;
    }

    public ObservableList<ItemVenta> getCarrito() {
        return carrito;
    }

    public String getUltimoTicketGenerado() {
        return ultimoTicketGenerado;
    }

    public boolean esPagoEnEfectivo(String metodoPago) {
        return METODO_EFECTIVO.equalsIgnoreCase(metodoPago != null ? metodoPago.trim() : "");
    }

    public double calcularCambio(double pagaCon) {
        return redondear2(Math.max(0.0, pagaCon - calcularTotal()));
    }

    public double calcularCambio(String textoPagaCon) {
        if (textoPagaCon == null || textoPagaCon.trim().isEmpty()) {
            return 0.0;
        }
        try {
            return calcularCambio(Double.parseDouble(textoPagaCon.trim()));
        } catch (NumberFormatException ex) {
            return 0.0;
        }
    }

    public List<String> obtenerCodigosProductosEnCarrito() {
        return carrito.stream()
            .map(ItemVenta::getCodigo)
            .filter(c -> c != null && !c.toUpperCase(Locale.ROOT).startsWith(PREFIJO_SERVICIO))
            .distinct()
            .toList();
    }

    private static double redondear2(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }

    public synchronized String agregarArticulo(String codigo, int cantidad) throws IllegalArgumentException {
        if (codigo == null || codigo.trim().isEmpty()) {
            throw new IllegalArgumentException("Debe proporcionar un código de barras válido.");
        }
        if (cantidad <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser mayor a cero.");
        }

        Producto p = repo.buscarProductoPorCodigo(codigo.trim());
        if (p == null) {
            throw new IllegalArgumentException("El producto con código '" + codigo + "' no existe en el catálogo.");
        }
        if (!"Activo".equalsIgnoreCase(p.getEstado())) {
            throw new IllegalArgumentException("El producto '" + p.getNombre() + "' se encuentra dado de baja (Inactivo).");
        }

        ItemVenta existente = null;
        for (ItemVenta item : carrito) {
            if (item.getCodigo().equalsIgnoreCase(p.getCodigo())) {
                existente = item;
                break;
            }
        }

        int cantidadTotal = cantidad;
        if (existente != null) {
            cantidadTotal += existente.getCantidad();
        }

        if (cantidadTotal > p.getStock()) {
            throw new IllegalArgumentException("Stock insuficiente para '" + p.getNombre() + "'. Existencias disponibles: " + p.getStock());
        }

        if (existente != null) {
            existente.setCantidad(cantidadTotal);
        } else {
            int num = carrito.size() + 1;
            ItemVenta nuevo = new ItemVenta(num, p.getCodigo(), p.getNombre(), p.getPrecio(), cantidad, 0.0);
            carrito.add(nuevo);
        }
        renumerarCarrito();
        return p.getNombre();
    }

    public synchronized void quitarArticulo(ItemVenta item) {
        if (item != null) {
            carrito.remove(item);
            renumerarCarrito();
        }
    }

    public synchronized void modificarCantidad(ItemVenta item, int nuevaCantidad) throws IllegalArgumentException {
        if (item == null) return;
        if (nuevaCantidad <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser de al menos 1 unidad.");
        }
        Producto p = repo.buscarProductoPorCodigo(item.getCodigo());
        if (p != null && nuevaCantidad > p.getStock()) {
            throw new IllegalArgumentException("Stock insuficiente para '" + p.getNombre() + "'. Existencias disponibles: " + p.getStock());
        }
        item.setCantidad(nuevaCantidad);
    }

    public synchronized void aplicarDescuento(ItemVenta item, double montoDescuento) throws IllegalArgumentException {
        if (item == null) return;
        if (montoDescuento < 0) {
            throw new IllegalArgumentException("El descuento no puede ser negativo.");
        }
        double subtotalBruto = redondear2(item.getPrecio() * item.getCantidad());
        if (montoDescuento > subtotalBruto) {
            throw new IllegalArgumentException("El descuento no puede exceder el importe total del producto ($" + String.format("%.2f", subtotalBruto) + ").");
        }
        item.setDescuento(redondear2(montoDescuento));
    }

    public synchronized void vaciarCarrito() {
        carrito.clear();
    }

    private void renumerarCarrito() {
        for (int i = 0; i < carrito.size(); i++) {
            carrito.get(i).setNumero(i + 1);
        }
    }

    // Cálculos de Totales con redondeo consistente a 2 decimales
    public int calcularTotalArticulos() {
        int total = 0;
        for (ItemVenta item : carrito) {
            total += item.getCantidad();
        }
        return total;
    }

    public double calcularSubtotal() {
        double sub = 0.0;
        for (ItemVenta item : carrito) {
            sub += (item.getPrecio() * item.getCantidad());
        }
        return redondear2(sub);
    }

    public double calcularDescuentos() {
        double desc = 0.0;
        for (ItemVenta item : carrito) {
            desc += item.getDescuento();
        }
        return redondear2(desc);
    }

    public double calcularIVA() {
        double baseGravable = Math.max(0.0, redondear2(calcularSubtotal() - calcularDescuentos()));
        return redondear2(baseGravable * TASA_IVA);
    }

    public double calcularTotal() {
        double base = Math.max(0.0, redondear2(calcularSubtotal() - calcularDescuentos()));
        return redondear2(base + calcularIVA());
    }

    // Valida el texto de pago en efectivo y liquida la venta
    public synchronized Venta liquidarVenta(String metodoPago, String textoPagaCon, boolean imprimirTicket) throws IllegalArgumentException {
        if (carrito.isEmpty()) {
            throw new IllegalArgumentException("Agregue productos antes de cobrar.");
        }
        double pagaCon;
        if (esPagoEnEfectivo(metodoPago)) {
            String limpio = textoPagaCon != null ? textoPagaCon.trim() : "";
            if (limpio.isEmpty()) {
                throw new IllegalArgumentException("Ingrese con cuánto paga el cliente.");
            }
            try {
                pagaCon = Double.parseDouble(limpio);
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("Ingrese un valor numérico correcto para el pago.");
            }
        } else {
            pagaCon = calcularTotal();
        }
        return liquidarVenta(metodoPago, pagaCon, imprimirTicket);
    }

    // Registra la venta de forma transaccional y limpia el carrito solo si la BD confirma
    public synchronized Venta liquidarVenta(String metodoPago, double pagaCon, boolean imprimirTicket) throws IllegalArgumentException {
        if (carrito.isEmpty()) {
            throw new IllegalArgumentException("El carrito de venta está vacío.");
        }
        String metodo = (metodoPago != null && !metodoPago.trim().isEmpty()) ? metodoPago.trim() : METODO_EFECTIVO;
        double subtotal = calcularSubtotal();
        double descuentos = calcularDescuentos();
        double iva = calcularIVA();
        double total = calcularTotal();
        double montoRecibido = esPagoEnEfectivo(metodo) ? redondear2(pagaCon) : total;

        if (esPagoEnEfectivo(metodo) && montoRecibido < total) {
            throw new IllegalArgumentException(
                String.format("El monto recibido ($%.2f) es menor al total a pagar ($%.2f).", montoRecibido, total));
        }

        double cambio = esPagoEnEfectivo(metodo) ? redondear2(Math.max(0.0, montoRecibido - total)) : 0.0;
        String folio = repo.siguienteFolioVenta();

        List<ItemVenta> copiaItems = new ArrayList<>(carrito);
        Venta venta = new Venta(
            folio, "Cajero Activo", copiaItems,
            subtotal, descuentos, iva, total,
            metodo, montoRecibido, cambio
        );

        boolean guardada = repo.registrarVenta(venta);
        if (!guardada) {
            throw new IllegalStateException("No se pudo registrar la venta en la base de datos. La transacción fue revertida.");
        }

        ultimoTicketGenerado = imprimirTicket ? generarTextoTicket(venta) : null;
        vaciarCarrito();
        return venta;
    }

    // Agrega un servicio rapido del catalogo sin descontar stock fisico
    public synchronized String agregarServicioRapido(ServicioRapido servicio, int cantidad) {
        if (servicio == null) {
            throw new IllegalArgumentException("Seleccione un servicio válido.");
        }
        return agregarServicioRapido(servicio.getCodigo(), servicio.getDescripcion(), servicio.getPrecio(), cantidad);
    }

    // Agrega un servicio rapido de papeleria (copias, impresiones, engargolado, enmicado) sin descontar stock fisico
    public synchronized String agregarServicioRapido(String codigo, String descripcion, double precioUnitario, int cantidad) {
        int cant = Math.max(1, cantidad);
        for (ItemVenta item : carrito) {
            if (item.getCodigo().equalsIgnoreCase(codigo)) {
                item.setCantidad(item.getCantidad() + cant);
                return "Servicio actualizado: " + descripcion + " (x" + item.getCantidad() + ")";
            }
        }
        carrito.add(new ItemVenta(carrito.size() + 1, codigo, descripcion, precioUnitario, cant, 0.0));
        renumerarCarrito();
        return "Servicio agregado: " + descripcion + " (x" + cant + ")";
    }

    public String obtenerTicketVenta(Venta venta) {
        return ultimoTicketGenerado != null ? ultimoTicketGenerado : generarTextoTicket(venta);
    }

    public void guardarDocumentoTexto(File destino, String contenido) throws IOException {
        if (destino == null) {
            throw new IllegalArgumentException("Seleccione un archivo de destino válido.");
        }
        Files.writeString(destino.toPath(), contenido != null ? contenido : "", StandardCharsets.UTF_8);
    }

    // Arma el ticket en texto plano
    public String generarTextoTicket(Venta v) {
        StringBuilder sb = new StringBuilder();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
        sb.append("========================================\n");
        sb.append("               PAPELERÍA                \n");
        sb.append("          PUNTO DE VENTA UAT            \n");
        sb.append("        TAMPICO, TAMAULIPAS, MÉXICO     \n");
        sb.append("========================================\n");
        sb.append("Folio Ticket: ").append(v.getFolio()).append("\n");
        sb.append("Fecha/Hora  : ").append(v.getFechaHora().format(fmt)).append("\n");
        sb.append("Atendido por: ").append(v.getCajero()).append("\n");
        sb.append("----------------------------------------\n");
        sb.append(String.format("%-18s %4s %7s %8s\n", "PRODUCTO", "CANT", "PRECIO", "IMPORTE"));
        sb.append("----------------------------------------\n");
        for (ItemVenta item : v.getItems()) {
            String desc = item.getDescripcion();
            if (desc.length() > 18) desc = desc.substring(0, 18);
            sb.append(String.format("%-18s %4d %7.2f %8.2f\n",
                desc, item.getCantidad(), item.getPrecio(), item.getImporte()));
        }
        sb.append("----------------------------------------\n");
        sb.append(String.format("SUBTOTAL      : $%10.2f\n", v.getSubtotal()));
        sb.append(String.format("DESCUENTO     : $%10.2f\n", v.getDescuentoTotal()));
        sb.append(String.format("IVA (16%%)     : $%10.2f\n", v.getIva()));
        sb.append(String.format("TOTAL A PAGAR : $%10.2f\n", v.getTotal()));
        sb.append(String.format("MÉTODO DE PAGO: %s\n", v.getMetodoPago()));
        if ("Efectivo".equalsIgnoreCase(v.getMetodoPago())) {
            sb.append(String.format("PAGA CON      : $%10.2f\n", v.getPagaCon()));
            sb.append(String.format("SU CAMBIO     : $%10.2f\n", v.getCambio()));
        }
        sb.append("========================================\n");
        sb.append("    ¡GRACIAS POR SU COMPRA! VUELVA PRONTO \n");
        sb.append("========================================\n");
        return sb.toString();
    }
}
