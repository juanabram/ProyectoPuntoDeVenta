package application.modelo;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

// Venta registrada con sus totales y articulos
public class Venta extends OperacionComercial {

    private String cajero;
    private List<ItemVenta> items;
    private double subtotal;
    private double descuentoTotal;
    private double iva;
    private String metodoPago;
    private double pagaCon;
    private double cambio;

    public Venta() {
        super();
        this.items = new ArrayList<>();
    }

    public Venta(String folio, String cajero, List<ItemVenta> items,
                 double subtotal, double descuentoTotal, double iva, double total,
                 String metodoPago, double pagaCon, double cambio) {
        super(folio, LocalDateTime.now(), total);
        this.cajero = cajero;
        this.items = new ArrayList<>(items);
        this.subtotal = subtotal;
        this.descuentoTotal = descuentoTotal;
        this.iva = iva;
        this.metodoPago = metodoPago;
        this.pagaCon = pagaCon;
        this.cambio = cambio;
    }

    @Override
    public String getTipoOperacion() {
        return "VENTA";
    }

    @Override
    public String generarResumen() {
        return String.format("%s %s | %d artículo(s) | Pago: %s | Total: $%.2f",
            getTipoOperacion(), getFolio(), items.size(), metodoPago, getTotal());
    }

    public String getCajero() { return cajero; }
    public void setCajero(String cajero) { this.cajero = cajero; }

    public List<ItemVenta> getItems() { return items; }
    public void setItems(List<ItemVenta> items) { this.items = items; }

    public double getSubtotal() { return subtotal; }
    public void setSubtotal(double subtotal) { this.subtotal = subtotal; }

    public double getDescuentoTotal() { return descuentoTotal; }
    public void setDescuentoTotal(double descuentoTotal) { this.descuentoTotal = descuentoTotal; }

    public double getIva() { return iva; }
    public void setIva(double iva) { this.iva = iva; }

    public String getMetodoPago() { return metodoPago; }
    public void setMetodoPago(String metodoPago) { this.metodoPago = metodoPago; }

    public double getPagaCon() { return pagaCon; }
    public void setPagaCon(double pagaCon) { this.pagaCon = pagaCon; }

    public double getCambio() { return cambio; }
    public void setCambio(double cambio) { this.cambio = cambio; }
}
