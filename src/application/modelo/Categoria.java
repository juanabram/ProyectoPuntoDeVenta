package application.modelo;

import java.util.ArrayList;
import java.util.List;

// Categoria de productos del catalogo
public class Categoria {

    private int id;
    private String nombre;
    private String descripcion;
    private List<String> subcategorias;

    public Categoria(int id, String nombre) {
        this(id, nombre, "", new ArrayList<>());
    }

    public Categoria(int id, String nombre, String descripcion) {
        this(id, nombre, descripcion, new ArrayList<>());
    }

    public Categoria(int id, String nombre, List<String> subcategorias) {
        this(id, nombre, "", subcategorias);
    }

    public Categoria(int id, String nombre, String descripcion, List<String> subcategorias) {
        this.id = id;
        this.nombre = nombre;
        this.descripcion = descripcion != null ? descripcion : "";
        this.subcategorias = subcategorias != null ? new ArrayList<>(subcategorias) : new ArrayList<>();
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion != null ? descripcion : ""; }

    public List<String> getSubcategorias() { return subcategorias; }
    public void setSubcategorias(List<String> subcategorias) { this.subcategorias = subcategorias; }

    @Override
    public String toString() {
        return nombre != null ? nombre : "";
    }
}
