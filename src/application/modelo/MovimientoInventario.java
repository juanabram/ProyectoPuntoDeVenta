package application.modelo;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

// Registro de entradas, salidas y ajustes de stock
public class MovimientoInventario {

    private final StringProperty codigo = new SimpleStringProperty();
    private final StringProperty producto = new SimpleStringProperty();
    private final StringProperty categoria = new SimpleStringProperty();
    private final IntegerProperty existencias = new SimpleIntegerProperty();
    private final IntegerProperty stockMinimo = new SimpleIntegerProperty();
    private final StringProperty estadoAlerta = new SimpleStringProperty();
    private final StringProperty ultimoMovimiento = new SimpleStringProperty();

    private String tipo;
    private int cantidad;
    private int existenciasPrevias;
    private String motivo;
    private LocalDateTime fechaHora;

    private static final DateTimeFormatter FORMATO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public MovimientoInventario(String codigo, String producto, String categoria,
                                int existencias, int stockMinimo, String tipoMovimiento) {
        this(codigo, producto, categoria, inferirTipo(tipoMovimiento), 0, existencias, existencias,
            stockMinimo, tipoMovimiento, LocalDateTime.now());
    }

    public MovimientoInventario(String codigo, String producto, String categoria,
                                String tipo, int cantidad, int existenciasPrevias,
                                int existenciasResultantes, int stockMinimo,
                                String motivo, LocalDateTime fechaHora) {
        this.codigo.set(codigo);
        this.producto.set(producto);
        this.categoria.set(categoria);
        this.tipo = (tipo != null && !tipo.trim().isEmpty()) ? tipo.trim() : inferirTipo(motivo);
        this.cantidad = Math.max(0, cantidad);
        this.existenciasPrevias = Math.max(0, existenciasPrevias);
        this.existencias.set(existenciasResultantes);
        this.stockMinimo.set(stockMinimo);
        this.motivo = (motivo != null && !motivo.trim().isEmpty()) ? motivo.trim() : this.tipo;
        this.fechaHora = (fechaHora != null) ? fechaHora : LocalDateTime.now();
        actualizarAlerta();
        this.ultimoMovimiento.set(formatearResumenMovimiento(this.tipo, this.motivo, this.fechaHora));
    }

    private static String inferirTipo(String detalle) {
        if (detalle == null) return "Ajuste";
        String lower = detalle.trim().toLowerCase();
        if (lower.startsWith("entrada")) return "Entrada";
        if (lower.startsWith("salida")) return "Salida";
        return "Ajuste";
    }

    private static String formatearResumenMovimiento(String tipo, String motivo, LocalDateTime fechaHora) {
        String base = (motivo != null && !motivo.trim().isEmpty()) ? motivo.trim() : tipo;
        if (tipo != null && !tipo.isEmpty() && !base.toLowerCase().startsWith(tipo.toLowerCase())
                && !"Consulta Existencias".equalsIgnoreCase(base)) {
            base = tipo + ": " + base;
        }
        return base + " (" + fechaHora.format(FORMATO) + ")";
    }

    public void actualizarAlerta() {
        if (getExistencias() <= 0) {
            this.estadoAlerta.set("SIN STOCK");
        } else if (getExistencias() <= getStockMinimo()) {
            this.estadoAlerta.set("CRÍTICO (" + getExistencias() + ")");
        } else {
            this.estadoAlerta.set("NORMAL");
        }
    }

    // Property getters
    public StringProperty codigoProperty() { return codigo; }
    public StringProperty productoProperty() { return producto; }
    public StringProperty categoriaProperty() { return categoria; }
    public IntegerProperty existenciasProperty() { return existencias; }
    public IntegerProperty stockMinimoProperty() { return stockMinimo; }
    public StringProperty estadoAlertaProperty() { return estadoAlerta; }
    public StringProperty ultimoMovimientoProperty() { return ultimoMovimiento; }

    // Getters y setters
    public String getCodigo() { return codigo.get(); }
    public void setCodigo(String val) { this.codigo.set(val); }

    public String getProducto() { return producto.get(); }
    public void setProducto(String val) { this.producto.set(val); }

    public String getCategoria() { return categoria.get(); }
    public void setCategoria(String val) { this.categoria.set(val); }

    public int getExistencias() { return existencias.get(); }
    public void setExistencias(int val) {
        this.existencias.set(val);
        actualizarAlerta();
    }

    public int getStockMinimo() { return stockMinimo.get(); }
    public void setStockMinimo(int val) {
        this.stockMinimo.set(val);
        actualizarAlerta();
    }

    public String getEstadoAlerta() { return estadoAlerta.get(); }
    public void setEstadoAlerta(String val) { this.estadoAlerta.set(val); }

    public String getUltimoMovimiento() { return ultimoMovimiento.get(); }
    public void setUltimoMovimiento(String val) { this.ultimoMovimiento.set(val); }

    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }

    public int getCantidad() { return cantidad; }
    public void setCantidad(int cantidad) { this.cantidad = Math.max(0, cantidad); }

    public int getExistenciasPrevias() { return existenciasPrevias; }
    public void setExistenciasPrevias(int existenciasPrevias) { this.existenciasPrevias = Math.max(0, existenciasPrevias); }

    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }

    public LocalDateTime getFechaHora() { return fechaHora; }
    public void setFechaHora(LocalDateTime fechaHora) { this.fechaHora = fechaHora; }
}
