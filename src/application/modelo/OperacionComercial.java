package application.modelo;

import java.time.LocalDateTime;

// Clase abstracta base para operaciones comerciales con folio, fecha y monto total
public abstract class OperacionComercial {

    protected String folio;
    protected LocalDateTime fechaHora;
    protected double total;

    protected OperacionComercial() {
        this.fechaHora = LocalDateTime.now();
    }

    protected OperacionComercial(String folio, LocalDateTime fechaHora, double total) {
        this.folio = folio;
        this.fechaHora = (fechaHora != null) ? fechaHora : LocalDateTime.now();
        this.total = total;
    }

    public abstract String getTipoOperacion();

    public abstract String generarResumen();

    public String getFolio() {
        return folio;
    }

    public void setFolio(String folio) {
        this.folio = folio;
    }

    public LocalDateTime getFechaHora() {
        return fechaHora;
    }

    public void setFechaHora(LocalDateTime fechaHora) {
        this.fechaHora = (fechaHora != null) ? fechaHora : LocalDateTime.now();
    }

    public double getTotal() {
        return total;
    }

    public void setTotal(double total) {
        this.total = total;
    }
}
