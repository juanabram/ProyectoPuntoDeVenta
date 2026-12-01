package application.modelo.datos;

import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import application.modelo.Categoria;
import application.modelo.Devolucion;
import application.modelo.ItemDevolucion;
import application.modelo.ItemVenta;
import application.modelo.MovimientoInventario;
import application.modelo.Producto;
import application.modelo.Subcategoria;
import application.modelo.Venta;

// Acceso centralizado a datos sobre PuntoDeVenta.accdb con cache en memoria
public class RepositorioDatos {

    public static final String ARCHIVO_BD = "PuntoDeVenta.accdb";
    public static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter FORMATO_MOVIMIENTO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private static RepositorioDatos instancia;

    private Conexion_Access conexionActiva;
    private BaseDatos bdActiva;

    private final Map<String, Producto> productosMap = new LinkedHashMap<>();
    private final Map<String, Venta> ventasMap = new LinkedHashMap<>();
    private final Map<String, Devolucion> devolucionesMap = new LinkedHashMap<>();
    private final List<Categoria> categoriasList = new ArrayList<>();
    private final List<Subcategoria> subcategoriasList = new ArrayList<>();
    private final List<MovimientoInventario> movimientosList = new ArrayList<>();
    private int contadorFolioVenta = 1001;
    private int contadorFolioDevolucion = 501;

    public static synchronized RepositorioDatos getInstancia() {
        if (instancia == null) instancia = new RepositorioDatos();
        return instancia;
    }

    private RepositorioDatos() {
        cargarDatos();
    }

    // Reutiliza una sola conexion abierta a Access durante la sesion
    private synchronized BaseDatos obtenerBaseDatos() {
        if (conexionActiva == null || !conexionActiva.estaActiva()) {
            conexionActiva = new Conexion_Access(ARCHIVO_BD);
            bdActiva = new BaseDatos(conexionActiva.getConexion());
        }
        return bdActiva;
    }

    // Expone la conexion JDBC activa (Conexion_Access) para JasperReports
    public synchronized Connection obtenerConexionJDBC() {
        obtenerBaseDatos();
        return conexionActiva != null ? conexionActiva.getConexion() : null;
    }

    public synchronized void cerrarConexion() {
        if (conexionActiva != null) {
            conexionActiva.cerrarConexion();
            conexionActiva = null;
            bdActiva = null;
        }
    }

    public static String texto(String valor) {
        return "'" + (valor == null ? "" : valor.replace("'", "''")) + "'";
    }

    public static String importe(double valor) {
        return String.format(Locale.US, "%.2f", valor);
    }

    public static String fecha(LocalDateTime fechaHora) {
        return (fechaHora != null ? fechaHora : LocalDateTime.now()).format(FORMATO_FECHA);
    }

    // Carga inicial desde PuntoDeVenta.accdb hacia memoria
    private void cargarDatos() {
        BaseDatos bd = obtenerBaseDatos();

        ArrayList<String[]> datosCategorias = bd.consultar("Categorias ORDER BY Id", "Id, Nombre, Descripcion", "");
        ArrayList<String[]> datosSubcategorias = bd.consultar("Subcategorias ORDER BY IdCategoria, Nombre", "Id, IdCategoria, Nombre", "");
        ArrayList<String[]> datosProductos = bd.consultar("Productos",
            "Codigo, Nombre, Categoria, Subcategoria, Precio, Stock, StockMinimo, Estado, Imagen", "");
        ArrayList<String[]> datosVentas = bd.consultar("Ventas",
            "Folio, FechaHora, Cajero, Subtotal, Descuento, Iva, Total, MetodoPago, PagaCon, Cambio", "");
        ArrayList<String[]> datosDetalleVentas = bd.consultar("DetalleVentas ORDER BY Folio, NumeroItem",
            "Folio, NumeroItem, Codigo, Descripcion, Precio, Cantidad, Descuento", "");
        ArrayList<String[]> datosDevoluciones = bd.consultar("Devoluciones",
            "FolioDevolucion, FolioVenta, FechaHora, Motivo, ReintegrarStock, TotalReembolso", "");
        ArrayList<String[]> datosDetalleDevoluciones = bd.consultar("DetalleDevoluciones ORDER BY Id",
            "FolioDevolucion, Codigo, Descripcion, Precio, CantidadComprada, CantidadDevuelta", "");
        ArrayList<String[]> datosMovimientos = bd.consultar("MovimientosInventario ORDER BY Id",
            "Codigo, Producto, ExistenciasResultantes, Motivo, FechaHora", "");

        try {
            cargarCategoriasYSubcategoriasEnMemoria(datosCategorias, datosSubcategorias);

            for (String[] d : datosProductos) {
                Producto p = new Producto(d[0], d[1], d[2], d[3], decimal(d[4]), entero(d[5]), entero(d[6]), d[7]);
                if (d[8] != null && !d[8].isEmpty()) p.setImagen(d[8]);
                productosMap.put(p.getCodigo(), p);
            }

            Map<String, List<ItemVenta>> itemsPorVenta = new HashMap<>();
            for (String[] d : datosDetalleVentas) {
                itemsPorVenta.computeIfAbsent(d[0], k -> new ArrayList<>())
                    .add(new ItemVenta(entero(d[1]), d[2], d[3], decimal(d[4]), entero(d[5]), decimal(d[6])));
            }
            for (String[] d : datosVentas) {
                Venta v = new Venta();
                v.setFolio(d[0]);
                v.setFechaHora(leerFecha(d[1]));
                v.setCajero(d[2]);
                v.setSubtotal(decimal(d[3]));
                v.setDescuentoTotal(decimal(d[4]));
                v.setIva(decimal(d[5]));
                v.setTotal(decimal(d[6]));
                v.setMetodoPago(d[7]);
                v.setPagaCon(decimal(d[8]));
                v.setCambio(decimal(d[9]));
                v.setItems(itemsPorVenta.getOrDefault(d[0], new ArrayList<>()));
                ventasMap.put(v.getFolio(), v);
                contadorFolioVenta = Math.max(contadorFolioVenta, numeroFolio(d[0], "TKT-") + 1);
            }

            Map<String, List<ItemDevolucion>> itemsPorDevolucion = new HashMap<>();
            for (String[] d : datosDetalleDevoluciones) {
                itemsPorDevolucion.computeIfAbsent(d[0], k -> new ArrayList<>())
                    .add(new ItemDevolucion(d[1], d[2], decimal(d[3]), entero(d[4]), entero(d[5])));
            }
            for (String[] d : datosDevoluciones) {
                Devolucion dev = new Devolucion();
                dev.setFolioDevolucion(d[0]);
                dev.setFolioVentaOriginal(d[1]);
                dev.setFechaHora(leerFecha(d[2]));
                dev.setMotivo(d[3]);
                dev.setReintegrarInventario("Si".equalsIgnoreCase(d[4]) || "true".equalsIgnoreCase(d[4]));
                dev.setTotalReembolso(decimal(d[5]));
                dev.setItems(itemsPorDevolucion.getOrDefault(d[0], new ArrayList<>()));
                devolucionesMap.put(dev.getFolioDevolucion(), dev);
                contadorFolioDevolucion = Math.max(contadorFolioDevolucion, numeroFolio(d[0], "DEV-") + 1);
            }

            for (String[] d : datosMovimientos) {
                Producto p = productosMap.get(d[0]);
                MovimientoInventario m = new MovimientoInventario(
                    d[0], d[1],
                    p != null ? p.getCategoria() : "",
                    entero(d[2]),
                    p != null ? p.getStockMinimo() : 0,
                    d[3]);
                m.setUltimoMovimiento(d[3] + " (" + leerFecha(d[4]).format(FORMATO_MOVIMIENTO) + ")");
                movimientosList.add(m);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        if (categoriasList.isEmpty()) inicializarCategorias();
        if (productosMap.isEmpty()) inicializarProductosSemilla();
    }

    private void cargarCategoriasYSubcategoriasEnMemoria(ArrayList<String[]> datosCategorias,
                                                         ArrayList<String[]> datosSubcategorias) {
        categoriasList.clear();
        subcategoriasList.clear();

        Map<Integer, Categoria> porId = new LinkedHashMap<>();
        for (String[] d : datosCategorias) {
            String desc = d.length > 2 ? d[2] : "";
            Categoria cat = new Categoria(entero(d[0]), d[1], desc);
            categoriasList.add(cat);
            porId.put(cat.getId(), cat);
        }

        for (String[] d : datosSubcategorias) {
            Subcategoria sub = new Subcategoria(entero(d[0]), entero(d[1]), d[2]);
            subcategoriasList.add(sub);
            Categoria cat = porId.get(sub.getIdCategoria());
            if (cat != null && sub.getNombre() != null && !sub.getNombre().trim().isEmpty()) {
                boolean existe = cat.getSubcategorias().stream()
                    .anyMatch(s -> s.equalsIgnoreCase(sub.getNombre().trim()));
                if (!existe) {
                    cat.getSubcategorias().add(sub.getNombre().trim());
                }
            }
        }
    }

    private void recargarCategoriasEnMemoria() {
        BaseDatos bd = obtenerBaseDatos();
        ArrayList<String[]> datosCategorias = bd.consultar("Categorias ORDER BY Id", "Id, Nombre, Descripcion", "");
        ArrayList<String[]> datosSubcategorias = bd.consultar("Subcategorias ORDER BY IdCategoria, Nombre", "Id, IdCategoria, Nombre", "");
        cargarCategoriasYSubcategoriasEnMemoria(datosCategorias, datosSubcategorias);
    }

    private void inicializarCategorias() {
        categoriasList.clear();
        subcategoriasList.clear();
        String[][] cats = {
            {"1",  "Cuadernos y Libretas",       "Cuadernos profesionales, franceses y libretas"},
            {"2",  "Escritura y Bolígrafos",     "Plumas, bolígrafos, lápices y portaminas"},
            {"3",  "Papel y Hojas",              "Papel bond, fotocopia, cartulinas y opalina"},
            {"4",  "Colores y Marcadores",       "Lápices de colores, plumones y resaltadores"},
            {"5",  "Dibujo Técnico y Geometría", "Juegos geométricos, compases y escuadras"},
            {"6",  "Arte y Manualidades",        "Pinturas, pinceles, foami, fieltro y diamantina"},
            {"7",  "Adhesivos y Cintas",         "Pegamentos líquidos, en barra y cintas adhesivas"},
            {"8",  "Corte y Perforación",        "Tijeras, cúters, perforadoras y guillotinas"},
            {"9",  "Archivo y Organización",     "Folders, carpetas, separadores y cajas de archivo"},
            {"10", "Engargolado y Enmicado",     "Pastas, espirales y micas térmicas"},
            {"11", "Oficina y Escritorio",       "Engrapadoras, grapas, clips, chinchetas y broches"},
            {"12", "Mochilas y Estuches",        "Mochilas escolares, lapiceras y estuches"},
            {"13", "Calculadoras y Tecnología",  "Calculadoras básicas, científicas, USB y accesorios"},
            {"14", "Notas y Etiquetas",          "Notas adhesivas, etiquetas escolares y térmicas"},
            {"15", "Pizarrones y Accesorios",    "Plumones para pizarrón, borradores e imanes"},
            {"16", "Envolturas y Regalos",       "Papel de regalo, bolsas, moños, listones y tarjetas"},
            {"17", "Lectura y Didácticos",       "Diccionarios, mapas, juegos didácticos y láminas"},
            {"18", "Formularios y Contabilidad", "Notas de remisión, recibos, libros florete y tabulares"},
            {"19", "Corrección y Borrado",       "Gomas de borrar y correctores líquidos o en cinta"},
            {"20", "Servicios de Papelería",     "Copias, impresiones, encuadernado y laminado"}
        };
        String[][] subs = {
            {"1", "Cuadernos Profesionales"}, {"1", "Libretas Francesas y de Bolsillo"},
            {"2", "Plumas y Bolígrafos"}, {"2", "Lápices y Portaminas"},
            {"3", "Papel Bond y Fotocopia"}, {"3", "Cartulinas y Papel Opalina"},
            {"4", "Lápices de Colores"}, {"4", "Plumones y Resaltadores"},
            {"5", "Juegos Geométricos"}, {"5", "Compases y Escuadras"},
            {"6", "Pinturas y Pinceles"}, {"6", "Foami, Fieltro y Diamantina"},
            {"7", "Pegamentos Líquidos y en Barra"}, {"7", "Cintas Adhesivas y Masking"},
            {"8", "Tijeras y Cúters"}, {"8", "Perforadoras y Guillotinas"},
            {"9", "Folders y Carpetas"}, {"9", "Separadores y Cajas de Archivo"},
            {"10", "Pastas y Espirales"}, {"10", "Micas Térmicas"},
            {"11", "Engrapadoras y Grapas"}, {"11", "Clips, Chinchetas y Broches"},
            {"12", "Mochilas Escolares"}, {"12", "Lapiceras y Estuches"},
            {"13", "Calculadoras Básicas y Científicas"}, {"13", "Memorias USB y Accesorios"},
            {"14", "Notas Adhesivas (Post-it)"}, {"14", "Etiquetas Escolares y Térmicas"},
            {"15", "Plumones para Pizarrón"}, {"15", "Borradores e Imanes"},
            {"16", "Papel de Regalo y Bolsas"}, {"16", "Moños, Listones y Tarjetas"},
            {"17", "Diccionarios y Mapas"}, {"17", "Juegos Didácticos y Láminas"},
            {"18", "Notas de Remisión y Recibos"}, {"18", "Libros Florete y Tabulares"},
            {"19", "Gomas de Borrar"}, {"19", "Correctores Líquidos y en Cinta"},
            {"20", "Copias e Impresiones"}, {"20", "Encuadernado y Laminado"}
        };
        Map<Integer, Categoria> porId = new LinkedHashMap<>();
        for (String[] c : cats) {
            Categoria cat = new Categoria(Integer.parseInt(c[0]), c[1], c[2]);
            categoriasList.add(cat);
            porId.put(cat.getId(), cat);
        }
        int idSub = 1;
        for (String[] s : subs) {
            int idCat = Integer.parseInt(s[0]);
            Subcategoria sub = new Subcategoria(idSub++, idCat, s[1]);
            subcategoriasList.add(sub);
            Categoria cat = porId.get(idCat);
            if (cat != null) cat.getSubcategorias().add(s[1]);
        }
    }

    private void inicializarProductosSemilla() {
        Producto[] semilla = {
            new Producto("PAP-0001", "Cuaderno Profesional Scribe Raya 100 Hojas", "Cuadernos y Libretas", "Cuadernos Profesionales", 42.50, 28, 8, "Activo"),
            new Producto("PAP-0002", "Bolígrafo BIC Cristal Dura Más Azul Mediano", "Escritura y Bolígrafos", "Plumas y Bolígrafos", 9.00, 60, 15, "Activo"),
            new Producto("PAP-0003", "Paquete Papel Bond Carta Xerox 500 Hojas", "Papel y Hojas", "Papel Bond y Fotocopia", 129.00, 14, 5, "Activo"),
            new Producto("PAP-0004", "Caja Colores Prismacolor Junior 24 Piezas", "Colores y Marcadores", "Lápices de Colores", 148.00, 4, 5, "Activo"),
            new Producto("PAP-0005", "Juego Geométrico Maped Flexible 4 Piezas", "Dibujo Técnico y Geometría", "Juegos Geométricos", 54.00, 18, 5, "Activo"),
            new Producto("PAP-0006", "Set Pinturas Acrílicas Vinci 6 Colores", "Arte y Manualidades", "Pinturas y Pinceles", 68.00, 12, 4, "Activo"),
            new Producto("PAP-0007", "Lápiz Adhesivo Pritt Grande 42g", "Adhesivos y Cintas", "Pegamentos Líquidos y en Barra", 36.00, 30, 8, "Activo"),
            new Producto("PAP-0008", "Tijeras Escolares Barrilito Punta Roma", "Corte y Perforación", "Tijeras y Cúters", 27.00, 22, 6, "Activo"),
            new Producto("PAP-0009", "Folder Manila Tamaño Carta Paquete 25 Pzas", "Archivo y Organización", "Folders y Carpetas", 64.00, 16, 5, "Activo"),
            new Producto("PAP-0010", "Mica Térmica Tamaño Carta 5 Milésimas Paq 10", "Engargolado y Enmicado", "Micas Térmicas", 45.00, 3, 6, "Activo"),
            new Producto("PAP-0011", "Engrapadora Metálica Estándar Pelikan", "Oficina y Escritorio", "Engrapadoras y Grapas", 95.00, 11, 4, "Activo"),
            new Producto("PAP-0012", "Lapicera Doble Cierre Escolar Nylon", "Mochilas y Estuches", "Lapiceras y Estuches", 115.00, 9, 3, "Activo"),
            new Producto("PAP-0013", "Calculadora Científica Casio FX-82MS", "Calculadoras y Tecnología", "Calculadoras Básicas y Científicas", 349.00, 2, 4, "Activo"),
            new Producto("PAP-0014", "Notas Adhesivas Post-it Amarillas 3x3 Block", "Notas y Etiquetas", "Notas Adhesivas (Post-it)", 29.50, 32, 8, "Activo"),
            new Producto("PAP-0015", "Marcador para Pizarrón Magistral Negro", "Pizarrones y Accesorios", "Plumones para Pizarrón", 26.00, 24, 6, "Activo"),
            new Producto("PAP-0016", "Bolsa de Regalo Kraft Mediana con Asas", "Envolturas y Regalos", "Papel de Regalo y Bolsas", 22.00, 35, 10, "Activo"),
            new Producto("PAP-0017", "Diccionario Escolar Larousse Básico", "Lectura y Didácticos", "Diccionarios y Mapas", 89.00, 5, 5, "Activo"),
            new Producto("PAP-0018", "Block Nota de Remisión Media Carta 50 Hojas", "Formularios y Contabilidad", "Notas de Remisión y Recibos", 34.00, 20, 5, "Activo"),
            new Producto("PAP-0019", "Corrector en Cinta Pelikan Blanco 5mm x 8m", "Corrección y Borrado", "Correctores Líquidos y en Cinta", 31.00, 25, 6, "Activo"),
            new Producto("PAP-0020", "Servicio de Engargolado Espiral Plástico", "Servicios de Papelería", "Encuadernado y Laminado", 35.00, 100, 10, "Activo")
        };
        for (Producto p : semilla) productosMap.put(p.getCodigo(), p);
    }

    // Productos

    public synchronized List<Producto> listarTodosProductos() {
        return new ArrayList<>(productosMap.values());
    }

    public synchronized List<Producto> listarProductosActivos() {
        return productosMap.values().stream()
            .filter(p -> "Activo".equalsIgnoreCase(p.getEstado()))
            .collect(Collectors.toList());
    }

    public synchronized List<Producto> listarProductosCriticos() {
        return productosMap.values().stream()
            .filter(p -> p.isBajoStock() && "Activo".equalsIgnoreCase(p.getEstado()))
            .collect(Collectors.toList());
    }

    public synchronized Producto buscarProductoPorCodigo(String codigo) {
        if (codigo == null || codigo.trim().isEmpty()) return null;
        return productosMap.get(codigo.trim());
    }

    public synchronized List<Producto> buscarProductosPorCriterio(String texto, String categoria) {
        return buscarProductosPorCriterio(texto, categoria, null);
    }

    public synchronized List<Producto> buscarProductosPorCriterio(String texto, String categoria, String subcategoria) {
        String txt = (texto != null) ? texto.trim().toLowerCase() : "";
        boolean filtrarCat = categoria != null && !categoria.isEmpty() && !categoria.equalsIgnoreCase("Todas las categorías");
        boolean filtrarSub = subcategoria != null && !subcategoria.isEmpty()
            && !subcategoria.equalsIgnoreCase("Todas") && !subcategoria.equalsIgnoreCase("Todas las subcategorías");
        return listarTodosProductos().stream()
            .filter(p -> txt.isEmpty() || p.getCodigo().toLowerCase().contains(txt) || p.getNombre().toLowerCase().contains(txt))
            .filter(p -> !filtrarCat || (p.getCategoria() != null && p.getCategoria().equalsIgnoreCase(categoria)))
            .filter(p -> !filtrarSub || (p.getSubcategoria() != null && p.getSubcategoria().equalsIgnoreCase(subcategoria)))
            .collect(Collectors.toList());
    }

    public synchronized List<String> obtenerSubcategorias(String categoria) {
        boolean filtrarCat = categoria != null && !categoria.trim().isEmpty()
            && !categoria.equalsIgnoreCase("Todas las categorías");
        Map<String, String> unicas = new LinkedHashMap<>();

        Integer idCat = null;
        if (filtrarCat) {
            Categoria catObj = buscarCategoriaPorNombre(categoria);
            if (catObj != null) idCat = catObj.getId();
        }

        for (Subcategoria s : subcategoriasList) {
            if (s.getNombre() == null || s.getNombre().trim().isEmpty()) continue;
            if (!filtrarCat || (idCat != null && s.getIdCategoria() == idCat)) {
                String limpio = s.getNombre().trim();
                unicas.putIfAbsent(limpio.toLowerCase(Locale.ROOT), limpio);
            }
        }

        for (Producto p : productosMap.values()) {
            if (p.getSubcategoria() == null || p.getSubcategoria().trim().isEmpty()) continue;
            if (!filtrarCat || (p.getCategoria() != null && p.getCategoria().equalsIgnoreCase(categoria.trim()))) {
                String limpio = p.getSubcategoria().trim();
                unicas.putIfAbsent(limpio.toLowerCase(Locale.ROOT), limpio);
            }
        }

        return unicas.values().stream()
            .sorted(String.CASE_INSENSITIVE_ORDER)
            .collect(Collectors.toList());
    }

    public synchronized boolean insertarProducto(Producto p) {
        if (p == null) return false;
        productosMap.put(p.getCodigo(), p);

        BaseDatos bd = obtenerBaseDatos();
        if (bd.existe("Productos", "Codigo = " + texto(p.getCodigo()))) {
            return actualizarProducto(p);
        }
        bd.insertar("Productos",
            "Codigo, Nombre, Categoria, Subcategoria, Precio, Stock, StockMinimo, Estado, Imagen, FechaRegistro",
            new String[]{
                p.getCodigo(), p.getNombre(), p.getCategoria(), p.getSubcategoria(),
                importe(p.getPrecio()), String.valueOf(p.getStock()), String.valueOf(p.getStockMinimo()),
                p.getEstado(), p.getImagen() != null ? p.getImagen() : "default.png", fecha(LocalDateTime.now())
            });
        return true;
    }

    public synchronized boolean actualizarProducto(Producto p) {
        if (p == null) return false;
        boolean enMemoria = productosMap.containsKey(p.getCodigo());
        if (enMemoria) productosMap.put(p.getCodigo(), p);

        String img = p.getImagen() != null && !p.getImagen().trim().isEmpty() ? p.getImagen().trim() : "default.png";
        obtenerBaseDatos().modificarVarios("Productos",
            new String[]{ "Nombre", "Categoria", "Subcategoria", "Precio", "Stock", "StockMinimo", "Estado", "Imagen" },
            new String[]{
                p.getNombre(), p.getCategoria(), p.getSubcategoria(), importe(p.getPrecio()),
                String.valueOf(p.getStock()), String.valueOf(p.getStockMinimo()), p.getEstado(), img
            },
            "Codigo = " + texto(p.getCodigo()));
        return enMemoria;
    }

    public synchronized boolean actualizarImagenProducto(String codigo, String nombreArchivoImagen) {
        if (codigo == null || codigo.trim().isEmpty()) return false;
        String clave = codigo.trim();
        String img = (nombreArchivoImagen != null && !nombreArchivoImagen.trim().isEmpty())
            ? nombreArchivoImagen.trim() : "default.png";
        Producto p = productosMap.get(clave);
        if (p != null) p.setImagen(img);

        obtenerBaseDatos().modificar("Productos", "Imagen", img, "Codigo = " + texto(clave));
        return p != null;
    }

    public synchronized boolean actualizarStock(String codigo, int nuevoStock) {
        if (codigo == null) return false;
        String clave = codigo.trim();
        Producto p = productosMap.get(clave);
        if (p != null) p.setStock(nuevoStock);

        obtenerBaseDatos().modificar("Productos", "Stock", String.valueOf(nuevoStock), "Codigo = " + texto(clave));
        return p != null;
    }

    public synchronized boolean bajaLogicaProducto(String codigo) {
        if (codigo == null) return false;
        String clave = codigo.trim();
        Producto p = productosMap.get(clave);
        if (p != null) p.setEstado("Inactivo");

        obtenerBaseDatos().modificar("Productos", "Estado", "Inactivo", "Codigo = " + texto(clave));
        return p != null;
    }

    // Ventas

    public synchronized String siguienteFolioVenta() {
        return "TKT-" + (contadorFolioVenta++);
    }

    public synchronized boolean registrarVenta(Venta v) {
        if (v == null) return false;
        Map<String, Integer> stockPrevio = new HashMap<>();
        for (ItemVenta item : v.getItems()) {
            Producto p = productosMap.get(item.getCodigo());
            if (p != null && !stockPrevio.containsKey(p.getCodigo())) {
                stockPrevio.put(p.getCodigo(), p.getStock());
            }
        }

        ventasMap.put(v.getFolio(), v);
        for (ItemVenta item : v.getItems()) {
            Producto p = productosMap.get(item.getCodigo());
            if (p != null) {
                int nuevo = Math.max(0, p.getStock() - item.getCantidad());
                p.setStock(nuevo);
                movimientosList.add(new MovimientoInventario(p.getCodigo(), p.getNombre(), p.getCategoria(),
                    nuevo, p.getStockMinimo(), "Salida por Venta (" + v.getFolio() + ")"));
            }
        }

        String fechaVenta = fecha(v.getFechaHora());
        BaseDatos bd = obtenerBaseDatos();
        bd.iniciarTransaccion();
        try {
            bd.insertar("Ventas", "Folio, FechaHora, Cajero, Subtotal, Descuento, Iva, Total, MetodoPago, PagaCon, Cambio",
                new String[]{
                    v.getFolio(), fechaVenta, v.getCajero(),
                    importe(v.getSubtotal()), importe(v.getDescuentoTotal()), importe(v.getIva()),
                    importe(v.getTotal()), v.getMetodoPago(), importe(v.getPagaCon()), importe(v.getCambio())
                });

            for (ItemVenta item : v.getItems()) {
                bd.insertar("DetalleVentas", "Folio, NumeroItem, Codigo, Descripcion, Precio, Cantidad, Descuento, Importe",
                    new String[]{
                        v.getFolio(), String.valueOf(item.getNumero()), item.getCodigo(), item.getDescripcion(),
                        importe(item.getPrecio()), String.valueOf(item.getCantidad()),
                        importe(item.getDescuento()), importe(item.getImporte())
                    });

                Producto p = productosMap.get(item.getCodigo());
                if (p != null) {
                    int previo = stockPrevio.getOrDefault(p.getCodigo(), p.getStock() + item.getCantidad());
                    int resultante = Math.max(0, previo - item.getCantidad());
                    stockPrevio.put(p.getCodigo(), resultante);

                    bd.modificar("Productos", "Stock", String.valueOf(p.getStock()), "Codigo = " + texto(p.getCodigo()));
                    bd.insertar("MovimientosInventario",
                        "Codigo, Producto, Tipo, Cantidad, ExistenciasPrevias, ExistenciasResultantes, Motivo, FechaHora",
                        new String[]{
                            p.getCodigo(), p.getNombre(), "Salida", String.valueOf(item.getCantidad()),
                            String.valueOf(previo), String.valueOf(resultante),
                            "Salida por Venta (" + v.getFolio() + ")", fechaVenta
                        });
                }
            }
            bd.confirmarTransaccion();
        } catch (Exception e) {
            bd.revertirTransaccion();
            System.err.println("[ERROR] Error en transacción de venta: " + e.getMessage());
        }
        return true;
    }

    public synchronized Venta buscarVentaPorFolio(String folio) {
        if (folio == null || folio.trim().isEmpty()) return null;
        return ventasMap.get(folio.trim());
    }

    public synchronized List<Venta> listarVentas() {
        return new ArrayList<>(ventasMap.values());
    }

    public synchronized List<Venta> listarVentasPorRango(LocalDate inicio, LocalDate fin) {
        return listarVentas().stream()
            .filter(v -> (inicio == null || !v.getFechaHora().toLocalDate().isBefore(inicio))
                      && (fin == null || !v.getFechaHora().toLocalDate().isAfter(fin)))
            .collect(Collectors.toList());
    }

    // Inventario

    public synchronized boolean registrarMovimiento(MovimientoInventario mov) {
        if (mov == null) return false;
        movimientosList.add(mov);

        String detalle = mov.getUltimoMovimiento() != null ? mov.getUltimoMovimiento() : "Ajuste";
        String tipo = "Ajuste";
        if (detalle.toLowerCase().startsWith("entrada")) tipo = "Entrada";
        else if (detalle.toLowerCase().startsWith("salida")) tipo = "Salida";

        obtenerBaseDatos().insertar("MovimientosInventario",
            "Codigo, Producto, Tipo, Cantidad, ExistenciasPrevias, ExistenciasResultantes, Motivo, FechaHora",
            new String[]{
                mov.getCodigo(), mov.getProducto(), tipo,
                String.valueOf(mov.getExistencias()), String.valueOf(mov.getExistencias()),
                String.valueOf(mov.getExistencias()), detalle, fecha(mov.getFechaHora())
            });
        return true;
    }

    public synchronized List<MovimientoInventario> listarExistencias() {
        Map<String, String> ultimos = new HashMap<>();
        for (MovimientoInventario m : movimientosList) {
            ultimos.put(m.getCodigo(), m.getUltimoMovimiento());
        }
        return listarTodosProductos().stream()
            .map(p -> {
                String ultimo = ultimos.getOrDefault(p.getCodigo(), "Consulta Existencias");
                MovimientoInventario item = new MovimientoInventario(p.getCodigo(), p.getNombre(), p.getCategoria(),
                    p.getStock(), p.getStockMinimo(), ultimo);
                if (ultimos.containsKey(p.getCodigo())) item.setUltimoMovimiento(ultimo);
                return item;
            })
            .collect(Collectors.toList());
    }

    public synchronized List<MovimientoInventario> listarBajoStock() {
        return listarExistencias().stream()
            .filter(m -> m.getExistencias() <= m.getStockMinimo())
            .collect(Collectors.toList());
    }

    public synchronized List<MovimientoInventario> obtenerMovimientos() {
        return new ArrayList<>(movimientosList);
    }

    // Devoluciones y categorias

    public synchronized String siguienteFolioDevolucion() {
        return "DEV-" + (contadorFolioDevolucion++);
    }

    public synchronized boolean registrarDevolucion(Devolucion dev) {
        if (dev == null) return false;
        Map<String, Integer> stockPrevio = new HashMap<>();
        for (ItemDevolucion item : dev.getItems()) {
            Producto p = productosMap.get(item.getCodigo());
            if (p != null && !stockPrevio.containsKey(p.getCodigo())) {
                stockPrevio.put(p.getCodigo(), p.getStock());
            }
        }

        devolucionesMap.put(dev.getFolioDevolucion(), dev);
        if (dev.isReintegrarInventario()) {
            for (ItemDevolucion item : dev.getItems()) {
                Producto p = productosMap.get(item.getCodigo());
                if (p != null) {
                    int nuevo = p.getStock() + item.getCantDevolver();
                    p.setStock(nuevo);
                    movimientosList.add(new MovimientoInventario(p.getCodigo(), p.getNombre(), p.getCategoria(),
                        nuevo, p.getStockMinimo(), "Entrada por Devolución (" + dev.getFolioDevolucion() + ")"));
                }
            }
        }

        String fechaDev = fecha(dev.getFechaHora());
        BaseDatos bd = obtenerBaseDatos();
        bd.iniciarTransaccion();
        try {
            bd.insertar("Devoluciones", "FolioDevolucion, FolioVenta, FechaHora, Motivo, ReintegrarStock, TotalReembolso",
                new String[]{
                    dev.getFolioDevolucion(), dev.getFolioVentaOriginal(), fechaDev,
                    dev.getMotivo(), dev.isReintegrarInventario() ? "Si" : "No", importe(dev.getTotalReembolso())
                });

            for (ItemDevolucion item : dev.getItems()) {
                bd.insertar("DetalleDevoluciones",
                    "FolioDevolucion, Codigo, Descripcion, Precio, CantidadComprada, CantidadDevuelta, SubtotalReembolso",
                    new String[]{
                        dev.getFolioDevolucion(), item.getCodigo(), item.getDescripcion(), importe(item.getPrecio()),
                        String.valueOf(item.getCantComprada()), String.valueOf(item.getCantDevolver()),
                        importe(item.getSubtotalReembolso())
                    });

                Producto p = productosMap.get(item.getCodigo());
                if (dev.isReintegrarInventario() && p != null && item.getCantDevolver() > 0) {
                    int previo = stockPrevio.getOrDefault(p.getCodigo(), p.getStock() - item.getCantDevolver());
                    int resultante = previo + item.getCantDevolver();
                    stockPrevio.put(p.getCodigo(), resultante);

                    bd.modificar("Productos", "Stock", String.valueOf(p.getStock()), "Codigo = " + texto(p.getCodigo()));
                    bd.insertar("MovimientosInventario",
                        "Codigo, Producto, Tipo, Cantidad, ExistenciasPrevias, ExistenciasResultantes, Motivo, FechaHora",
                        new String[]{
                            p.getCodigo(), p.getNombre(), "Entrada", String.valueOf(item.getCantDevolver()),
                            String.valueOf(previo), String.valueOf(resultante),
                            "Entrada por Devolución (" + dev.getFolioDevolucion() + ")", fechaDev
                        });
                }
            }
            bd.confirmarTransaccion();
        } catch (Exception e) {
            bd.revertirTransaccion();
            System.err.println("[ERROR] Error en transacción de devolución: " + e.getMessage());
        }
        return true;
    }

    public synchronized Devolucion buscarDevolucionPorFolio(String folio) {
        if (folio == null || folio.trim().isEmpty()) return null;
        return devolucionesMap.get(folio.trim());
    }

    public synchronized List<Devolucion> listarDevoluciones() {
        return new ArrayList<>(devolucionesMap.values());
    }

    public synchronized List<Categoria> obtenerCategorias() {
        return new ArrayList<>(categoriasList);
    }

    public synchronized List<String> obtenerNombresCategorias() {
        return categoriasList.stream()
            .map(Categoria::getNombre)
            .collect(Collectors.toList());
    }

    public synchronized List<Subcategoria> obtenerSubcategoriasPorCategoria(int idCategoria) {
        return subcategoriasList.stream()
            .filter(s -> s.getIdCategoria() == idCategoria)
            .collect(Collectors.toList());
    }

    private Categoria buscarCategoriaPorNombre(String nombre) {
        if (nombre == null) return null;
        String limpio = nombre.trim();
        for (Categoria c : categoriasList) {
            if (c.getNombre() != null && c.getNombre().equalsIgnoreCase(limpio)) {
                return c;
            }
        }
        return null;
    }

    private Categoria buscarCategoriaPorId(int id) {
        for (Categoria c : categoriasList) {
            if (c.getId() == id) return c;
        }
        return null;
    }

    private Subcategoria buscarSubcategoriaPorId(int id) {
        for (Subcategoria s : subcategoriasList) {
            if (s.getId() == id) return s;
        }
        return null;
    }

    public synchronized boolean insertarCategoria(String nombre, String descripcion) {
        if (nombre == null || nombre.trim().isEmpty()) {
            throw new IllegalArgumentException("El nombre de la categoría es obligatorio.");
        }
        String nom = nombre.trim();
        if (nom.equalsIgnoreCase("Todas las categorías")) {
            throw new IllegalArgumentException("Nombre de categoría reservado.");
        }
        if (buscarCategoriaPorNombre(nom) != null) {
            throw new IllegalArgumentException("Ya existe una categoría llamada '" + nom + "'.");
        }
        String desc = (descripcion != null && !descripcion.trim().isEmpty())
            ? descripcion.trim() : "Categoría de " + nom;

        BaseDatos bd = obtenerBaseDatos();
        int nuevoId = categoriasList.stream().mapToInt(Categoria::getId).max().orElse(0) + 1;
        ArrayList<String[]> maxRows = bd.consultar("Categorias ORDER BY Id DESC", "Id", "");
        if (!maxRows.isEmpty()) {
            nuevoId = Math.max(nuevoId, entero(maxRows.get(0)[0]) + 1);
        }

        boolean ok = bd.insertar("Categorias", "Id, Nombre, Descripcion",
            new String[]{ String.valueOf(nuevoId), nom, desc });
        if (ok) recargarCategoriasEnMemoria();
        return ok;
    }

    public synchronized boolean actualizarCategoria(int id, String nuevoNombre, String descripcion) {
        if (nuevoNombre == null || nuevoNombre.trim().isEmpty()) {
            throw new IllegalArgumentException("El nombre de la categoría no puede estar vacío.");
        }
        String nom = nuevoNombre.trim();
        Categoria actual = buscarCategoriaPorId(id);
        if (actual == null) {
            throw new IllegalArgumentException("Categoría no encontrada.");
        }
        Categoria duplicada = buscarCategoriaPorNombre(nom);
        if (duplicada != null && duplicada.getId() != id) {
            throw new IllegalArgumentException("Ya existe otra categoría con el nombre '" + nom + "'.");
        }

        String desc = (descripcion != null && !descripcion.trim().isEmpty())
            ? descripcion.trim() : actual.getDescripcion();
        String nombreAnterior = actual.getNombre();

        BaseDatos bd = obtenerBaseDatos();
        boolean ok = bd.modificarVarios("Categorias",
            new String[]{ "Nombre", "Descripcion" },
            new String[]{ nom, desc },
            "Id = " + id);
        if (!ok) return false;

        if (nombreAnterior != null && !nombreAnterior.equals(nom)) {
            bd.modificar("Productos", "Categoria", nom, "Categoria = " + texto(nombreAnterior));
            for (Producto p : productosMap.values()) {
                if (p.getCategoria() != null && p.getCategoria().equalsIgnoreCase(nombreAnterior)) {
                    p.setCategoria(nom);
                }
            }
        }
        recargarCategoriasEnMemoria();
        return true;
    }

    public synchronized boolean eliminarCategoria(int id) {
        Categoria actual = buscarCategoriaPorId(id);
        if (actual == null) return false;

        long asociados = productosMap.values().stream()
            .filter(p -> p.getCategoria() != null && p.getCategoria().equalsIgnoreCase(actual.getNombre()))
            .count();
        if (asociados > 0) {
            throw new IllegalArgumentException("No se puede eliminar la categoría '" + actual.getNombre()
                + "' porque tiene " + asociados + " producto(s) asociado(s).");
        }

        BaseDatos bd = obtenerBaseDatos();
        bd.eliminar("Subcategorias", "IdCategoria", String.valueOf(id));
        boolean ok = bd.eliminar("Categorias", "Id", String.valueOf(id));
        recargarCategoriasEnMemoria();
        return ok;
    }

    public synchronized boolean insertarSubcategoria(int idCategoria, String nombre) {
        Categoria padre = buscarCategoriaPorId(idCategoria);
        if (padre == null) {
            throw new IllegalArgumentException("Seleccione una categoría válida.");
        }
        if (nombre == null || nombre.trim().isEmpty()) {
            throw new IllegalArgumentException("El nombre de la subcategoría es obligatorio.");
        }
        String nom = nombre.trim();
        boolean duplicada = subcategoriasList.stream()
            .anyMatch(s -> s.getIdCategoria() == idCategoria
                && s.getNombre() != null && s.getNombre().equalsIgnoreCase(nom));
        if (duplicada) {
            throw new IllegalArgumentException("La subcategoría '" + nom + "' ya existe en '" + padre.getNombre() + "'.");
        }

        boolean ok = obtenerBaseDatos().insertar("Subcategorias", "IdCategoria, Nombre",
            new String[]{ String.valueOf(idCategoria), nom });
        if (ok) recargarCategoriasEnMemoria();
        return ok;
    }

    public synchronized boolean actualizarSubcategoria(int idSubcategoria, String nuevoNombre) {
        if (nuevoNombre == null || nuevoNombre.trim().isEmpty()) {
            throw new IllegalArgumentException("El nombre de la subcategoría no puede estar vacío.");
        }
        Subcategoria actual = buscarSubcategoriaPorId(idSubcategoria);
        if (actual == null) {
            throw new IllegalArgumentException("Subcategoría no encontrada.");
        }
        String nom = nuevoNombre.trim();
        boolean duplicada = subcategoriasList.stream()
            .anyMatch(s -> s.getIdCategoria() == actual.getIdCategoria()
                && s.getId() != idSubcategoria
                && s.getNombre() != null && s.getNombre().equalsIgnoreCase(nom));
        if (duplicada) {
            throw new IllegalArgumentException("Ya existe una subcategoría llamada '" + nom + "' en esta categoría.");
        }

        String nombreAnterior = actual.getNombre();
        BaseDatos bd = obtenerBaseDatos();
        boolean ok = bd.modificar("Subcategorias", "Nombre", nom, "Id = " + idSubcategoria);
        if (!ok) return false;

        Categoria padre = buscarCategoriaPorId(actual.getIdCategoria());
        if (padre != null && nombreAnterior != null && !nombreAnterior.equals(nom)) {
            bd.modificar("Productos", "Subcategoria", nom,
                "Categoria = " + texto(padre.getNombre()) + " AND Subcategoria = " + texto(nombreAnterior));
            for (Producto p : productosMap.values()) {
                if (p.getCategoria() != null && p.getCategoria().equalsIgnoreCase(padre.getNombre())
                    && p.getSubcategoria() != null && p.getSubcategoria().equalsIgnoreCase(nombreAnterior)) {
                    p.setSubcategoria(nom);
                }
            }
        }
        recargarCategoriasEnMemoria();
        return true;
    }

    public synchronized boolean eliminarSubcategoria(int idSubcategoria) {
        Subcategoria actual = buscarSubcategoriaPorId(idSubcategoria);
        if (actual == null) return false;

        boolean ok = obtenerBaseDatos().eliminar("Subcategorias", "Id", String.valueOf(idSubcategoria));
        recargarCategoriasEnMemoria();
        return ok;
    }

    // Conversiones seguras

    private static int entero(String valor) {
        if (valor == null || valor.trim().isEmpty()) return 0;
        try { return (int) Math.round(Double.parseDouble(valor.trim())); }
        catch (NumberFormatException e) { return 0; }
    }

    private static double decimal(String valor) {
        if (valor == null || valor.trim().isEmpty()) return 0.0;
        try { return Double.parseDouble(valor.trim()); }
        catch (NumberFormatException e) { return 0.0; }
    }

    private static LocalDateTime leerFecha(String valor) {
        if (valor == null || valor.trim().isEmpty()) return LocalDateTime.now();
        try {
            String v = valor.trim();
            if (v.length() > 19) v = v.substring(0, 19);
            return LocalDateTime.parse(v, FORMATO_FECHA);
        } catch (Exception e) {
            return LocalDateTime.now();
        }
    }

    private static int numeroFolio(String folio, String prefijo) {
        if (folio == null || !folio.startsWith(prefijo)) return 0;
        try { return Integer.parseInt(folio.substring(prefijo.length()).trim()); }
        catch (NumberFormatException e) { return 0; }
    }
}
