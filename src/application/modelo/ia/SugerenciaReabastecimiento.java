package application.modelo.ia;

// Resultado del analisis de demanda para un producto: cuanto pedir y con que urgencia
public class SugerenciaReabastecimiento {

    public static final String URGENTE = "URGENTE";
    public static final String PRONTO = "PRONTO";
    public static final String ESTABLE = "ESTABLE";

    private final String codigo;
    private final String nombre;
    private final int stockActual;
    private final int stockMinimo;
    private final double promedioDiarioVenta;
    private final double diasCobertura;
    private final int cantidadSugeridaPedido;
    private final String prioridad;

    public SugerenciaReabastecimiento(String codigo, String nombre, int stockActual, int stockMinimo,
                                      double promedioDiarioVenta, double diasCobertura,
                                      int cantidadSugeridaPedido, String prioridad) {
        this.codigo = codigo;
        this.nombre = nombre;
        this.stockActual = stockActual;
        this.stockMinimo = stockMinimo;
        this.promedioDiarioVenta = promedioDiarioVenta;
        this.diasCobertura = diasCobertura;
        this.cantidadSugeridaPedido = cantidadSugeridaPedido;
        this.prioridad = prioridad;
    }

    public String getCodigo() { return codigo; }
    public String getNombre() { return nombre; }
    public int getStockActual() { return stockActual; }
    public int getStockMinimo() { return stockMinimo; }
    public double getPromedioDiarioVenta() { return promedioDiarioVenta; }

    // Dias que alcanza el stock al ritmo actual; infinito si el producto no tiene ventas recientes
    public double getDiasCobertura() { return diasCobertura; }
    public int getCantidadSugeridaPedido() { return cantidadSugeridaPedido; }
    public String getPrioridad() { return prioridad; }

    public boolean isUrgente() { return URGENTE.equals(prioridad); }

    @Override
    public String toString() {
        return String.format("%s %s | stock %d (min %d) | %.2f/dia | pedir %d | %s",
            codigo, nombre, stockActual, stockMinimo, promedioDiarioVenta, cantidadSugeridaPedido, prioridad);
    }
}
