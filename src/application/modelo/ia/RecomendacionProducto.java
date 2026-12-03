package application.modelo.ia;

// Producto sugerido para complementar el carrito actual
public class RecomendacionProducto {

    private final String codigo;
    private final String nombre;
    private final double precio;
    private final String razon;
    private final int confianzaPorcentaje;

    public RecomendacionProducto(String codigo, String nombre, double precio, String razon, int confianzaPorcentaje) {
        this.codigo = codigo;
        this.nombre = nombre;
        this.precio = precio;
        this.razon = razon;
        this.confianzaPorcentaje = Math.max(0, Math.min(100, confianzaPorcentaje));
    }

    public String getCodigo() { return codigo; }
    public String getNombre() { return nombre; }
    public double getPrecio() { return precio; }
    public String getRazon() { return razon; }
    public int getConfianzaPorcentaje() { return confianzaPorcentaje; }

    @Override
    public String toString() {
        return String.format("%s %s ($%.2f) - %s (%d%%)", codigo, nombre, precio, razon, confianzaPorcentaje);
    }
}
