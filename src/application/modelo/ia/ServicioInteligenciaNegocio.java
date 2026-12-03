package application.modelo.ia;

import java.text.NumberFormat;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import application.modelo.Devolucion;
import application.modelo.ItemVenta;
import application.modelo.Producto;
import application.modelo.Venta;
import application.modelo.datos.RepositorioDatos;

// Motor inteligente del POS. Analiza las ventas reales (demanda, cesta de compra, KPIs) con estadistica local
// y, si Ollama esta corriendo (Qwen 2B local), lo usa solo para redactar respuestas en lenguaje natural.
// Si Ollama no esta activo o falla, responde siempre con el motor local.
public class ServicioInteligenciaNegocio {

    // Producto sugerido para complementar el carrito actual
    public record RecomendacionProducto(String codigo, String nombre, double precio, String razon, int confianzaPorcentaje) {
        public RecomendacionProducto {
            confianzaPorcentaje = Math.max(0, Math.min(100, confianzaPorcentaje));
        }
        public String getCodigo() { return codigo; }
        public String getNombre() { return nombre; }
        public double getPrecio() { return precio; }
        public String getRazon() { return razon; }
        public int getConfianzaPorcentaje() { return confianzaPorcentaje; }
    }

    // Resultado del analisis de demanda para un producto: cuanto pedir y con que urgencia
    public record SugerenciaReabastecimiento(
            String codigo, String nombre, int stockActual, int stockMinimo,
            double promedioDiarioVenta, double diasCobertura,
            int cantidadSugeridaPedido, String prioridad) {
        public static final String URGENTE = "URGENTE";
        public static final String PRONTO = "PRONTO";
        public static final String ESTABLE = "ESTABLE";

        public String getCodigo() { return codigo; }
        public String getNombre() { return nombre; }
        public int getStockActual() { return stockActual; }
        public int getStockMinimo() { return stockMinimo; }
        public double getPromedioDiarioVenta() { return promedioDiarioVenta; }
        public double getDiasCobertura() { return diasCobertura; }
        public int getCantidadSugeridaPedido() { return cantidadSugeridaPedido; }
        public String getPrioridad() { return prioridad; }
        public boolean isUrgente() { return URGENTE.equals(prioridad); }
    }

    private static final int VENTANA_DIAS = 30;
    private static final int HORIZONTE_DEFECTO = 14;
    private static final int MAX_RECOMENDACIONES = 3;
    private static final String CATEGORIA_SERVICIOS = "Servicios de Papelería";
    private static final String OTROS = "Servicios y otros";

    private static final NumberFormat MONEDA = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("es-MX"));
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FORMATO_FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private static final String INSTRUCCION_SISTEMA =
        "Eres el asistente de inteligencia de negocio de una papelería escolar y de oficina en México. "
        + "Responde en español, de forma clara y breve, usando únicamente los datos del negocio que se te entregan. "
        + "Si la información no aparece en los datos, dilo en lugar de inventarla. "
        + "Usa pesos mexicanos y no uses formato Markdown (sin asteriscos ni almohadillas); usa guiones para listas.";

    // Categorias que suelen comprarse juntas (se usa cuando aun hay pocas ventas para aprender de ellas)
    private static final Map<String, List<String>> AFINIDAD_CATEGORIAS = new LinkedHashMap<>();
    static {
        afinidad("Cuadernos y Libretas", "Escritura y Bolígrafos", "Colores y Marcadores", "Corrección y Borrado");
        afinidad("Escritura y Bolígrafos", "Cuadernos y Libretas", "Corrección y Borrado", "Colores y Marcadores");
        afinidad("Papel y Hojas", "Archivo y Organización", "Engargolado y Enmicado", "Oficina y Escritorio");
        afinidad("Colores y Marcadores", "Cuadernos y Libretas", "Arte y Manualidades", "Corrección y Borrado");
        afinidad("Dibujo Técnico y Geometría", "Escritura y Bolígrafos", "Corrección y Borrado", "Calculadoras y Tecnología");
        afinidad("Arte y Manualidades", "Adhesivos y Cintas", "Corte y Perforación", "Colores y Marcadores");
        afinidad("Adhesivos y Cintas", "Corte y Perforación", "Arte y Manualidades", "Papel y Hojas");
        afinidad("Corte y Perforación", "Adhesivos y Cintas", "Arte y Manualidades", "Papel y Hojas");
        afinidad("Archivo y Organización", "Papel y Hojas", "Oficina y Escritorio", "Notas y Etiquetas");
        afinidad("Engargolado y Enmicado", "Papel y Hojas", "Archivo y Organización", "Oficina y Escritorio");
        afinidad("Oficina y Escritorio", "Archivo y Organización", "Notas y Etiquetas", "Papel y Hojas");
        afinidad("Mochilas y Estuches", "Cuadernos y Libretas", "Escritura y Bolígrafos", "Colores y Marcadores");
        afinidad("Calculadoras y Tecnología", "Escritura y Bolígrafos", "Dibujo Técnico y Geometría", "Cuadernos y Libretas");
        afinidad("Notas y Etiquetas", "Oficina y Escritorio", "Escritura y Bolígrafos", "Archivo y Organización");
        afinidad("Pizarrones y Accesorios", "Oficina y Escritorio", "Escritura y Bolígrafos", "Notas y Etiquetas");
        afinidad("Envolturas y Regalos", "Adhesivos y Cintas", "Notas y Etiquetas", "Arte y Manualidades");
        afinidad("Lectura y Didácticos", "Cuadernos y Libretas", "Escritura y Bolígrafos", "Colores y Marcadores");
        afinidad("Formularios y Contabilidad", "Escritura y Bolígrafos", "Oficina y Escritorio", "Corrección y Borrado");
        afinidad("Corrección y Borrado", "Escritura y Bolígrafos", "Cuadernos y Libretas", "Dibujo Técnico y Geometría");
        afinidad("Servicios de Papelería", "Papel y Hojas", "Engargolado y Enmicado", "Archivo y Organización");
    }

    private static void afinidad(String categoria, String... relacionadas) {
        AFINIDAD_CATEGORIAS.put(normalizar(categoria),
            java.util.Arrays.stream(relacionadas).map(ServicioInteligenciaNegocio::normalizar).collect(Collectors.toList()));
    }

    private final RepositorioDatos fuente;
    private final ClienteOllama clienteLLM;

    public ServicioInteligenciaNegocio() {
        this(RepositorioDatos.getInstancia(), new ClienteOllama());
    }

    public ServicioInteligenciaNegocio(RepositorioDatos fuente) {
        this(fuente, new ClienteOllama());
    }

    public ServicioInteligenciaNegocio(RepositorioDatos fuente, ClienteOllama clienteLLM) {
        this.fuente = fuente;
        this.clienteLLM = clienteLLM;
    }

    public String describirModo() {
        return clienteLLM != null && clienteLLM.estaDisponible()
            ? "Modo: IA generativa " + clienteLLM.getProveedor() + " + análisis local (respaldo automático)"
            : "Modo: análisis local (Ollama no detectado; ejecute 'ollama pull " + ClienteOllama.MODELO_DEFECTO + "')";
    }

    // 1. Reabastecimiento

    public List<SugerenciaReabastecimiento> calcularReabastecimientoSugerido() {
        return calcularReabastecimientoSugerido(HORIZONTE_DEFECTO);
    }

    public List<SugerenciaReabastecimiento> calcularReabastecimientoSugerido(int diasHorizonte) {
        int horizonte = diasHorizonte > 0 ? diasHorizonte : HORIZONTE_DEFECTO;
        List<Venta> ventas = fuente.listarVentas();

        // Ventana de 30 dias hasta hoy; si no hay ventas recientes se usa la ultima fecha con ventas
        LocalDate referencia = LocalDate.now();
        List<Venta> enVentana = ventasEnVentana(ventas, referencia);
        if (enVentana.isEmpty() && !ventas.isEmpty()) {
            referencia = ventas.stream().map(v -> v.getFechaHora().toLocalDate()).max(LocalDate::compareTo).orElse(referencia);
            enVentana = ventasEnVentana(ventas, referencia);
        }

        // Dias realmente observados: evita subestimar la demanda en un negocio con pocos dias de historia
        int diasObservados = VENTANA_DIAS;
        if (!enVentana.isEmpty()) {
            LocalDate primera = enVentana.stream().map(v -> v.getFechaHora().toLocalDate()).min(LocalDate::compareTo).get();
            diasObservados = (int) Math.max(1, Math.min(VENTANA_DIAS, ChronoUnit.DAYS.between(primera, referencia) + 1));
        }

        Map<String, Integer> unidadesPorCodigo = new HashMap<>();
        for (Venta v : enVentana) {
            for (ItemVenta item : v.getItems()) {
                unidadesPorCodigo.merge(item.getCodigo(), item.getCantidad(), Integer::sum);
            }
        }

        List<SugerenciaReabastecimiento> resultado = new ArrayList<>();
        for (Producto p : fuente.listarTodosProductos()) {
            if (!esProductoDeInventario(p)) continue;

            double tasaDiaria = unidadesPorCodigo.getOrDefault(p.getCodigo(), 0) / (double) diasObservados;
            double cobertura = tasaDiaria > 0 ? p.getStock() / tasaDiaria : Double.POSITIVE_INFINITY;
            int sugerido = Math.max(0, (int) Math.ceil(tasaDiaria * horizonte) + p.getStockMinimo() - p.getStock());

            String prioridad;
            if (p.getStock() <= p.getStockMinimo() || cobertura <= 3) prioridad = SugerenciaReabastecimiento.URGENTE;
            else if (cobertura <= 7) prioridad = SugerenciaReabastecimiento.PRONTO;
            else prioridad = SugerenciaReabastecimiento.ESTABLE;

            // Solo se listan los que requieren atencion o compra
            if (sugerido > 0 || !SugerenciaReabastecimiento.ESTABLE.equals(prioridad)) {
                resultado.add(new SugerenciaReabastecimiento(p.getCodigo(), p.getNombre(), p.getStock(),
                    p.getStockMinimo(), tasaDiaria, cobertura, sugerido, prioridad));
            }
        }

        resultado.sort(Comparator
            .comparingInt((SugerenciaReabastecimiento s) -> ordenPrioridad(s.getPrioridad()))
            .thenComparingDouble(SugerenciaReabastecimiento::getDiasCobertura)
            .thenComparing(SugerenciaReabastecimiento::getNombre, String.CASE_INSENSITIVE_ORDER));
        return resultado;
    }

    private static List<Venta> ventasEnVentana(List<Venta> ventas, LocalDate referencia) {
        LocalDate inicio = referencia.minusDays(VENTANA_DIAS - 1L);
        return ventas.stream()
            .filter(v -> v.getFechaHora() != null)
            .filter(v -> {
                LocalDate d = v.getFechaHora().toLocalDate();
                return !d.isBefore(inicio) && !d.isAfter(referencia);
            })
            .collect(Collectors.toList());
    }

    private static int ordenPrioridad(String prioridad) {
        return switch (prioridad) {
            case SugerenciaReabastecimiento.URGENTE -> 0;
            case SugerenciaReabastecimiento.PRONTO -> 1;
            default -> 2;
        };
    }

    // Los servicios (copias, engargolado) no tienen existencias fisicas que reabastecer
    private static boolean esProductoDeInventario(Producto p) {
        if (p == null || p.getCodigo() == null) return false;
        if (!"Activo".equalsIgnoreCase(p.getEstado())) return false;
        if (p.getCodigo().toUpperCase(Locale.ROOT).startsWith("SRV-")) return false;
        return !CATEGORIA_SERVICIOS.equalsIgnoreCase(p.getCategoria());
    }

    // 2. Recomendacion de compra

    public List<RecomendacionProducto> recomendarProductosParaCarrito(List<String> codigosEnCarrito) {
        List<RecomendacionProducto> resultado = new ArrayList<>();
        if (codigosEnCarrito == null || codigosEnCarrito.isEmpty()) return resultado;

        Set<String> carrito = codigosEnCarrito.stream()
            .filter(c -> c != null && !c.isBlank())
            .map(String::trim)
            .collect(Collectors.toCollection(HashSet::new));
        if (carrito.isEmpty()) return resultado;

        List<Venta> ventas = fuente.listarVentas();

        // Analisis de cesta: de las ventas que incluyen algo del carrito, que otros articulos aparecen y con que frecuencia
        int ventasConCarrito = 0;
        Map<String, Integer> juntos = new HashMap<>();
        for (Venta v : ventas) {
            Set<String> codigosVenta = v.getItems().stream().map(ItemVenta::getCodigo).collect(Collectors.toSet());
            boolean coincide = codigosVenta.stream().anyMatch(carrito::contains);
            if (!coincide) continue;
            ventasConCarrito++;
            for (String codigo : codigosVenta) {
                if (!carrito.contains(codigo)) juntos.merge(codigo, 1, Integer::sum);
            }
        }

        final int base = ventasConCarrito;
        List<Map.Entry<String, Integer>> ordenados = juntos.entrySet().stream()
            .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
            .collect(Collectors.toList());
        for (Map.Entry<String, Integer> e : ordenados) {
            if (resultado.size() >= MAX_RECOMENDACIONES) break;
            Producto p = fuente.buscarProductoPorCodigo(e.getKey());
            if (!disponibleParaVenta(p) || carrito.contains(p.getCodigo())) continue;
            int confianza = (int) Math.round(100.0 * e.getValue() / base);
            String razon = "Se compró junto con tu carrito en " + e.getValue() + " de " + base
                + (base == 1 ? " venta anterior" : " ventas anteriores");
            resultado.add(new RecomendacionProducto(p.getCodigo(), p.getNombre(), p.getPrecio(), razon, confianza));
        }

        // Respaldo por afinidad de categoria cuando el historial no alcanza
        if (resultado.size() < MAX_RECOMENDACIONES) {
            completarPorAfinidad(resultado, carrito, ventas);
        }
        return resultado;
    }

    private void completarPorAfinidad(List<RecomendacionProducto> resultado, Set<String> carrito, List<Venta> ventas) {
        Map<String, Integer> popularidad = new HashMap<>();
        for (Venta v : ventas) {
            for (ItemVenta item : v.getItems()) popularidad.merge(item.getCodigo(), item.getCantidad(), Integer::sum);
        }

        // Categorias presentes en el carrito, en orden de aparicion
        List<String> categoriasCarrito = new ArrayList<>();
        for (String codigo : carrito) {
            Producto p = fuente.buscarProductoPorCodigo(codigo);
            if (p != null && p.getCategoria() != null) {
                String cat = normalizar(p.getCategoria());
                if (!categoriasCarrito.contains(cat)) categoriasCarrito.add(cat);
            }
        }

        Set<String> yaSugeridos = resultado.stream().map(RecomendacionProducto::getCodigo).collect(Collectors.toSet());
        List<Producto> catalogo = fuente.listarTodosProductos();

        // Se toma el mejor candidato de cada categoria relacionada para dar variedad
        List<String> relacionadas = new ArrayList<>();
        for (String cat : categoriasCarrito) {
            for (String rel : AFINIDAD_CATEGORIAS.getOrDefault(cat, List.of())) {
                if (!categoriasCarrito.contains(rel) && !relacionadas.contains(rel)) relacionadas.add(rel);
            }
        }

        int rango = 0;
        for (String catRelacionada : relacionadas) {
            if (resultado.size() >= MAX_RECOMENDACIONES) break;
            Producto mejor = catalogo.stream()
                .filter(p -> disponibleParaVenta(p) && p.getCategoria() != null
                    && normalizar(p.getCategoria()).equals(catRelacionada))
                .filter(p -> !carrito.contains(p.getCodigo()) && !yaSugeridos.contains(p.getCodigo()))
                .max(Comparator.comparingInt((Producto p) -> popularidad.getOrDefault(p.getCodigo(), 0))
                    .thenComparing(Producto::getNombre, Comparator.reverseOrder()))
                .orElse(null);
            if (mejor == null) continue;
            yaSugeridos.add(mejor.getCodigo());
            // Confianza heuristica (no estadistica): baja conforme la afinidad es menos directa
            int confianza = Math.max(20, 45 - 8 * rango++);
            resultado.add(new RecomendacionProducto(mejor.getCodigo(), mejor.getNombre(), mejor.getPrecio(),
                "Suele complementar artículos de " + mejor.getCategoria().toLowerCase(Locale.ROOT)
                    + " (afinidad de categoría)", confianza));
        }
    }

    private static boolean disponibleParaVenta(Producto p) {
        return p != null && "Activo".equalsIgnoreCase(p.getEstado()) && p.getStock() > 0
            && p.getCodigo() != null && !p.getCodigo().toUpperCase(Locale.ROOT).startsWith("SRV-");
    }

    // 3. Resumen ejecutivo

    public String generarResumenEjecutivoInteligente() {
        String local = construirResumenLocal(calcularIndicadores());
        if (clienteLLM == null || !clienteLLM.estaDisponible()) return local;

        String pregunta = "Redacta un resumen ejecutivo para el dueño de la papelería (máximo 220 palabras): "
            + "situación de ventas, qué se vende más, devoluciones, inventario crítico y 3 acciones concretas para esta semana.\n\n"
            + "DATOS DEL NEGOCIO:\n" + construirContextoNegocio();
        Optional<String> respuesta = clienteLLM.generar(INSTRUCCION_SISTEMA, pregunta);
        return respuesta
            .map(texto -> texto + "\n\n— Redactado con " + clienteLLM.getProveedor() + " a partir de los datos reales del sistema.")
            .orElse(local + "\n\n(No se pudo contactar al modelo de IA; se muestra el análisis local.)");
    }

    private String construirResumenLocal(Indicadores k) {
        StringBuilder sb = new StringBuilder();
        sb.append("DIAGNÓSTICO EJECUTIVO — ").append(LocalDateTime.now().format(FORMATO_FECHA_HORA)).append('\n');
        sb.append("Fuente: análisis local de PuntoDeVenta.accdb\n\n");

        sb.append("1) VENTAS\n");
        if (k.ventasTotales == 0) {
            sb.append("  - Aún no hay ventas registradas; los análisis de demanda se activarán con las primeras ventas.\n");
        } else {
            sb.append("  - Histórico: ").append(k.ventasTotales).append(" tickets por ").append(moneda(k.montoTotal))
              .append(" (ticket promedio ").append(moneda(k.ticketPromedio)).append(").\n");
            sb.append("  - Hoy: ").append(k.ventasHoy).append(" ticket(s), ").append(moneda(k.montoHoy)).append(".\n");
            sb.append("  - Este mes: ").append(k.ventasMes).append(" ticket(s), ").append(moneda(k.montoMes)).append(".\n");
            if (k.ultimaVenta != null) {
                sb.append("  - Última venta registrada: ").append(k.ultimaVenta.format(FORMATO_FECHA_HORA)).append(".\n");
            }
        }

        sb.append("\n2) LO QUE MÁS SE VENDE\n");
        if (k.topProductos.isEmpty()) {
            sb.append("  - Sin datos suficientes.\n");
        } else {
            sb.append("  - Productos (unidades): ").append(k.topProductos.stream()
                .map(e -> e.getKey() + " (" + e.getValue() + ")").collect(Collectors.joining("; "))).append(".\n");
            sb.append("  - Categorías (ingresos): ").append(k.topCategorias.stream()
                .map(e -> e.getKey() + " (" + moneda(e.getValue()) + ")").collect(Collectors.joining("; "))).append(".\n");
        }

        sb.append("\n3) DEVOLUCIONES\n");
        sb.append("  - ").append(k.devoluciones).append(" devolución(es), reembolsos por ").append(moneda(k.reembolsos));
        if (k.ventasTotales > 0) {
            sb.append(String.format(Locale.US, " (%.1f%% de los tickets)", k.tasaDevoluciones * 100));
        }
        sb.append(".\n");

        sb.append("\n4) INVENTARIO\n");
        sb.append("  - ").append(k.productosActivos).append(" productos activos; ").append(k.productosBajoStock)
          .append(" en o por debajo del mínimo.\n");
        if (k.urgentes.isEmpty()) {
            sb.append("  - Ningún producto requiere reabastecimiento urgente.\n");
        } else {
            for (SugerenciaReabastecimiento s : k.urgentes.stream().limit(5).collect(Collectors.toList())) {
                sb.append("  - ").append(s.getNombre()).append(": stock ").append(s.getStockActual())
                  .append(" (mín. ").append(s.getStockMinimo()).append("), ").append(textoPedido(s)).append(".\n");
            }
            if (k.urgentes.size() > 5) sb.append("  - ... y ").append(k.urgentes.size() - 5).append(" más.\n");
        }

        sb.append("\n5) RECOMENDACIONES\n");
        for (String r : construirRecomendaciones(k)) sb.append("  - ").append(r).append('\n');
        return sb.toString().trim();
    }

    private List<String> construirRecomendaciones(Indicadores k) {
        List<String> r = new ArrayList<>();
        if (!k.urgentes.isEmpty()) {
            r.add("Resurtir hoy: " + k.urgentes.stream().limit(3).map(s -> s.getNombre() + " (" + textoPedido(s) + ")")
                .collect(Collectors.joining(", ")) + ".");
        }
        if (k.ventasTotales > 0 && k.tasaDevoluciones > 0.05) {
            r.add("La tasa de devoluciones supera el 5%; revise motivos frecuentes y calidad de proveedores.");
        }
        if (k.topCategorias.size() >= 2 && k.montoCategorias > 0) {
            Map.Entry<String, Double> lider = k.topCategorias.get(0);
            double participacion = lider.getValue() / k.montoCategorias;
            if (participacion > 0.40) {
                r.add(String.format(Locale.US, "La categoría '%s' concentra %.0f%% de los ingresos; mantenga su stock protegido y promueva las demás.",
                    lider.getKey(), participacion * 100));
            }
        }
        if (!k.topProductos.isEmpty()) {
            r.add("Producto estrella: " + k.topProductos.get(0).getKey() + ". Evite que se agote y ofrézcalo junto con artículos complementarios.");
        }
        if (k.ventasTotales > 0 && k.ventasHoy == 0) {
            r.add("Hoy aún no hay ventas registradas; considere una promoción de temporada o paquetes escolares.");
        }
        if (r.isEmpty()) r.add("Operación estable: siga registrando ventas para afinar las predicciones.");
        return r;
    }

    // 4. Chat empresarial

    public String responderConsultaEmpresarial(String preguntaUsuario) {
        String pregunta = preguntaUsuario == null ? "" : preguntaUsuario.trim();
        if (pregunta.isEmpty()) {
            return "Escriba una pregunta sobre ventas, inventario, devoluciones o productos.";
        }

        if (clienteLLM != null && clienteLLM.estaDisponible()) {
            String mensaje = "DATOS ACTUALES DEL NEGOCIO:\n" + construirContextoNegocio()
                + "\n\nPREGUNTA DEL DUEÑO: " + pregunta;
            Optional<String> respuesta = clienteLLM.generar(INSTRUCCION_SISTEMA, mensaje);
            if (respuesta.isPresent()) return respuesta.get();
            return responderLocal(pregunta) + "\n(Sin conexión con el modelo de IA; respuesta del análisis local.)";
        }
        return responderLocal(pregunta);
    }

    // Interpreta intenciones frecuentes en espanol y contesta con cifras reales
    private String responderLocal(String pregunta) {
        String q = normalizar(pregunta);
        Indicadores k = calcularIndicadores();

        if (contiene(q, "resurtir", "reabastec", "que pedir", "que comprar", "pedido", "surtir", "pedir")) {
            if (k.urgentes.isEmpty()) return "No hay productos urgentes por resurtir. El inventario está dentro de los mínimos.";
            return "Conviene resurtir:\n" + k.urgentes.stream().limit(6)
                .map(s -> "- " + s.getNombre() + ": quedan " + s.getStockActual() + " (mín. " + s.getStockMinimo()
                    + "), " + textoPedido(s) + ".")
                .collect(Collectors.joining("\n"));
        }
        if (contiene(q, "bajo stock", "poco stock", "stock bajo", "agotad", "agotar", "sin stock", "existencias bajas", "inventario bajo", "stock critico", "stock minimo")) {
            List<Producto> bajos = fuente.listarTodosProductos().stream()
                .filter(p -> esProductoDeInventario(p) && p.getStock() <= p.getStockMinimo())
                .sorted(Comparator.comparingInt(Producto::getStock))
                .collect(Collectors.toList());
            if (bajos.isEmpty()) return "Ningún producto activo está en o por debajo de su stock mínimo.";
            return bajos.size() + " producto(s) con stock bajo:\n" + bajos.stream().limit(8)
                .map(p -> "- " + p.getNombre() + ": " + p.getStock() + " en existencia (mín. " + p.getStockMinimo() + ")")
                .collect(Collectors.joining("\n"));
        }
        if (contiene(q, "mas vendido", "mas se vende", "top", "popular", "estrella", "mejor vendido", "mas vende")) {
            if (k.topProductos.isEmpty()) return "Todavía no hay ventas registradas para determinar los más vendidos.";
            return "Productos más vendidos (unidades):\n" + k.topProductos.stream()
                .map(e -> "- " + e.getKey() + ": " + e.getValue()).collect(Collectors.joining("\n"));
        }
        if (contiene(q, "devoluc", "reembols")) {
            return k.devoluciones == 0
                ? "No hay devoluciones registradas."
                : String.format(Locale.US, "Hay %d devolución(es) con reembolsos por %s, equivalente a %.1f%% de los tickets.",
                    k.devoluciones, moneda(k.reembolsos), k.tasaDevoluciones * 100);
        }
        if (contiene(q, "categoria")) {
            if (k.topCategorias.isEmpty()) return "Aún no hay ventas para analizar por categoría.";
            return "Categorías con más ingresos:\n" + k.topCategorias.stream()
                .map(e -> "- " + e.getKey() + ": " + moneda(e.getValue())).collect(Collectors.joining("\n"));
        }
        if (contiene(q, "ticket promedio", "promedio", "venta promedio")) {
            return k.ventasTotales == 0 ? "Aún no hay ventas registradas."
                : "El ticket promedio es " + moneda(k.ticketPromedio) + " sobre " + k.ventasTotales + " ventas.";
        }
        if (contiene(q, "hoy")) {
            return "Hoy llevamos " + k.ventasHoy + " venta(s) por " + moneda(k.montoHoy) + ".";
        }
        if (contiene(q, "este mes", "del mes", "mensual", " mes")) {
            return "En el mes actual: " + k.ventasMes + " venta(s) por " + moneda(k.montoMes) + ".";
        }
        if (contiene(q, "resumen", "diagnostico", "panorama", "como vamos", "como va")) {
            return construirResumenLocal(k);
        }
        if (contiene(q, "cuanto", "vendimos", "vendido", "ventas", "ingreso", "total", "factur")) {
            return k.ventasTotales == 0
                ? "Aún no hay ventas registradas."
                : "Ventas históricas: " + k.ventasTotales + " tickets por " + moneda(k.montoTotal)
                    + ". Hoy: " + moneda(k.montoHoy) + ". Este mes: " + moneda(k.montoMes) + ".";
        }
        return "Puedo responder sobre: qué resurtir, productos con bajo stock, más vendidos, ventas de hoy o del mes, "
            + "total vendido, ticket promedio, categorías, devoluciones y un resumen general. "
            + "(Con Ollama activo puedo contestar preguntas más abiertas.)";
    }

    // Contexto compacto que se envia al LLM (solo agregados del negocio, sin datos de clientes)
    private String construirContextoNegocio() {
        Indicadores k = calcularIndicadores();
        StringBuilder sb = new StringBuilder();
        sb.append("Fecha actual: ").append(LocalDate.now().format(FORMATO_FECHA)).append('\n');
        sb.append("Productos activos: ").append(k.productosActivos).append("; en o bajo mínimo: ").append(k.productosBajoStock).append('\n');
        sb.append("Ventas históricas: ").append(k.ventasTotales).append(" tickets, ").append(moneda(k.montoTotal))
          .append(", ticket promedio ").append(moneda(k.ticketPromedio)).append('\n');
        sb.append("Ventas de hoy: ").append(k.ventasHoy).append(" tickets, ").append(moneda(k.montoHoy)).append('\n');
        sb.append("Ventas del mes: ").append(k.ventasMes).append(" tickets, ").append(moneda(k.montoMes)).append('\n');
        sb.append("Devoluciones: ").append(k.devoluciones).append(", reembolsos ").append(moneda(k.reembolsos))
          .append(String.format(Locale.US, ", tasa %.1f%% de tickets", k.tasaDevoluciones * 100)).append('\n');
        sb.append("Top productos (unidades): ").append(k.topProductos.isEmpty() ? "sin datos" : k.topProductos.stream()
            .map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining("; "))).append('\n');
        sb.append("Top categorías (ingresos): ").append(k.topCategorias.isEmpty() ? "sin datos" : k.topCategorias.stream()
            .map(e -> e.getKey() + "=" + moneda(e.getValue())).collect(Collectors.joining("; "))).append('\n');
        sb.append("Reabastecimiento sugerido (14 días): ");
        if (k.urgentes.isEmpty()) {
            sb.append("ninguno urgente\n");
        } else {
            sb.append('\n');
            k.urgentes.stream().limit(8).forEach(s -> sb.append("- ").append(s.getNombre())
                .append(": stock ").append(s.getStockActual()).append(", mínimo ").append(s.getStockMinimo())
                .append(", pedir ").append(s.getCantidadSugeridaPedido()).append('\n'));
        }
        return sb.toString();
    }

    // Indicadores

    private static final class Indicadores {
        int ventasTotales;
        double montoTotal;
        double ticketPromedio;
        int ventasHoy;
        double montoHoy;
        int ventasMes;
        double montoMes;
        LocalDateTime ultimaVenta;
        List<Map.Entry<String, Integer>> topProductos = new ArrayList<>();
        List<Map.Entry<String, Double>> topCategorias = new ArrayList<>();
        double montoCategorias;
        int devoluciones;
        double reembolsos;
        double tasaDevoluciones;
        int productosActivos;
        int productosBajoStock;
        List<SugerenciaReabastecimiento> urgentes = new ArrayList<>();
    }

    private Indicadores calcularIndicadores() {
        Indicadores k = new Indicadores();
        List<Venta> ventas = fuente.listarVentas();
        LocalDate hoy = LocalDate.now();
        YearMonth mes = YearMonth.from(hoy);

        Map<String, Integer> unidades = new HashMap<>();
        Map<String, Double> ingresosCategoria = new HashMap<>();
        for (Venta v : ventas) {
            k.ventasTotales++;
            k.montoTotal += v.getTotal();
            LocalDateTime fecha = v.getFechaHora();
            if (fecha != null) {
                if (k.ultimaVenta == null || fecha.isAfter(k.ultimaVenta)) k.ultimaVenta = fecha;
                if (fecha.toLocalDate().equals(hoy)) { k.ventasHoy++; k.montoHoy += v.getTotal(); }
                if (YearMonth.from(fecha).equals(mes)) { k.ventasMes++; k.montoMes += v.getTotal(); }
            }
            for (ItemVenta item : v.getItems()) {
                Producto p = fuente.buscarProductoPorCodigo(item.getCodigo());
                String nombre = p != null ? p.getNombre() : item.getDescripcion();
                String categoria = (p != null && p.getCategoria() != null && !p.getCategoria().isBlank()) ? p.getCategoria() : OTROS;
                unidades.merge(nombre, item.getCantidad(), Integer::sum);
                ingresosCategoria.merge(categoria, item.getImporte(), Double::sum);
            }
        }
        k.ticketPromedio = k.ventasTotales > 0 ? k.montoTotal / k.ventasTotales : 0.0;

        k.topProductos = unidades.entrySet().stream()
            .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
            .limit(3).collect(Collectors.toList());
        k.topCategorias = ingresosCategoria.entrySet().stream()
            .sorted(Map.Entry.<String, Double>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
            .limit(3).collect(Collectors.toList());
        k.montoCategorias = ingresosCategoria.values().stream().mapToDouble(Double::doubleValue).sum();

        List<Devolucion> devs = fuente.listarDevoluciones();
        k.devoluciones = devs.size();
        k.reembolsos = devs.stream().mapToDouble(Devolucion::getTotalReembolso).sum();
        Set<String> ticketsConDevolucion = devs.stream().map(Devolucion::getFolioVentaOriginal)
            .filter(f -> f != null).collect(Collectors.toSet());
        k.tasaDevoluciones = k.ventasTotales > 0 ? ticketsConDevolucion.size() / (double) k.ventasTotales : 0.0;

        for (Producto p : fuente.listarTodosProductos()) {
            if (!esProductoDeInventario(p)) continue;
            k.productosActivos++;
            if (p.getStock() <= p.getStockMinimo()) k.productosBajoStock++;
        }
        k.urgentes = calcularReabastecimientoSugerido(HORIZONTE_DEFECTO).stream()
            .filter(SugerenciaReabastecimiento::isUrgente)
            .collect(Collectors.toList());
        return k;
    }

    // 5. Analisis de reportes

    public String analizarReporte(String nombreReporte, LocalDate inicio, LocalDate fin, String categoria, String subcategoria) {
        String nombre = (nombreReporte == null || nombreReporte.isBlank()) ? "Reporte" : nombreReporte.trim();
        String cat = filtroActivo(categoria, "todas las categorias");
        String sub = filtroActivo(subcategoria, "todas las subcategorias", "todas");
        String normNombre = normalizar(nombre);
        boolean deInventario = normNombre.contains("inventario") || normNombre.contains("stock");
        boolean deDevoluciones = normNombre.contains("devol");

        String datos = construirDatosReporte(deInventario, deDevoluciones, inicio, fin, cat, sub);
        String periodo = descripcionPeriodo(inicio, fin);
        String filtros = (cat == null ? "todas las categorías" : cat) + (sub == null ? "" : " / " + sub);
        String local = "ANÁLISIS DEL REPORTE: " + nombre + "\nPeriodo: " + periodo + " | Filtro: " + filtros + "\n\n" + datos;

        if (clienteLLM == null || !clienteLLM.estaDisponible()) return local;

        String instruccion = INSTRUCCION_SISTEMA + " Los números ya vienen calculados: cítalos tal cual, nunca los recalcules ni inventes otros.";
        String pregunta = "Interpreta para el dueño de la papelería el reporte \"" + nombre + "\" (" + periodo + ", " + filtros + "). "
            + "Escribe máximo 120 palabras: 2 o 3 hallazgos y 2 acciones concretas.\n\nDATOS DEL REPORTE:\n" + datos;
        return clienteLLM.generar(instruccion, pregunta)
            .map(t -> "ANÁLISIS DEL REPORTE: " + nombre + "\nPeriodo: " + periodo + " | Filtro: " + filtros + "\n\n" + t
                + "\n\n— Redactado con " + clienteLLM.getProveedor() + " a partir de los datos del reporte.")
            .orElse(local + "\n\n(No se pudo contactar al modelo local; se muestra el análisis estadístico.)");
    }

    private static String filtroActivo(String valor, String... sinFiltro) {
        if (valor == null || valor.isBlank()) return null;
        String n = normalizar(valor);
        for (String s : sinFiltro) if (n.equals(s)) return null;
        return valor.trim();
    }

    private static String descripcionPeriodo(LocalDate inicio, LocalDate fin) {
        if (inicio == null && fin == null) return "todo el historial";
        if (inicio != null && fin != null) return inicio.format(FORMATO_FECHA) + " al " + fin.format(FORMATO_FECHA);
        return inicio != null ? "desde " + inicio.format(FORMATO_FECHA) : "hasta " + fin.format(FORMATO_FECHA);
    }

    private static boolean enRango(LocalDateTime f, LocalDate inicio, LocalDate fin) {
        if (f == null) return true;
        LocalDate d = f.toLocalDate();
        return (inicio == null || !d.isBefore(inicio)) && (fin == null || !d.isAfter(fin));
    }

    private boolean coincideProducto(Producto p, String cat, String sub) {
        if (p == null) return cat == null && sub == null;
        if (cat != null && (p.getCategoria() == null || !p.getCategoria().equalsIgnoreCase(cat))) return false;
        return sub == null || (p.getSubcategoria() != null && p.getSubcategoria().equalsIgnoreCase(sub));
    }

    // Resume solo lo que corresponde al reporte y a sus filtros (esto es lo que se le da al modelo)
    private String construirDatosReporte(boolean deInventario, boolean deDevoluciones,
                                         LocalDate inicio, LocalDate fin, String cat, String sub) {
        StringBuilder sb = new StringBuilder();
        if (deInventario) {
            List<Producto> prods = fuente.listarTodosProductos().stream()
                .filter(ServicioInteligenciaNegocio::esProductoDeInventario)
                .filter(p -> coincideProducto(p, cat, sub)).collect(Collectors.toList());
            List<Producto> bajos = prods.stream().filter(p -> p.getStock() <= p.getStockMinimo())
                .sorted(Comparator.comparingInt(Producto::getStock)).collect(Collectors.toList());
            int unidades = prods.stream().mapToInt(Producto::getStock).sum();
            double valor = prods.stream().mapToDouble(p -> p.getStock() * p.getPrecio()).sum();
            sb.append("Productos activos: ").append(prods.size()).append('\n');
            sb.append("Unidades en existencia: ").append(unidades).append('\n');
            sb.append("Valor del inventario a precio de venta: ").append(moneda(valor)).append('\n');
            sb.append("Productos en o bajo el mínimo: ").append(bajos.size()).append('\n');
            bajos.stream().limit(6).forEach(p -> sb.append("- ").append(p.getNombre()).append(": ")
                .append(p.getStock()).append(" (mín. ").append(p.getStockMinimo()).append(")\n"));
            return sb.toString().trim();
        }

        if (deDevoluciones) {
            List<Devolucion> devs = fuente.listarDevoluciones().stream()
                .filter(d -> enRango(d.getFechaHora(), inicio, fin))
                .filter(d -> (cat == null && sub == null) || d.getItems().stream()
                    .anyMatch(i -> coincideProducto(fuente.buscarProductoPorCodigo(i.getCodigo()), cat, sub)))
                .collect(Collectors.toList());
            double reembolsos = devs.stream().mapToDouble(Devolucion::getTotalReembolso).sum();
            Map<String, Integer> motivos = new HashMap<>();
            Map<String, Integer> productos = new HashMap<>();
            for (Devolucion d : devs) {
                motivos.merge(d.getMotivo() == null ? "Sin motivo" : d.getMotivo(), 1, Integer::sum);
                d.getItems().forEach(i -> productos.merge(i.getDescripcion(), i.getCantDevolver(), Integer::sum));
            }
            sb.append("Devoluciones en el periodo: ").append(devs.size()).append('\n');
            sb.append("Total reembolsado: ").append(moneda(reembolsos)).append('\n');
            sb.append("Motivos más frecuentes: ").append(textoTop(motivos, 3)).append('\n');
            sb.append("Productos más devueltos (unidades): ").append(textoTop(productos, 3));
            return sb.toString().trim();
        }

        // Ventas (reportes de ventas y resumenes ejecutivos)
        List<Venta> ventas = fuente.listarVentas().stream()
            .filter(v -> enRango(v.getFechaHora(), inicio, fin)).collect(Collectors.toList());
        int tickets = 0;
        int unidades = 0;
        double monto = 0;
        Map<String, Integer> porProducto = new HashMap<>();
        Map<String, Double> porCategoria = new HashMap<>();
        Map<LocalDate, Double> porDia = new HashMap<>();
        for (Venta v : ventas) {
            boolean cuenta = false;
            for (ItemVenta i : v.getItems()) {
                Producto p = fuente.buscarProductoPorCodigo(i.getCodigo());
                if (!coincideProducto(p, cat, sub)) continue;
                cuenta = true;
                unidades += i.getCantidad();
                monto += i.getImporte();
                porProducto.merge(p != null ? p.getNombre() : i.getDescripcion(), i.getCantidad(), Integer::sum);
                porCategoria.merge(p != null && p.getCategoria() != null ? p.getCategoria() : OTROS, i.getImporte(), Double::sum);
                if (v.getFechaHora() != null) porDia.merge(v.getFechaHora().toLocalDate(), i.getImporte(), Double::sum);
            }
            if (cuenta) tickets++;
        }
        sb.append("Tickets con ventas: ").append(tickets).append('\n');
        sb.append("Unidades vendidas: ").append(unidades).append('\n');
        sb.append("Ingresos (con descuentos, sin IVA de ticket): ").append(moneda(monto)).append('\n');
        if (tickets > 0) sb.append("Ingreso promedio por ticket: ").append(moneda(monto / tickets)).append('\n');
        sb.append("Productos más vendidos (unidades): ").append(textoTop(porProducto, 3)).append('\n');
        sb.append("Categorías con más ingresos: ").append(porCategoria.isEmpty() ? "sin datos"
            : porCategoria.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(3).map(e -> e.getKey() + " (" + moneda(e.getValue()) + ")").collect(Collectors.joining("; "))).append('\n');
        porDia.entrySet().stream().max(Map.Entry.comparingByValue()).ifPresent(e ->
            sb.append("Mejor día: ").append(e.getKey().format(FORMATO_FECHA)).append(" con ").append(moneda(e.getValue())).append('\n'));
        if (tickets == 0) sb.append("No hay ventas en el periodo y filtros seleccionados.\n");
        return sb.toString().trim();
    }

    private static String textoTop(Map<String, Integer> mapa, int n) {
        if (mapa.isEmpty()) return "sin datos";
        return mapa.entrySet().stream()
            .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
            .limit(n).map(e -> e.getKey() + " (" + e.getValue() + ")").collect(Collectors.joining("; "));
    }

    // Utilerias

    // "pedir 12 pzas" o, si el stock solo esta en el minimo y no hay demanda, una nota en lugar de "pedir 0"
    private static String textoPedido(SugerenciaReabastecimiento s) {
        return s.getCantidadSugeridaPedido() > 0
            ? "pedir " + s.getCantidadSugeridaPedido() + (s.getCantidadSugeridaPedido() == 1 ? " pza" : " pzas")
            : "en el mínimo, sin pedido necesario por ahora";
    }

    private static String moneda(double valor) {
        synchronized (MONEDA) {
            return MONEDA.format(valor);
        }
    }

    private static boolean contiene(String texto, String... claves) {
        for (String c : claves) {
            if (texto.contains(c)) return true;
        }
        return false;
    }

    // Minusculas y sin acentos para comparar texto en espanol
    static String normalizar(String texto) {
        if (texto == null) return "";
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "")
            .toLowerCase(Locale.ROOT)
            .trim();
    }
}
