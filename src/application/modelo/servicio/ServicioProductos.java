package application.modelo.servicio;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import javax.imageio.ImageIO;

import application.modelo.Categoria;
import application.modelo.Producto;
import application.modelo.Subcategoria;
import application.modelo.datos.RepositorioDatos;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.scene.control.TableView;

// Administracion optimizada del catalogo (FilteredList/SortedList sin copias y redimension de imagenes)
public class ServicioProductos {

    private static final List<String> EXTENSIONES_IMAGEN = Arrays.asList(".png", ".jpg", ".jpeg", ".webp");
    private static final int MAX_DIMENSION_IMAGEN = 400;
    private static final long MAX_BYTES_COPIA_DIRECTA = 80L * 1024L;

    private final RepositorioDatos repo;
    private final ObservableList<Producto> listaProductosBase = FXCollections.observableArrayList();
    private final FilteredList<Producto> listaProductosFiltrados = new FilteredList<>(listaProductosBase, p -> true);

    public ServicioProductos() {
        this(RepositorioDatos.getInstancia());
    }

    public ServicioProductos(RepositorioDatos repositorio) {
        this.repo = repositorio;
        recargarProductos();
    }

    public ObservableList<Producto> getListaProductos() {
        return listaProductosFiltrados;
    }

    // Vincula FilteredList + SortedList a la TableView para filtrado sin copias y ordenamiento activo
    public void vincularTabla(TableView<Producto> tabla) {
        SortedList<Producto> listaOrdenada = new SortedList<>(listaProductosFiltrados);
        listaOrdenada.comparatorProperty().bind(tabla.comparatorProperty());
        tabla.setItems(listaOrdenada);
    }

    public void recargarProductos() {
        listaProductosBase.setAll(repo.listarTodosProductos());
    }

    public void filtrar(String busqueda, String categoria) {
        filtrar(busqueda, categoria, null);
    }

    public void filtrar(String busqueda, String categoria, String subcategoria) {
        String texto = (busqueda != null) ? busqueda.trim().toLowerCase(Locale.ROOT) : "";
        boolean filtrarCat = categoria != null && !categoria.trim().isEmpty()
            && !categoria.equalsIgnoreCase("Todas las categorías");
        boolean filtrarSub = subcategoria != null && !subcategoria.trim().isEmpty()
            && !subcategoria.equalsIgnoreCase("Todas")
            && !subcategoria.equalsIgnoreCase("Todas las subcategorías");
        String catObj = filtrarCat ? categoria.trim() : "";
        String subObj = filtrarSub ? subcategoria.trim() : "";

        listaProductosFiltrados.setPredicate(producto -> {
            if (!texto.isEmpty()) {
                String cod = producto.getCodigo() != null ? producto.getCodigo().toLowerCase(Locale.ROOT) : "";
                String nom = producto.getNombre() != null ? producto.getNombre().toLowerCase(Locale.ROOT) : "";
                if (!cod.contains(texto) && !nom.contains(texto)) {
                    return false;
                }
            }
            if (filtrarCat && (producto.getCategoria() == null || !producto.getCategoria().equalsIgnoreCase(catObj))) {
                return false;
            }
            if (filtrarSub && (producto.getSubcategoria() == null || !producto.getSubcategoria().equalsIgnoreCase(subObj))) {
                return false;
            }
            return true;
        });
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

        if (!repo.insertarProducto(nuevo)) {
            throw new IllegalStateException("No se pudo guardar el producto en la base de datos.");
        }
        listaProductosBase.add(nuevo);
    }

    public void modificarProducto(Producto producto, String nuevoNombre, String nuevaCategoria, String nuevaSubcategoria,
                                  double nuevoPrecio, int nuevoStock, int nuevoStockMinimo) throws IllegalArgumentException {
        if (producto == null) return;
        modificarProducto(producto, nuevoNombre, nuevaCategoria, nuevaSubcategoria,
            nuevoPrecio, nuevoStock, nuevoStockMinimo, producto.getEstado(), producto.getImagen());
    }

    public void modificarProducto(Producto producto, String nuevoNombre, String nuevaCategoria, String nuevaSubcategoria,
                                  double nuevoPrecio, int nuevoStock, int nuevoStockMinimo,
                                  String nuevoEstado, String nuevaImagen) throws IllegalArgumentException {
        if (producto == null) return;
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

        Producto actualizado = new Producto(
            producto.getCodigo(),
            nuevoNombre.trim(),
            nuevaCategoria.trim(),
            nuevaSubcategoria != null && !nuevaSubcategoria.trim().isEmpty() ? nuevaSubcategoria.trim() : "General",
            nuevoPrecio,
            nuevoStock,
            nuevoStockMinimo,
            (nuevoEstado != null && "Inactivo".equalsIgnoreCase(nuevoEstado.trim())) ? "Inactivo" : "Activo"
        );
        String imgFinal = (nuevaImagen != null && !nuevaImagen.trim().isEmpty())
            ? nuevaImagen.trim()
            : (producto.getImagen() != null && !producto.getImagen().trim().isEmpty() ? producto.getImagen().trim() : "default.png");
        actualizado.setImagen(imgFinal);

        if (!repo.actualizarProducto(actualizado)) {
            throw new IllegalStateException("No se pudo actualizar el producto en la base de datos.");
        }

        producto.setNombre(actualizado.getNombre());
        producto.setCategoria(actualizado.getCategoria());
        producto.setSubcategoria(actualizado.getSubcategoria());
        producto.setPrecio(actualizado.getPrecio());
        producto.setStock(actualizado.getStock());
        producto.setStockMinimo(actualizado.getStockMinimo());
        producto.setEstado(actualizado.getEstado());
        producto.setImagen(actualizado.getImagen());
    }

    public void reactivarProducto(Producto producto) {
        if (producto == null) return;
        modificarProducto(producto, producto.getNombre(), producto.getCategoria(), producto.getSubcategoria(),
            producto.getPrecio(), producto.getStock(), producto.getStockMinimo(), "Activo", producto.getImagen());
    }

    public void darBajaLogica(Producto producto) {
        if (producto == null) return;
        if (!repo.bajaLogicaProducto(producto.getCodigo())) {
            throw new IllegalStateException("No se pudo aplicar la baja lógica en la base de datos.");
        }
        producto.setEstado("Inactivo");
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

    // Asignacion, redimensionamiento automatico (max 400x400 px) y persistencia de imagenes

    public String asignarImagenProducto(Producto producto, File archivoOrigen) throws IllegalArgumentException, IOException {
        if (producto == null) {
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

        String codigoLimpio = producto.getCodigo().trim().replaceAll("[^a-zA-Z0-9._-]", "_");
        String nombreDestino = codigoLimpio + ext;

        File carpetaImagenes = new File("imagenes");
        if (!carpetaImagenes.exists()) {
            carpetaImagenes.mkdirs();
        }
        File archivoDestino = new File(carpetaImagenes, nombreDestino);
        guardarImagenOptimizada(archivoOrigen, archivoDestino, ext);

        if (!repo.actualizarImagenProducto(producto.getCodigo(), nombreDestino)) {
            throw new IllegalStateException("No se pudo actualizar la ruta de imagen en la base de datos.");
        }
        producto.setImagen(nombreDestino);
        return nombreDestino;
    }

    private void guardarImagenOptimizada(File origen, File destino, String ext) throws IOException {
        if (".webp".equals(ext)) {
            Files.copy(origen.toPath(), destino.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return;
        }
        BufferedImage original = ImageIO.read(origen);
        if (original == null) {
            Files.copy(origen.toPath(), destino.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return;
        }

        int ancho = original.getWidth();
        int alto = original.getHeight();
        if (ancho <= MAX_DIMENSION_IMAGEN && alto <= MAX_DIMENSION_IMAGEN && origen.length() <= MAX_BYTES_COPIA_DIRECTA) {
            Files.copy(origen.toPath(), destino.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return;
        }

        double escala = Math.min((double) MAX_DIMENSION_IMAGEN / ancho, (double) MAX_DIMENSION_IMAGEN / alto);
        escala = Math.min(1.0, escala);
        int nuevoAncho = Math.max(1, (int) Math.round(ancho * escala));
        int nuevoAlto = Math.max(1, (int) Math.round(alto * escala));

        boolean esPng = ".png".equals(ext);
        int tipoImagen = esPng ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage redimensionada = new BufferedImage(nuevoAncho, nuevoAlto, tipoImagen);
        Graphics2D g2d = redimensionada.createGraphics();
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.drawImage(original, 0, 0, nuevoAncho, nuevoAlto, null);
        g2d.dispose();

        String formato = esPng ? "png" : "jpg";
        if (!ImageIO.write(redimensionada, formato, destino)) {
            Files.copy(origen.toPath(), destino.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
