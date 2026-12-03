package application.modelo.servicio;

import java.util.List;
import application.modelo.MovimientoInventario;
import application.modelo.Producto;
import application.modelo.datos.RepositorioDatos;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

// Control de existencias, movimientos atomicos y alertas de stock
public class ServicioInventario {

    public static final String FILTRO_TODAS = "Todas las existencias";
    public static final String FILTRO_NORMAL = "Solo productos con stock normal";
    public static final String FILTRO_CRITICO = "Solo productos con stock crítico";
    public static final List<String> OPCIONES_FILTRO = List.of(FILTRO_TODAS, FILTRO_NORMAL, FILTRO_CRITICO);

    public enum TipoMovimiento {
        ENTRADA("Entrada", "Compra a proveedor", "10"),
        SALIDA("Salida", "Merma / daño", "1"),
        AJUSTE("Ajuste", "Auditoría de inventario", "0");

        private final String etiqueta;
        private final String motivoSugerido;
        private final String cantidadSugerida;

        TipoMovimiento(String etiqueta, String motivoSugerido, String cantidadSugerida) {
            this.etiqueta = etiqueta;
            this.motivoSugerido = motivoSugerido;
            this.cantidadSugerida = cantidadSugerida;
        }

        public String getEtiqueta() { return etiqueta; }
        public String getMotivoSugerido() { return motivoSugerido; }
        public String getCantidadSugerida() { return cantidadSugerida; }
    }

    private final RepositorioDatos repo;
    private final ObservableList<MovimientoInventario> listaInventario = FXCollections.observableArrayList();
    private String criterioFiltroActual = FILTRO_TODAS;

    public ServicioInventario() {
        this(RepositorioDatos.getInstancia());
    }

    public ServicioInventario(RepositorioDatos repositorio) {
        this.repo = repositorio;
        recargarInventario(FILTRO_TODAS);
    }

    public ObservableList<MovimientoInventario> getListaInventario() {
        return listaInventario;
    }

    public String getCriterioFiltroActual() {
        return criterioFiltroActual;
    }

    public void recargarInventario(boolean soloBajoStock) {
        recargarInventario(soloBajoStock ? FILTRO_CRITICO : FILTRO_TODAS);
    }

    public void recargarInventario(String criterioFiltro) {
        String criterio = (criterioFiltro != null && !criterioFiltro.trim().isEmpty())
            ? criterioFiltro.trim() : FILTRO_TODAS;
        this.criterioFiltroActual = criterio;

        if (criterio.equalsIgnoreCase(FILTRO_CRITICO) || criterio.toLowerCase().contains("crítico")) {
            listaInventario.setAll(repo.listarBajoStock());
        } else if (criterio.equalsIgnoreCase(FILTRO_NORMAL) || criterio.toLowerCase().contains("normal")) {
            listaInventario.setAll(repo.listarStockNormal());
        } else {
            listaInventario.setAll(repo.listarExistencias());
        }
    }

    public void registrarEntrada(String codigo, int cantidad, String motivo) throws IllegalArgumentException {
        if (codigo == null || codigo.trim().isEmpty()) {
            throw new IllegalArgumentException("El código del producto es obligatorio.");
        }
        if (cantidad <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser mayor a 0.");
        }
        Producto p = repo.buscarProductoPorCodigo(codigo.trim());
        if (p == null) {
            throw new IllegalArgumentException("Producto no encontrado: " + codigo);
        }

        int nuevoStock = p.getStock() + cantidad;
        String motivoLimpio = (motivo != null && !motivo.trim().isEmpty()) ? motivo.trim() : "Compra a proveedor";

        boolean ok = repo.aplicarMovimientoStock(p.getCodigo(), "Entrada", cantidad, nuevoStock, motivoLimpio);
        if (!ok) {
            throw new IllegalStateException("No se pudo registrar la entrada en la base de datos.");
        }
        recargarInventario(criterioFiltroActual);
    }

    public void registrarSalida(String codigo, int cantidad, String motivo) throws IllegalArgumentException {
        if (codigo == null || codigo.trim().isEmpty()) {
            throw new IllegalArgumentException("El código del producto es obligatorio.");
        }
        if (cantidad <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser mayor a 0.");
        }
        Producto p = repo.buscarProductoPorCodigo(codigo.trim());
        if (p == null) {
            throw new IllegalArgumentException("Producto no encontrado: " + codigo);
        }
        if (p.getStock() < cantidad) {
            throw new IllegalArgumentException("Stock insuficiente. Existencias actuales: " + p.getStock());
        }

        int nuevoStock = p.getStock() - cantidad;
        String motivoLimpio = (motivo != null && !motivo.trim().isEmpty()) ? motivo.trim() : "Merma / daño";

        boolean ok = repo.aplicarMovimientoStock(p.getCodigo(), "Salida", cantidad, nuevoStock, motivoLimpio);
        if (!ok) {
            throw new IllegalStateException("No se pudo registrar la salida en la base de datos.");
        }
        recargarInventario(criterioFiltroActual);
    }

    public void registrarAjuste(String codigo, int nuevoStockFisico, String motivo) throws IllegalArgumentException {
        if (codigo == null || codigo.trim().isEmpty()) {
            throw new IllegalArgumentException("El código del producto es obligatorio.");
        }
        if (nuevoStockFisico < 0) {
            throw new IllegalArgumentException("El stock no puede ser negativo.");
        }
        Producto p = repo.buscarProductoPorCodigo(codigo.trim());
        if (p == null) {
            throw new IllegalArgumentException("Producto no encontrado: " + codigo);
        }

        int diferencia = Math.abs(nuevoStockFisico - p.getStock());
        String motivoLimpio = (motivo != null && !motivo.trim().isEmpty()) ? motivo.trim() : "Auditoría de inventario";

        boolean ok = repo.aplicarMovimientoStock(p.getCodigo(), "Ajuste", diferencia, nuevoStockFisico, motivoLimpio);
        if (!ok) {
            throw new IllegalStateException("No se pudo registrar el ajuste en la base de datos.");
        }
        recargarInventario(criterioFiltroActual);
    }

    public String registrarMovimiento(TipoMovimiento tipo, String codigo, int valor, String motivo) {
        if (tipo == null) {
            throw new IllegalArgumentException("Tipo de movimiento inválido.");
        }
        String codigoLimpio = codigo != null ? codigo.trim() : "";
        return switch (tipo) {
            case ENTRADA -> {
                registrarEntrada(codigoLimpio, valor, motivo);
                yield "Entrada de " + valor + " unidades registrada para " + codigoLimpio + ".";
            }
            case SALIDA -> {
                registrarSalida(codigoLimpio, valor, motivo);
                yield "Salida de " + valor + " unidades registrada para " + codigoLimpio + ".";
            }
            case AJUSTE -> {
                registrarAjuste(codigoLimpio, valor, motivo);
                yield "Ajuste físico actualizado a " + valor + " piezas para " + codigoLimpio + ".";
            }
        };
    }

    public int obtenerCantidadProductosCriticos() {
        return repo.listarProductosCriticos().size();
    }
}
