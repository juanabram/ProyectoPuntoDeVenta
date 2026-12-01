package application.modelo;

import javafx.beans.property.DoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

// Fila de articulo en la tabla de devoluciones
public class ItemDevolucion {

    private final StringProperty codigo = new SimpleStringProperty();
    private final StringProperty descripcion = new SimpleStringProperty();
    private final DoubleProperty precio = new SimpleDoubleProperty();
    private final IntegerProperty cantComprada = new SimpleIntegerProperty();
    private final IntegerProperty cantDevolver = new SimpleIntegerProperty();
    private final DoubleProperty subtotalReembolso = new SimpleDoubleProperty();

    private double precioExacto;
    private int cantYaDevuelta;

    public ItemDevolucion(String codigo, String descripcion, double precio, int cantComprada, int cantDevolver) {
        this(codigo, descripcion, precio, cantComprada, 0, cantDevolver);
    }

    public ItemDevolucion(String codigo, String descripcion, double precioUnitarioReembolso,
                          int cantComprada, int cantYaDevuelta, int cantDevolver) {
        this.codigo.set(codigo);
        this.descripcion.set(descripcion);
        this.precioExacto = Math.max(0.0, precioUnitarioReembolso);
        this.precio.set(redondearMoneda(this.precioExacto));
        this.cantComprada.set(cantComprada);
        this.cantYaDevuelta = Math.max(0, cantYaDevuelta);
        this.cantDevolver.set(cantDevolver);
        recalcularReembolso();
    }

    private static double redondearMoneda(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }

    public void recalcularReembolso() {
        this.subtotalReembolso.set(redondearMoneda(this.precioExacto * getCantDevolver()));
    }

    public int getCantYaDevuelta() { return cantYaDevuelta; }
    public void setCantYaDevuelta(int cantYaDevuelta) { this.cantYaDevuelta = Math.max(0, cantYaDevuelta); }
    public int getCantDisponible() { return Math.max(0, getCantComprada() - cantYaDevuelta); }

    public StringProperty codigoProperty() { return codigo; }
    public StringProperty descripcionProperty() { return descripcion; }
    public DoubleProperty precioProperty() { return precio; }
    public IntegerProperty cantCompradaProperty() { return cantComprada; }
    public IntegerProperty cantDevolverProperty() { return cantDevolver; }
    public DoubleProperty subtotalReembolsoProperty() { return subtotalReembolso; }

    public String getCodigo() { return codigo.get(); }
    public void setCodigo(String valor) { this.codigo.set(valor); }

    public String getDescripcion() { return descripcion.get(); }
    public void setDescripcion(String valor) { this.descripcion.set(valor); }

    public double getPrecio() { return precio.get(); }
    public void setPrecio(double valor) {
        this.precioExacto = Math.max(0.0, valor);
        this.precio.set(redondearMoneda(this.precioExacto));
        recalcularReembolso();
    }

    public int getCantComprada() { return cantComprada.get(); }
    public void setCantComprada(int valor) { this.cantComprada.set(valor); }

    public int getCantDevolver() { return cantDevolver.get(); }
    public void setCantDevolver(int valor) {
        this.cantDevolver.set(valor);
        recalcularReembolso();
    }

    public double getSubtotalReembolso() { return subtotalReembolso.get(); }
}
