package application.modelo;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

// Comprobante de devolucion y reembolso
public class Devolucion extends OperacionComercial {

    private String folioVentaOriginal;
    private String motivo;
    private boolean reintegrarInventario;
    private List<ItemDevolucion> items;

    public Devolucion() {
        super();
        this.items = new ArrayList<>();
    }

    public Devolucion(String folioDevolucion, String folioVentaOriginal, String motivo,
                      boolean reintegrarInventario, double totalReembolso, List<ItemDevolucion> items) {
        super(folioDevolucion, LocalDateTime.now(), totalReembolso);
        this.folioVentaOriginal = folioVentaOriginal;
        this.motivo = motivo;
        this.reintegrarInventario = reintegrarInventario;
        this.items = new ArrayList<>(items);
    }

    @Override
    public String getTipoOperacion() {
        return "DEVOLUCIÓN";
    }

    @Override
    public String generarResumen() {
        return String.format("%s %s (Ticket %s) | %d artículo(s) | Reembolso: $%.2f",
            getTipoOperacion(), getFolioDevolucion(), folioVentaOriginal, items.size(), getTotalReembolso());
    }

    public String getFolioDevolucion() { return getFolio(); }
    public void setFolioDevolucion(String folioDevolucion) { setFolio(folioDevolucion); }

    public String getFolioVentaOriginal() { return folioVentaOriginal; }
    public void setFolioVentaOriginal(String folioVentaOriginal) { this.folioVentaOriginal = folioVentaOriginal; }

    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }

    public boolean isReintegrarInventario() { return reintegrarInventario; }
    public void setReintegrarInventario(boolean reintegrarInventario) { this.reintegrarInventario = reintegrarInventario; }

    public double getTotalReembolso() { return getTotal(); }
    public void setTotalReembolso(double totalReembolso) { setTotal(totalReembolso); }

    public List<ItemDevolucion> getItems() { return items; }
    public void setItems(List<ItemDevolucion> items) { this.items = items; }
}
