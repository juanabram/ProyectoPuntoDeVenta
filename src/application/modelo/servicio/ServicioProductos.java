package application.modelo.servicio;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.imageio.ImageIO;

import application.modelo.Categoria;
import application.modelo.Producto;
import application.modelo.Subcategoria;
import application.modelo.datos.RepositorioDatos;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.scene.image.Image;

// Administracion del catalogo, categorias, redimensionamiento y cache de imagenes
public class ServicioProductos {

    public static final String OPCION_TODAS_CATEGORIAS = "Todas las categorías";
    public static final String OPCION_TODAS_SUBCATEGORIAS = "Todas";
    public static final String SUBCATEGORIA_DEFECTO = "General";
    public static final String IMAGEN_DEFECTO = "default.png";

    private static final List<String> EXTENSIONES_IMAGEN = Arrays.asList(".png", ".jpg", ".jpeg", ".webp");
    private static final int MAX_DIMENSION_IMAGEN = 400;
    private static final long MAX_BYTES_COPIA_DIRECTA = 80L * 1024L;
    private static final int MAX_CACHE_IMAGENES = 64;

    private final RepositorioDatos repo;
    private final ObservableList<Producto> listaProductosBase = FXCollections.observableArrayList();
    private final FilteredList<Producto> listaProductosFiltrados = new FilteredList<>(listaProductosBase, p -> true);

    // Cache LRU de imagenes de productos para evitar lecturas repetidas en disco
    private final Map<String, Image> cacheImagenes = new LinkedHashMap<>(MAX_CACHE_IMAGENES, 0.75f, true) {
        private static final long serialVersionUID = 1L;
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Image> eldest) {
            return size() > MAX_CACHE_IMAGENES;
        }
    };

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

    public List<String> obtenerCategoriasConTodas() {
        List<String> opciones = new ArrayList<>();
        opciones.add(OPCION_TODAS_CATEGORIAS);
        opciones.addAll(obtenerNombresCategorias());
        return opciones;
    }

    public List<String> obtenerSubcategoriasConTodas(String categoria) {
        List<String> opciones = new ArrayList<>();
        opciones.add(OPCION_TODAS_SUBCATEGORIAS);
        opciones.addAll(obtenerSubcategorias(categoria));
        return opciones;
    }

    public String obtenerSubcategoriaInicial(String categoria) {
        List<String> subcategorias = obtenerSubcategorias(categoria);
        return subcategorias.isEmpty() ? SUBCATEGORIA_DEFECTO : subcategorias.get(0);
    }

    public Producto buscarPorCodigo(String codigo) {
        return repo.buscarProductoPorCodigo(codigo);
    }

    public Producto registrarProductoConImagen(String codigo, String nombre, String categoria, String subcategoria,
                                               double precio, int stock, int stockMinimo, File archivoImagen)
            throws IllegalArgumentException, IOException {
        registrarProducto(codigo, nombre, categoria, subcategoria, precio, stock, stockMinimo, IMAGEN_DEFECTO);
        Producto creado = buscarPorCodigo(codigo);
        if (creado != null && archivoImagen != null) {
            asignarImagenProducto(creado, archivoImagen);
        }
        return creado;
    }

    public void modificarProductoConImagen(Producto producto, String nuevoNombre, String nuevaCategoria,
                                           String nuevaSubcategoria, double nuevoPrecio, int nuevoStock,
                                           int nuevoStockMinimo, String nuevoEstado, File archivoImagen)
            throws IllegalArgumentException, IOException {
        if (producto == null) return;
        modificarProducto(producto, nuevoNombre, nuevaCategoria, nuevaSubcategoria,
            nuevoPrecio, nuevoStock, nuevoStockMinimo, nuevoEstado, producto.getImagen());
        if (archivoImagen != null) {
            asignarImagenProducto(producto, archivoImagen);
        }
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
            subcategoria != null && !subcategoria.trim().isEmpty() ? subcategoria.trim() : SUBCATEGORIA_DEFECTO,
            precio, stock, stockMinimo, "Activo"
        );
        String imgSolicitada = imagen != null ? imagen.trim() : "";
        String imgFinal = (imgSolicitada.isEmpty() || IMAGEN_DEFECTO.equalsIgnoreCase(imgSolicitada))
            ? resolverImagenPorCategoria(nuevo.getCategoria(), nuevo.getSubcategoria())
            : imgSolicitada;
        nuevo.setImagen(imgFinal);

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
            nuevaSubcategoria != null && !nuevaSubcategoria.trim().isEmpty() ? nuevaSubcategoria.trim() : SUBCATEGORIA_DEFECTO,
            nuevoPrecio,
            nuevoStock,
            nuevoStockMinimo,
            (nuevoEstado != null && "Inactivo".equalsIgnoreCase(nuevoEstado.trim())) ? "Inactivo" : "Activo"
        );
        String imgBase = (nuevaImagen != null && !nuevaImagen.trim().isEmpty())
            ? nuevaImagen.trim()
            : (producto.getImagen() != null ? producto.getImagen().trim() : "");
        boolean cambioClasificacion = !actualizado.getCategoria().equalsIgnoreCase(producto.getCategoria())
            || !actualizado.getSubcategoria().equalsIgnoreCase(producto.getSubcategoria());
        String imgFinal;
        if (imgBase.isEmpty() || IMAGEN_DEFECTO.equalsIgnoreCase(imgBase)
                || (cambioClasificacion && imgBase.contains("/"))) {
            imgFinal = resolverImagenPorCategoria(actualizado.getCategoria(), actualizado.getSubcategoria());
        } else {
            imgFinal = imgBase;
        }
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
        String nom = nombre != null ? nombre.trim() : "";
        String desc = (descripcion != null && !descripcion.trim().isEmpty())
            ? descripcion.trim()
            : "Categoría de " + nom;
        repo.insertarCategoria(nom, desc);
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
        cacheImagenes.remove(nombreDestino);
        return nombreDestino;
    }

    // Resuelve la ruta relativa de imagen correspondiente a una categoria y subcategoria
    public String resolverImagenPorCategoria(String categoria, String subcategoria) {
        String catSlug = normalizarSegmentoRuta(categoria);
        String subSlug = normalizarSegmentoRuta(subcategoria);
        if (!catSlug.isEmpty() && !subSlug.isEmpty()) {
            for (String ext : Arrays.asList(".jpg", ".png", ".jpeg")) {
                String candidata = catSlug + "/" + subSlug + ext;
                File archivo = new File("imagenes", candidata);
                if (archivo.exists() && archivo.isFile()) {
                    return candidata;
                }
            }
        }
        if (!catSlug.isEmpty()) {
            File dirCat = new File("imagenes", catSlug);
            File[] archivos = dirCat.listFiles((d, n) -> {
                String lower = n.toLowerCase(Locale.ROOT);
                return lower.endsWith(".jpg") || lower.endsWith(".png") || lower.endsWith(".jpeg");
            });
            if (archivos != null && archivos.length > 0) {
                Arrays.sort(archivos, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                return catSlug + "/" + archivos[0].getName();
            }
        }
        return IMAGEN_DEFECTO;
    }

    private static String normalizarSegmentoRuta(String texto) {
        if (texto == null || texto.trim().isEmpty()) return "";
        String norm = Normalizer.normalize(texto, Normalizer.Form.NFD);
        String sinAcentos = norm.replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return sinAcentos.toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9]+", "_")
            .replaceAll("^_|_$", "");
    }

    // Carga la imagen de un producto usando su ruta asignada o el respaldo por categoria/subcategoria
    public Image cargarImagenProducto(Producto producto) {
        if (producto == null) return null;
        String ruta = producto.getImagen();
        if (ruta != null && !ruta.trim().isEmpty() && !IMAGEN_DEFECTO.equalsIgnoreCase(ruta.trim())) {
            Image directa = cargarImagenProducto(ruta);
            if (directa != null) return directa;
        }
        String porCategoria = resolverImagenPorCategoria(producto.getCategoria(), producto.getSubcategoria());
        Image imagenCat = cargarImagenProducto(porCategoria);
        return imagenCat != null ? imagenCat : cargarImagenProducto(IMAGEN_DEFECTO);
    }

    // Carga la imagen del producto usando cache LRU y decodificacion en segundo plano
    public Image cargarImagenProducto(String ruta) {
        if (ruta == null || ruta.trim().isEmpty()) return null;
        String clave = ruta.trim();
        Image enCache = cacheImagenes.get(clave);
        if (enCache != null && !enCache.isError()) {
            return enCache;
        }

        try {
            String uri = null;
            File archivo = new File(clave);
            if (!archivo.exists()) archivo = new File("imagenes", clave);
            if (archivo.exists() && archivo.isFile()) {
                uri = archivo.toURI().toString();
            } else {
                URL recurso = getClass().getResource("/application/vista/imagenes/" + clave);
                if (recurso != null) uri = recurso.toExternalForm();
            }
            if (uri != null) {
                Image imagen = new Image(uri, 182, 146, true, true, true);
                cacheImagenes.put(clave, imagen);
                return imagen;
            }
        } catch (Exception ignored) {
        }
        return null;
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
