package application.controlador;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import application.modelo.ItemVenta;
import application.modelo.ia.IServicioInteligencia;
import application.modelo.ia.RecomendacionProducto;
import application.modelo.ia.SugerenciaReabastecimiento;
import application.modelo.servicio.ServicioVentas;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.Tooltip;

// Controlador del asistente de IA: pestaña "Asistente IA" y sugerencias dentro de Ventas.
// Todas las consultas (que pueden usar red) se ejecutan en hilos de fondo para no congelar JavaFX.
public class ControladorIA {

    private static final int HORIZONTE_DIAS = 14;

    private final VistaControlador vista;
    private final ServicioVentas servicioVentas;
    private final IServicioInteligencia servicio;
    private final Runnable alCambiarCarrito;

    private final ObservableList<SugerenciaReabastecimiento> filasReabastecimiento = FXCollections.observableArrayList();
    private final AtomicInteger versionRecomendaciones = new AtomicInteger();

    public ControladorIA(VistaControlador vista, ServicioVentas servicioVentas,
                         IServicioInteligencia servicio, Runnable alCambiarCarrito) {
        this.vista = vista;
        this.servicioVentas = servicioVentas;
        this.servicio = servicio;
        this.alCambiarCarrito = alCambiarCarrito;

        configurarTablaReabastecimiento();
        configurarEventosAsistente();
        configurarRecomendacionesEnVentas();
        vista.getBtnAnalizarReporteIA().setOnAction(e -> analizarReporteSeleccionado());
    }

    // ==================== PESTAÑA ASISTENTE IA ====================

    private void configurarTablaReabastecimiento() {
        vista.getColRebCodigo().setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().getCodigo()));
        vista.getColRebProducto().setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().getNombre()));
        vista.getColRebStock().setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().getStockActual()));
        vista.getColRebMinimo().setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().getStockMinimo()));
        vista.getColRebVentaDia().setCellValueFactory(c ->
            new ReadOnlyObjectWrapper<>(String.format(Locale.US, "%.2f", c.getValue().getPromedioDiarioVenta())));
        vista.getColRebSugerido().setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().getCantidadSugeridaPedido()));
        vista.getColRebPrioridad().setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().getPrioridad()));

        vista.getColRebPrioridad().setCellFactory(col -> new TableCell<SugerenciaReabastecimiento, String>() {
            @Override
            protected void updateItem(String prioridad, boolean vacia) {
                super.updateItem(prioridad, vacia);
                if (vacia || prioridad == null) {
                    setText(null);
                    setStyle("");
                    return;
                }
                setText(prioridad);
                String color = switch (prioridad) {
                    case SugerenciaReabastecimiento.URGENTE -> "#DC2626";
                    case SugerenciaReabastecimiento.PRONTO -> "#D97706";
                    default -> "#16A34A";
                };
                setStyle("-fx-text-fill: " + color + "; -fx-font-weight: bold; -fx-alignment: CENTER;");
            }
        });

        vista.getTblReabastecimiento().setItems(filasReabastecimiento);
        vista.getTblReabastecimiento().setPlaceholder(
            new Label("Presione «Analizar Inventario y Demanda» para calcular qué conviene resurtir."));
    }

    private void configurarEventosAsistente() {
        vista.getLblEstadoIA().setText(servicio.describirModo());
        vista.getTxtChatHistorialIA().setText("Asistente: Hola, soy el asistente de la papelería. Pregúnteme por ventas, "
            + "inventario, devoluciones o qué conviene resurtir.\n\n");

        vista.getBtnAnalizarInventarioIA().setOnAction(e -> analizarInventario());
        vista.getBtnGenerarDiagnosticoIA().setOnAction(e -> generarDiagnostico());
        vista.getBtnConsultarIA().setOnAction(e -> consultar(vista.getTxtPreguntaIA().getText()));
        vista.getTxtPreguntaIA().setOnAction(e -> vista.getBtnConsultarIA().fire());

        vista.getBtnChipResurtirIA().setOnAction(e -> consultar(vista.getBtnChipResurtirIA().getText()));
        vista.getBtnChipMasVendidoIA().setOnAction(e -> consultar(vista.getBtnChipMasVendidoIA().getText()));
        vista.getBtnChipResumenVentasIA().setOnAction(e -> consultar(vista.getBtnChipResumenVentasIA().getText()));

        // Los datos cambian con cada venta: se recalcula el reabastecimiento al entrar a la pestaña
        vista.getTabAsistenteIA().setOnSelectionChanged(e -> {
            if (vista.getTabAsistenteIA().isSelected() && !vista.getBtnAnalizarInventarioIA().isDisabled()) {
                analizarInventario();
            }
        });
    }

    private void analizarInventario() {
        Button boton = vista.getBtnAnalizarInventarioIA();
        boton.setDisable(true);
        vista.getLblMensajeEstado().setText("Analizando inventario y demanda...");

        Task<List<SugerenciaReabastecimiento>> tarea = new Task<>() {
            @Override
            protected List<SugerenciaReabastecimiento> call() {
                return servicio.calcularReabastecimientoSugerido(HORIZONTE_DIAS);
            }
        };
        tarea.setOnSucceeded(e -> {
            List<SugerenciaReabastecimiento> resultado = tarea.getValue();
            filasReabastecimiento.setAll(resultado);
            long urgentes = resultado.stream().filter(SugerenciaReabastecimiento::isUrgente).count();
            vista.getLblMensajeEstado().setText("Análisis listo: " + resultado.size()
                + " producto(s) por atender, " + urgentes + " urgente(s).");
            boton.setDisable(false);
        });
        tarea.setOnFailed(e -> {
            vista.getLblMensajeEstado().setText("No se pudo completar el análisis de inventario.");
            boton.setDisable(false);
        });
        ejecutarEnSegundoPlano(tarea);
    }

    private void generarDiagnostico() {
        Button boton = vista.getBtnGenerarDiagnosticoIA();
        boton.setDisable(true);
        vista.getTxtResumenIA().setText("Generando diagnóstico con los datos del negocio...");
        vista.getLblMensajeEstado().setText("Generando diagnóstico inteligente...");

        Task<String> tarea = new Task<>() {
            @Override
            protected String call() {
                return servicio.generarResumenEjecutivoInteligente();
            }
        };
        tarea.setOnSucceeded(e -> {
            vista.getTxtResumenIA().setText(tarea.getValue());
            vista.getLblMensajeEstado().setText("Diagnóstico generado.");
            boton.setDisable(false);
        });
        tarea.setOnFailed(e -> {
            vista.getTxtResumenIA().setText("No se pudo generar el diagnóstico. Intente de nuevo.");
            vista.getLblMensajeEstado().setText("Error al generar el diagnóstico.");
            boton.setDisable(false);
        });
        ejecutarEnSegundoPlano(tarea);
    }

    private void consultar(String texto) {
        String pregunta = texto == null ? "" : texto.trim();
        if (pregunta.isEmpty() || vista.getBtnConsultarIA().isDisabled()) return;

        vista.getTxtChatHistorialIA().appendText("Tú: " + pregunta + "\n");
        vista.getTxtPreguntaIA().clear();
        vista.getBtnConsultarIA().setDisable(true);
        vista.getLblMensajeEstado().setText("Consultando al asistente...");

        Task<String> tarea = new Task<>() {
            @Override
            protected String call() {
                return servicio.responderConsultaEmpresarial(pregunta);
            }
        };
        tarea.setOnSucceeded(e -> {
            vista.getTxtChatHistorialIA().appendText("Asistente: " + tarea.getValue() + "\n\n");
            vista.getLblMensajeEstado().setText("Consulta respondida.");
            vista.getBtnConsultarIA().setDisable(false);
            vista.getTxtPreguntaIA().requestFocus();
        });
        tarea.setOnFailed(e -> {
            vista.getTxtChatHistorialIA().appendText("Asistente: No pude procesar la consulta. Intente de nuevo.\n\n");
            vista.getLblMensajeEstado().setText("Error al consultar al asistente.");
            vista.getBtnConsultarIA().setDisable(false);
        });
        ejecutarEnSegundoPlano(tarea);
    }

    // ==================== SUGERENCIAS EN LA PESTAÑA VENTAS ====================

    private void configurarRecomendacionesEnVentas() {
        servicioVentas.getCarrito().addListener((ListChangeListener<ItemVenta>) cambio -> actualizarRecomendaciones());
    }

    private void actualizarRecomendaciones() {
        List<String> codigos = servicioVentas.getCarrito().stream()
            .map(ItemVenta::getCodigo)
            .filter(c -> c != null && !c.toUpperCase(Locale.ROOT).startsWith("SRV-"))
            .distinct()
            .toList();
        int version = versionRecomendaciones.incrementAndGet();
        if (codigos.isEmpty()) {
            ocultarRecomendaciones();
            return;
        }

        Task<List<RecomendacionProducto>> tarea = new Task<>() {
            @Override
            protected List<RecomendacionProducto> call() {
                return servicio.recomendarProductosParaCarrito(codigos);
            }
        };
        tarea.setOnSucceeded(e -> {
            // Si el carrito cambio mientras se calculaba, este resultado ya esta obsoleto
            if (version == versionRecomendaciones.get()) mostrarRecomendaciones(tarea.getValue());
        });
        tarea.setOnFailed(e -> {
            if (version == versionRecomendaciones.get()) ocultarRecomendaciones();
        });
        ejecutarEnSegundoPlano(tarea);
    }

    private void mostrarRecomendaciones(List<RecomendacionProducto> recomendaciones) {
        vista.getContenedorChipsIA().getChildren().clear();
        if (recomendaciones.isEmpty()) {
            ocultarRecomendaciones();
            return;
        }
        for (RecomendacionProducto r : recomendaciones) {
            Button chip = new Button("+ " + recortar(r.getNombre(), 30) + " (" + Controlador.formatearMoneda(r.getPrecio()) + ")");
            chip.getStyleClass().add("btn-chip");
            chip.setMnemonicParsing(false);
            chip.setTooltip(new Tooltip(r.getRazon() + "\nConfianza: " + r.getConfianzaPorcentaje() + "%"));
            chip.setOnAction(e -> agregarSugerencia(r));
            vista.getContenedorChipsIA().getChildren().add(chip);
        }
        vista.getBoxRecomendacionIA().setVisible(true);
        vista.getBoxRecomendacionIA().setManaged(true);
    }

    private void ocultarRecomendaciones() {
        vista.getContenedorChipsIA().getChildren().clear();
        vista.getBoxRecomendacionIA().setVisible(false);
        vista.getBoxRecomendacionIA().setManaged(false);
    }

    private void agregarSugerencia(RecomendacionProducto r) {
        try {
            servicioVentas.agregarArticulo(r.getCodigo(), 1);
            alCambiarCarrito.run();
            vista.getLblMensajeEstado().setText("'" + r.getNombre() + "' agregado desde la sugerencia del asistente.");
        } catch (IllegalArgumentException ex) {
            vista.getLblMensajeEstado().setText("No se pudo agregar la sugerencia: " + ex.getMessage());
        }
        vista.getTxtCodigoBarras().requestFocus();
    }

    // ==================== ANALISIS IA EN LA PESTAÑA REPORTES ====================

    private static final String MARCA_ANALISIS = "\n\n==== ANÁLISIS IA ====\n";

    private void analizarReporteSeleccionado() {
        String reporte = vista.getCmbTipoReporte().getValue();
        if (reporte == null || reporte.isBlank()) {
            vista.getLblEstadoReporte().setText("Seleccione un reporte para analizarlo con IA.");
            return;
        }
        java.time.LocalDate inicio = vista.getDpFechaInicio().getValue();
        java.time.LocalDate fin = vista.getDpFechaFin().getValue();
        String categoria = vista.getCmbCategoriaReporte().getValue();
        String subcategoria = vista.getCmbSubcategoriaReporte().getValue();

        Button boton = vista.getBtnAnalizarReporteIA();
        boton.setDisable(true);
        vista.getLblEstadoReporte().setText("Analizando el reporte con IA local...");
        mostrarAnalisisReporte("Analizando con el modelo local (puede tardar unos segundos)...");

        Task<String> tarea = new Task<>() {
            @Override
            protected String call() {
                return servicio.analizarReporte(reporte, inicio, fin, categoria, subcategoria);
            }
        };
        tarea.setOnSucceeded(e -> {
            mostrarAnalisisReporte(tarea.getValue());
            vista.getLblEstadoReporte().setText("Análisis IA listo: " + reporte);
            boton.setDisable(false);
        });
        tarea.setOnFailed(e -> {
            mostrarAnalisisReporte("No se pudo analizar el reporte. Intente de nuevo.");
            vista.getLblEstadoReporte().setText("Error al analizar el reporte.");
            boton.setDisable(false);
        });
        ejecutarEnSegundoPlano(tarea);
    }

    // Conserva los detalles tecnicos del reporte y reemplaza solo la seccion de analisis anterior
    private void mostrarAnalisisReporte(String analisis) {
        String actual = vista.getTxtDetallesReporte().getText();
        if (actual == null) actual = "";
        int pos = actual.indexOf(MARCA_ANALISIS);
        String base = (pos >= 0 ? actual.substring(0, pos) : actual).stripTrailing();
        vista.getTxtDetallesReporte().setText(base + MARCA_ANALISIS + analisis);
    }

    // ==================== AUXILIARES ====================

    private static String recortar(String texto, int max) {
        if (texto == null) return "";
        return texto.length() <= max ? texto : texto.substring(0, max - 1).trim() + "…";
    }

    // Hilo daemon: si el usuario cierra la app durante una llamada HTTP, no se queda colgada
    private static void ejecutarEnSegundoPlano(Task<?> tarea) {
        Thread hilo = new Thread(tarea, "asistente-ia");
        hilo.setDaemon(true);
        hilo.start();
    }
}
