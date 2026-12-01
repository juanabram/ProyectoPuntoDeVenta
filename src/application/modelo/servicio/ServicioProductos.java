package application.modelo.servicio;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import application.modelo.Categoria;
import application.modelo.Producto;
import application.modelo.Subcategoria;
import application.modelo.datos.RepositorioDatos;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

// Administracion del catalogo de productos, categorias, subcategorias e imagenes
public class ServicioProductos {

    private static final List<String> EXTENSIONES_IMAGEN = Arrays.asList(".png", ".jpg", ".jpeg", ".webp");

    private final RepositorioDatos repo = RepositorioDatos.getInstancia();
    private final ObservableList<Producto> listaProductos = FXCollections.observableArrayList();

    public ServicioProductos() {
        recargarProductos();
    }

    public ObservableList<Producto> getListaProductos() {
        return listaProductos;
    }

    public void recargarProductos() {
        listaProductos.setAll(repo.listarTodosProductos());
    }

    public void filtrar(String busqueda, String categoria) {
        filtrar(busqueda, categoria, null);
    }

    public void filtrar(String busqueda, String categoria, String subcategoria) {
        List<Producto> res = repo.buscarProductosPorCriterio(busqueda, categoria, subcategoria);
        listaProductos.setAll(res);
    }

    public List<String> obtenerSubcategorias(String categoria) {
        return repo.obtenerSubcategorias(categoria);
    }

    public Producto buscarPorCodigo(String codigo) {
        return repo.buscarProductoPorCodigo(codigo);
    }

    public void registrarProducto(String codigo, String nombre, String categoria, String subcategoria,
                                  double precio, int stock, int stockMinimo) throws IllegalArgumentException {
        registrarProducto(codigo, nombre, categoria, subcategoria, precio, stock, stockMinimo, "default.png");
    }

    public void registrarProducto(String codigo, String nombre, String categoria, String subcategoria,
                                  double precio, int stock, int stockMinimo, String imagen) throws IllegalArgumentException {
        if (codigo == null || codigo.trim().isEmpty()) {
            throw new IllegalArgumentException("El código de barras es obligatorio.");
        }
        if (nombre == null || nombre.trim().isEmpty()) {
            throw new IllegalArgumentException("El nombre del producto es obligatorio.");
        }
        if (categoria == null || categoria.trim().isEmpty() || categoria.equalsIgnoreCase("Todas las categorías")) {
            throw new IllegalArgumentException("Seleccione una categoría válida para el producto.");
        }
        if (precio <= 0) {
            throw new IllegalArgumentException("El precio de venta debe ser mayor a $0.00.");
        }
        if (stock < 0 || stockMinimo < 0) {
            throw new IllegalArgumentException("Las cantidades de stock no pueden ser negativas.");
        }

        if (repo.buscarProductoPorCodigo(codigo.trim()) != null) {
            throw new IllegalArgumentException("Ya existe un producto registrado con el código '" + codigo + "'.");
        }

        Producto nuevo = new Producto(
            codigo.trim(),
            nombre.trim(),
            categoria.trim(),
            subcategoria != null && !subcategoria.trim().isEmpty() ? subcategoria.trim() : "General",
            precio, stock, stockMinimo, "Activo"
        );
        nuevo.setImagen(imagen != null && !imagen.trim().isEmpty() ? imagen.trim() : "default.png");

        repo.insertarProducto(nuevo);
        recargarProductos();
    }

    public void modificarProducto(Producto p, String nuevoNombre, String nuevaCategoria, String nuevaSubcategoria,
                                  double nuevoPrecio, int nuevoStock, int nuevoStockMinimo) throws IllegalArgumentException {
        if (p == null) return;
        modificarProducto(p, nuevoNombre, nuevaCategoria, nuevaSubcategoria,
            nuevoPrecio, nuevoStock, nuevoStockMinimo, p.getEstado(), p.getImagen());
    }

    public void modificarProducto(Producto p, String nuevoNombre, String nuevaCategoria, String nuevaSubcategoria,
                                  double nuevoPrecio, int nuevoStock, int nuevoStockMinimo,
                                  String nuevoEstado, String nuevaImagen) throws IllegalArgumentException {
        if (p == null) return;
        if (nuevoNombre == null || nuevoNombre.trim().isEmpty()) {
            throw new IllegalArgumentException("El nombre no puede estar vacío.");
        }
        if (nuevaCategoria == null || nuevaCategoria.trim().isEmpty() || nuevaCategoria.equalsIgnoreCase("Todas las categorías")) {
            throw new IllegalArgumentException("Seleccione una categoría válida.");
        }
        if (nuevoPrecio <= 0) {
            throw new IllegalArgumentException("El precio debe ser mayor a 0.");
        }
        if (nuevoStock < 0 || nuevoStockMinimo < 0) {
            throw new IllegalArgumentException("El stock no puede ser negativo.");
        }

        p.setNombre(nuevoNombre.trim());
        p.setCategoria(nuevaCategoria.trim());
        p.setSubcategoria(nuevaSubcategoria != null && !nuevaSubcategoria.trim().isEmpty() ? nuevaSubcategoria.trim() : "General");
        p.setPrecio(nuevoPrecio);
        p.setStock(nuevoStock);
        p.setStockMinimo(nuevoStockMinimo);
        if (nuevoEstado != null && !nuevoEstado.trim().isEmpty()) {
            p.setEstado("Inactivo".equalsIgnoreCase(nuevoEstado.trim()) ? "Inactivo" : "Activo");
        }
        if (nuevaImagen != null && !nuevaImagen.trim().isEmpty()) {
            p.setImagen(nuevaImagen.trim());
        } else if (p.getImagen() == null || p.getImagen().trim().isEmpty()) {
            p.setImagen("default.png");
        }

        repo.actualizarProducto(p);
        recargarProductos();
    }

    public void reactivarProducto(Producto p) {
        if (p != null) {
            p.setEstado("Activo");
            repo.actualizarProducto(p);
            recargarProductos();
        }
    }

    public void darBajaLogica(Producto p) {
        if (p != null) {
            repo.bajaLogicaProducto(p.getCodigo());
            recargarProductos();
        }
    }

    // Categorias y subcategorias

    public List<Categoria> obtenerCategorias() {
        return repo.obtenerCategorias();
    }

    public List<String> obtenerNombresCategorias() {
        return repo.obtenerNombresCategorias();
    }

    public List<Subcategoria> obtenerSubcategoriasPorCategoria(int idCategoria) {
        return repo.obtenerSubcategoriasPorCategoria(idCategoria);
    }

    public void crearCategoria(String nombre, String descripcion) {
        repo.insertarCategoria(nombre, descripcion);
    }

    public void editarCategoria(int id, String nuevoNombre, String descripcion) {
        repo.actualizarCategoria(id, nuevoNombre, descripcion);
        recargarProductos();
    }

    public void eliminarCategoria(int id) {
        repo.eliminarCategoria(id);
    }

    public void crearSubcategoria(int idCategoria, String nombre) {
        repo.insertarSubcategoria(idCategoria, nombre);
    }

    public void editarSubcategoria(int idSubcategoria, String nuevoNombre) {
        repo.actualizarSubcategoria(idSubcategoria, nuevoNombre);
        recargarProductos();
    }

    public void eliminarSubcategoria(int idSubcategoria) {
        repo.eliminarSubcategoria(idSubcategoria);
    }

    // Asignacion y copiado real de imagenes de producto

    public String asignarImagenProducto(Producto p, File archivoOrigen) throws IllegalArgumentException, IOException {
        if (p == null) {
            throw new IllegalArgumentException("Debe seleccionar un producto válido.");
        }
        if (archivoOrigen == null || !archivoOrigen.exists() || !archivoOrigen.isFile()) {
            throw new IllegalArgumentException("El archivo de imagen seleccionado no existe.");
        }

        String nombreOriginal = archivoOrigen.getName();
        int punto = nombreOriginal.lastIndexOf('.');
        String ext = punto >= 0 ? nombreOriginal.substring(punto).toLowerCase(Locale.ROOT) : "";
        if (!EXTENSIONES_IMAGEN.contains(ext)) {
            throw new IllegalArgumentException("Formato no compatible (" + ext + "). Use .png, .jpg, .jpeg o .webp.");
        }

        String codigoLimpio = p.getCodigo().trim().replaceAll("[^a-zA-Z0-9._-]", "_");
        String nombreDestino = codigoLimpio + ext;

        File carpetaImagenes = new File("imagenes");
        if (!carpetaImagenes.exists()) {
            carpetaImagenes.mkdirs();
        }
        File archivoDestino = new File(carpetaImagenes, nombreDestino);
        Files.copy(archivoOrigen.toPath(), archivoDestino.toPath(), StandardCopyOption.REPLACE_EXISTING);

        repo.actualizarImagenProducto(p.getCodigo(), nombreDestino);
        recargarProductos();
        return nombreDestino;
    }
}
