package application.controlador;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import application.modelo.Categoria;
import application.modelo.Devolucion;
import application.modelo.ItemDevolucion;
import application.modelo.ItemVenta;
import application.modelo.MovimientoInventario;
import application.modelo.Producto;
import application.modelo.Subcategoria;
import application.modelo.Venta;
import application.modelo.datos.RepositorioDatos;
<<<<<<< HEAD
import application.modelo.ia.ServicioInteligenciaNegocio;
=======
>>>>>>> 65c6be271f5caa14788110a5128a3a4fd70cf717
import application.modelo.reporte.IReporte;
import application.modelo.reporte.ReporteBase;
import application.modelo.reporte.ReporteJasper;
import application.modelo.servicio.ServicioDevoluciones;
import application.modelo.servicio.ServicioInventario;
import application.modelo.servicio.ServicioProductos;
import application.modelo.servicio.ServicioVentas;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Tab;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.TextInputDialog;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import net.sf.jasperreports.engine.JasperPrint;

// Controlador MVC optimizado (lambdas sin reflexion, FilteredList/SortedList, caches LRU y tareas unificadas)
public class Controlador {

    private static final DateTimeFormatter FORMATO_RELOJ = DateTimeFormatter.ofPattern("dd/MM/yyyy | HH:mm:ss");
    private static final DateTimeFormatter FORMATO_FECHA_CORTA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final NumberFormat FORMATO_MONEDA = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("es-MX"));
    private static final int MAX_CACHE_IMAGENES = 64;

    private final VistaControlador vista;
    private final RepositorioDatos repositorio = RepositorioDatos.getInstancia();
    private final ServicioVentas servicioVentas = new ServicioVentas(repositorio);
    private final ServicioProductos servicioProductos = new ServicioProductos(repositorio);
    private final ServicioInventario servicioInventario = new ServicioInventario(repositorio);
    private final ServicioDevoluciones servicioDevoluciones = new ServicioDevoluciones(repositorio);
<<<<<<< HEAD
    private final ControladorIA controladorIA;
=======
>>>>>>> 65c6be271f5caa14788110a5128a3a4fd70cf717

    // Cache LRU de imagenes de productos (evita lecturas repetidas en disco en tablas de 400+ productos)
    private final Map<String, Image> cacheImagenes = new LinkedHashMap<>(MAX_CACHE_IMAGENES, 0.75f, true) {
        private static final long serialVersionUID = 1L;
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Image> eldest) {
            return size() > MAX_CACHE_IMAGENES;
        }
    };

    // Cache de paginas renderizadas de JasperReports para paginacion instantanea
    private final Map<String, Image> cachePaginasReporte = new HashMap<>();
    private JasperPrint ultimoJasperPrint;
    private int paginaActualReporte = 0;
    private float zoomReporte = 1.35f;
    private File ultimoPdfExportado;

    private Timeline relojEnVivo;
    private final PauseTransition debounceBusqueda = new PauseTransition(Duration.millis(150));
    private boolean actualizandoFiltroInventario = false;
    private boolean inventarioSucio = false;
    private boolean catalogoSucio = false;

    public static String formatearMoneda(double monto) {
        return FORMATO_MONEDA.format(monto);
    }

    public Controlador(VistaControlador vista) {
        this.vista = vista;
        inicializarTablas();
        inicializarNavegacionYMenus();
        inicializarDatosComponentes();
        configurarEventosVentas();
        configurarEventosProductos();
        configurarEventosInventario();
        configurarEventosDevoluciones();
        configurarEventosReportes();
        configurarAtajosTeclado();
<<<<<<< HEAD
        // Asistente de IA (reabastecimiento, diagnostico, chat y sugerencias en Ventas)
        controladorIA = new ControladorIA(vista, servicioVentas, new ServicioInteligenciaNegocio(repositorio), () -> {
            vista.getTblProductos().refresh();
            recalcularTotalesVenta();
        });
=======
>>>>>>> 65c6be271f5caa14788110a5128a3a4fd70cf717
        iniciarRelojEnVivo();
    }

    public void detenerReloj() {
        if (relojEnVivo != null) relojEnVivo.stop();
        debounceBusqueda.stop();
    }

    private void iniciarRelojEnVivo() {
        vista.getLblFechaHora().setText(LocalDateTime.now().format(FORMATO_RELOJ));
        relojEnVivo = new Timeline(new KeyFrame(Duration.seconds(1), evento ->
            vista.getLblFechaHora().setText(LocalDateTime.now().format(FORMATO_RELOJ))
        ));
        relojEnVivo.setCycleCount(Animation.INDEFINITE);
        relojEnVivo.play();
    }

    private void configurarAtajosTeclado() {
        vista.getMenuNuevaVenta().setAccelerator(new KeyCodeCombination(KeyCode.N, KeyCombination.CONTROL_DOWN));
        vista.getMenuAtajos().setAccelerator(new KeyCodeCombination(KeyCode.F1));

        vista.getTabPanePrincipal().sceneProperty().addListener((obs, anterior, nuevaEscena) -> {
            if (nuevaEscena != null) adjuntarFiltroTeclado(nuevaEscena);
        });
        if (vista.getTabPanePrincipal().getScene() != null) {
            adjuntarFiltroTeclado(vista.getTabPanePrincipal().getScene());
        }
    }

    private void adjuntarFiltroTeclado(Scene escena) {
        escena.addEventFilter(KeyEvent.KEY_PRESSED, evento -> {
            KeyCode codigo = evento.getCode();
            boolean enVentas = vista.getTabPanePrincipal().getSelectionModel().getSelectedItem() == vista.getTabVentas();

            if (codigo == KeyCode.F1) {
                vista.getMenuAtajos().fire();
                evento.consume();
            } else if (codigo == KeyCode.F2) {
                seleccionarPestana(vista.getTabProductos());
                vista.getTxtBuscarCatalogo().requestFocus();
                evento.consume();
            } else if (codigo == KeyCode.F4 && enVentas) {
                vista.getBtnModificarCantidad().fire();
                evento.consume();
            } else if (codigo == KeyCode.F12 && enVentas) {
                vista.getBtnCobrar().fire();
                evento.consume();
            } else if (codigo == KeyCode.DELETE && enVentas) {
                Node foco = escena.getFocusOwner();
                if (!(foco instanceof TextInputControl)) {
                    vista.getBtnEliminarArticulo().fire();
                    evento.consume();
                }
            } else if (codigo == KeyCode.ESCAPE && enVentas) {
                vista.getBtnCancelarVenta().fire();
                evento.consume();
            } else if (codigo == KeyCode.N && evento.isControlDown()) {
                vista.getMenuNuevaVenta().fire();
                evento.consume();
            }
        });
    }

    // ==================== TABLAS CON LAMBDAS DIRECTAS (SIN REFLEXION) ====================

    private void inicializarTablas() {
        // 1. Ventas
        vista.getColNumero().setCellValueFactory(c -> c.getValue().numeroProperty().asObject());
        vista.getColCodigo().setCellValueFactory(c -> c.getValue().codigoProperty());
        vista.getColDescripcion().setCellValueFactory(c -> c.getValue().descripcionProperty());
        vista.getColPrecio().setCellValueFactory(c -> c.getValue().precioProperty().asObject());
        vista.getColCantidad().setCellValueFactory(c -> c.getValue().cantidadProperty().asObject());
        vista.getColDescuento().setCellValueFactory(c -> c.getValue().descuentoProperty().asObject());
        vista.getColImporte().setCellValueFactory(c -> c.getValue().importeProperty().asObject());
        formatearColumnaMoneda(vista.getColPrecio());
        formatearColumnaMoneda(vista.getColDescuento());
        formatearColumnaMoneda(vista.getColImporte());
        vista.getTblProductos().setItems(servicioVentas.getCarrito());

        // 2. Catalogo de Productos (FilteredList + SortedList vinculada)
        vista.getColCatCodigo().setCellValueFactory(c -> c.getValue().codigoProperty());
        vista.getColCatNombre().setCellValueFactory(c -> c.getValue().nombreProperty());
        vista.getColCatCategoria().setCellValueFactory(c -> c.getValue().categoriaProperty());
        vista.getColCatSubcategoria().setCellValueFactory(c -> c.getValue().subcategoriaProperty());
        vista.getColCatPrecio().setCellValueFactory(c -> c.getValue().precioProperty().asObject());
        vista.getColCatStock().setCellValueFactory(c -> c.getValue().stockProperty().asObject());
        vista.getColCatStockMin().setCellValueFactory(c -> c.getValue().stockMinimoProperty().asObject());
        vista.getColCatEstado().setCellValueFactory(c -> c.getValue().estadoProperty());
        formatearColumnaMoneda(vista.getColCatPrecio());
        servicioProductos.vincularTabla(vista.getTblCatalogoProductos());

        // 3. Inventario
        vista.getColInvCodigo().setCellValueFactory(c -> c.getValue().codigoProperty());
        vista.getColInvProducto().setCellValueFactory(c -> c.getValue().productoProperty());
        vista.getColInvCategoria().setCellValueFactory(c -> c.getValue().categoriaProperty());
        vista.getColInvExistencias().setCellValueFactory(c -> c.getValue().existenciasProperty().asObject());
        vista.getColInvStockMinimo().setCellValueFactory(c -> c.getValue().stockMinimoProperty().asObject());
        vista.getColInvEstado().setCellValueFactory(c -> c.getValue().estadoAlertaProperty());
        vista.getColInvUltimoMovimiento().setCellValueFactory(c -> c.getValue().ultimoMovimientoProperty());
        vista.getTblInventario().setItems(servicioInventario.getListaInventario());

        // 4. Devoluciones
        vista.getColDevCodigo().setCellValueFactory(c -> c.getValue().codigoProperty());
        vista.getColDevDescripcion().setCellValueFactory(c -> c.getValue().descripcionProperty());
        vista.getColDevPrecio().setCellValueFactory(c -> c.getValue().precioProperty().asObject());
        vista.getColDevCantComprada().setCellValueFactory(c -> c.getValue().cantCompradaProperty().asObject());
        vista.getColDevCantDevolver().setCellValueFactory(c -> c.getValue().cantDevolverProperty().asObject());
        vista.getColDevSubtotalReembolso().setCellValueFactory(c -> c.getValue().subtotalReembolsoProperty().asObject());
        formatearColumnaMoneda(vista.getColDevPrecio());
        formatearColumnaMoneda(vista.getColDevSubtotalReembolso());
        vista.getTblDevoluciones().setItems(servicioDevoluciones.getItemsDevolucion());
    }

    private <T> void formatearColumnaMoneda(TableColumn<T, Double> columna) {
        columna.setCellFactory(col -> new TableCell<T, Double>() {
            @Override
            protected void updateItem(Double monto, boolean vacio) {
                super.updateItem(monto, vacio);
                setText((vacio || monto == null) ? null : formatearMoneda(monto));
            }
        });
    }

    private void inicializarNavegacionYMenus() {
        vista.getTabPanePrincipal().getSelectionModel().selectedItemProperty().addListener((obs, anterior, nuevaTab) -> {
            if (nuevaTab == null) return;
            vista.getLblMensajeEstado().setText("Pestaña activa: " + nuevaTab.getText());
            if (nuevaTab == vista.getTabVentas()) {
                vista.getTxtCodigoBarras().requestFocus();
            } else if (nuevaTab == vista.getTabProductos()) {
                if (catalogoSucio) {
                    servicioProductos.recargarProductos();
                    catalogoSucio = false;
                }
                actualizarContadorCatalogo();
                vista.getTxtBuscarCatalogo().requestFocus();
            } else if (nuevaTab == vista.getTabInventario()) {
                if (inventarioSucio) {
                    servicioInventario.recargarInventario(vista.getCmbFiltroInventario().getValue());
                    inventarioSucio = false;
                }
                actualizarAlertaStock();
            } else if (nuevaTab == vista.getTabDevoluciones()) {
                vista.getTxtFolioDevolucion().requestFocus();
            }
        });

        vista.getMenuNuevaVenta().setOnAction(e -> {
            seleccionarPestana(vista.getTabVentas());
            limpiarCamposVenta();
        });
        vista.getMenuCancelarVenta().setOnAction(e -> vista.getBtnCancelarVenta().fire());
        vista.getMenuSalir().setOnAction(e -> Platform.exit());
        vista.getMenuAtajos().setOnAction(e -> mostrarAlerta("Atajos de Teclado", "Guía Rápida POS",
            "[F1] Ayuda\n[F2] Buscar en Catálogo\n[F4] Modificar Cantidad\n[F12] Cobrar / Finalizar Venta\n"
                + "[Supr] Quitar Artículo\n[Esc] Cancelar Venta\n[Ctrl+N] Nueva Venta\n[Enter] Agregar producto escaneado",
            AlertType.INFORMATION));
        vista.getMenuAcercaDe().setOnAction(e -> mostrarAlerta("Acerca del Proyecto",
            "Proyecto Integrador - Sistema Punto de Venta (Papelería)",
            "Arquitectura MVC con Java 21, JavaFX, FXML y JasperReports.\n"
                + "Diseño POO con herencia, interfaz IReporte, clases abstractas y persistencia JDBC.\n"
                + "Universidad Autónoma de Tamaulipas - FIT.", AlertType.INFORMATION));
    }

    private void inicializarDatosComponentes() {
        vista.getCmbMetodoPago().setItems(FXCollections.observableArrayList(
            "Efectivo", "Tarjeta de Débito", "Tarjeta de Crédito", "Transferencia Bancaria"
        ));
        vista.getCmbMetodoPago().getSelectionModel().selectFirst();
        vista.getCmbMetodoPago().valueProperty().addListener((obs, anterior, nuevo) -> {
            boolean esEfectivo = "Efectivo".equalsIgnoreCase(nuevo);
            vista.getTxtPagaCon().setDisable(!esEfectivo);
            if (!esEfectivo) {
                vista.getTxtPagaCon().clear();
                vista.getLblCambio().setText(formatearMoneda(0.0));
            } else {
                calcularCambio();
            }
        });

        vista.getCmbFiltroInventario().setItems(FXCollections.observableArrayList(
            ServicioInventario.FILTRO_TODAS,
            ServicioInventario.FILTRO_NORMAL,
            ServicioInventario.FILTRO_CRITICO
        ));
        vista.getCmbFiltroInventario().getSelectionModel().selectFirst();

        vista.getCmbMotivoDevolucion().setItems(FXCollections.observableArrayList(
            "Artículo defectuoso / tinta seca", "Tipo de rayado o medida incorrecta",
            "Empaque roto / dañado", "Cambio de artículo", "Cobro incorrecto"
        ));
        vista.getCmbMotivoDevolucion().getSelectionModel().selectFirst();

        vista.getCmbTipoReporte().setItems(FXCollections.observableArrayList(ReporteJasper.obtenerCatalogoNombres()));
        vista.getCmbTipoReporte().getSelectionModel().selectFirst();
        recargarCombosCategorias();

        vista.getLblAlertaStock().visibleProperty().bind(vista.getLblAlertaStock().textProperty().isNotEmpty());
        vista.getLblAlertaStock().managedProperty().bind(vista.getLblAlertaStock().textProperty().isNotEmpty());
        if (vista.getSepAlertaStock() != null) {
            vista.getSepAlertaStock().visibleProperty().bind(vista.getLblAlertaStock().textProperty().isNotEmpty());
            vista.getSepAlertaStock().managedProperty().bind(vista.getLblAlertaStock().textProperty().isNotEmpty());
        }

        vista.getTxtCantidad().textProperty().addListener((obs, anterior, nuevo) -> {
            if (!nuevo.matches("\\d*")) vista.getTxtCantidad().setText(nuevo.replaceAll("[^\\d]", ""));
        });
        vista.getTxtPagaCon().textProperty().addListener((obs, anterior, nuevo) -> {
            if (!nuevo.matches("\\d*(\\.\\d{0,2})?")) {
                vista.getTxtPagaCon().setText(anterior);
                return;
            }
            calcularCambio();
        });
        vista.getTxtCodigoBarras().setOnAction(e -> vista.getBtnAgregar().fire());

        actualizarAlertaStock();
        actualizarContadorCatalogo();
        recalcularTotalesVenta();
        vista.getLblMensajeEstado().setText("Pestaña activa: Ventas");
        Platform.runLater(() -> vista.getTxtCodigoBarras().requestFocus());
    }

    // ==================== VENTAS ====================

    private void configurarEventosVentas() {
        vista.getBtnSrvCopiaBN().setOnAction(e -> agregarServicioRapido("SRV-COP-BN", "Copia Blanco y Negro", 1.50));
        vista.getBtnSrvImpresionColor().setOnAction(e -> agregarServicioRapido("SRV-IMP-COL", "Impresión a Color", 5.00));
        vista.getBtnSrvEngargolado().setOnAction(e -> agregarServicioRapido("SRV-ENG", "Servicio de Engargolado", 35.00));
        vista.getBtnSrvEnmicado().setOnAction(e -> agregarServicioRapido("SRV-ENM", "Servicio de Enmicado", 15.00));

        vista.getBtnAgregar().setOnAction(e -> {
            String codigo = vista.getTxtCodigoBarras().getText().trim();
            int cantidad = leerCantidadSolicitada();
            try {
                String nombre = servicioVentas.agregarArticulo(codigo, cantidad);
                recalcularTotalesVenta();
                vista.getLblMensajeEstado().setText("'" + nombre + "' agregado (x" + cantidad + ").");
                vista.getTxtCodigoBarras().clear();
                vista.getTxtCantidad().setText("1");
            } catch (IllegalArgumentException ex) {
                mostrarAlerta("Atención", "No se pudo agregar el artículo", ex.getMessage(), AlertType.WARNING);
            }
            vista.getTxtCodigoBarras().requestFocus();
        });

        vista.getBtnBuscar().setOnAction(e -> {
            seleccionarPestana(vista.getTabProductos());
            vista.getLblMensajeEstado().setText("Haga doble clic en un producto o elija uno para agregarlo a la venta.");
        });

        vista.getBtnEliminarArticulo().setOnAction(e -> {
            ItemVenta sel = vista.getTblProductos().getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Carrito", "Selección Requerida", "Seleccione un artículo de la tabla para eliminarlo.", AlertType.WARNING);
                return;
            }
            servicioVentas.quitarArticulo(sel);
            recalcularTotalesVenta();
            vista.getLblMensajeEstado().setText("Artículo '" + sel.getDescripcion() + "' removido del carrito.");
        });

        vista.getBtnModificarCantidad().setOnAction(e -> {
            ItemVenta sel = vista.getTblProductos().getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Carrito", "Selección Requerida", "Seleccione un artículo para cambiar su cantidad.", AlertType.WARNING);
                return;
            }
            pedirTexto("Modificar Cantidad", "Ajustar unidades de: " + sel.getDescripcion(),
                "Nueva cantidad:", String.valueOf(sel.getCantidad())).ifPresent(textoCant -> {
                    try {
                        int cantidad = Integer.parseInt(textoCant.trim());
                        servicioVentas.modificarCantidad(sel, cantidad);
                        vista.getTblProductos().refresh();
                        recalcularTotalesVenta();
                        vista.getLblMensajeEstado().setText("Cantidad actualizada a " + cantidad + " unidad(es).");
                    } catch (NumberFormatException ex) {
                        mostrarAlerta("Error", "Entrada inválida", "Debe ingresar un número entero válido.", AlertType.ERROR);
                    } catch (IllegalArgumentException ex) {
                        mostrarAlerta("Stock insuficiente", "No es posible asignar cantidad", ex.getMessage(), AlertType.WARNING);
                    }
                });
        });

        vista.getBtnAplicarDescuento().setOnAction(e -> {
            ItemVenta sel = vista.getTblProductos().getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Descuentos", "Selección Requerida", "Seleccione un artículo para aplicar descuento.", AlertType.WARNING);
                return;
            }
            pedirTexto("Aplicar Descuento", "Descuento para: " + sel.getDescripcion(),
                "Monto en $ a descontar:", String.valueOf(sel.getDescuento())).ifPresent(textoDesc -> {
                    try {
                        double descuento = Double.parseDouble(textoDesc.trim());
                        servicioVentas.aplicarDescuento(sel, descuento);
                        vista.getTblProductos().refresh();
                        recalcularTotalesVenta();
                        vista.getLblMensajeEstado().setText("Descuento de " + formatearMoneda(descuento)
                            + " aplicado a '" + sel.getDescripcion() + "'.");
                    } catch (NumberFormatException ex) {
                        mostrarAlerta("Error", "Monto inválido", "Ingrese una cantidad numérica válida.", AlertType.ERROR);
                    } catch (IllegalArgumentException ex) {
                        mostrarAlerta("Descuento no válido", "Monto excedido", ex.getMessage(), AlertType.WARNING);
                    }
                });
        });

        vista.getBtnCancelarVenta().setOnAction(e -> {
            if (servicioVentas.getCarrito().isEmpty()) return;
            if (confirmarAccion("Cancelar Venta", "¿Desea cancelar y vaciar la venta actual?")) {
                servicioVentas.vaciarCarrito();
                limpiarCamposVenta();
                recalcularTotalesVenta();
                vista.getLblMensajeEstado().setText("Venta cancelada. Listo para nueva operación.");
            }
        });

        vista.getBtnCobrar().setOnAction(e -> cobrarVentaActual());
    }

    private void cobrarVentaActual() {
        if (servicioVentas.getCarrito().isEmpty()) {
            mostrarAlerta("Venta Vacía", "No hay artículos", "Agregue productos antes de cobrar.", AlertType.WARNING);
            return;
        }
        String metodoPago = vista.getCmbMetodoPago().getValue();
        double pagaCon;
        if ("Efectivo".equalsIgnoreCase(metodoPago)) {
            String textoPago = vista.getTxtPagaCon().getText().trim();
            if (textoPago.isEmpty()) {
                mostrarAlerta("Cobro en Efectivo", "Monto Faltante", "Ingrese con cuánto paga el cliente.", AlertType.WARNING);
                vista.getTxtPagaCon().requestFocus();
                return;
            }
            try {
                pagaCon = Double.parseDouble(textoPago);
            } catch (NumberFormatException ex) {
                mostrarAlerta("Error", "Monto Inválido", "Ingrese un valor numérico correcto.", AlertType.ERROR);
                return;
            }
        } else {
            pagaCon = servicioVentas.calcularTotal();
        }

        try {
            boolean emitirTicket = vista.getChkTicket().isSelected();
            Venta ventaRealizada = servicioVentas.liquidarVenta(metodoPago, pagaCon, emitirTicket);
            inventarioSucio = true;
            actualizarAlertaStock();

            if (emitirTicket) {
                String textoTicket = servicioVentas.getUltimoTicketGenerado() != null
                    ? servicioVentas.getUltimoTicketGenerado()
                    : servicioVentas.generarTextoTicket(ventaRealizada);
                mostrarDialogoDocumentoTexto("Venta Concluida con Éxito", ventaRealizada.generarResumen(),
                    textoTicket, "Ticket_" + ventaRealizada.getFolio() + ".txt");
            } else {
                mostrarAlerta("Venta Concluida con Éxito", ventaRealizada.generarResumen(),
                    "Transacción registrada correctamente en la base de datos.", AlertType.INFORMATION);
            }
            limpiarCamposVenta();
            recalcularTotalesVenta();
            vista.getLblMensajeEstado().setText("Venta " + ventaRealizada.getFolio() + " completada con éxito.");
        } catch (IllegalArgumentException ex) {
            mostrarAlerta("Cobro Denegado", "No es posible liquidar", ex.getMessage(), AlertType.WARNING);
        } catch (IllegalStateException ex) {
            mostrarAlerta("Error de Persistencia", "Transacción revertida", ex.getMessage(), AlertType.ERROR);
        }
    }

    // ==================== PRODUCTOS, CATEGORIAS E IMAGENES ====================

    private void configurarEventosProductos() {
        vista.getTblCatalogoProductos().getSelectionModel().selectedItemProperty().addListener(
            (obs, anterior, seleccionado) -> actualizarVistaPreviaProducto(seleccionado)
        );
        vista.getTblCatalogoProductos().setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                Producto sel = vista.getTblCatalogoProductos().getSelectionModel().getSelectedItem();
                if (sel != null) {
                    seleccionarPestana(vista.getTabVentas());
                    vista.getTxtCodigoBarras().setText(sel.getCodigo());
                    vista.getBtnAgregar().fire();
                }
            }
        });

        debounceBusqueda.setOnFinished(ev -> aplicarFiltroCatalogo(false));
        vista.getTxtBuscarCatalogo().textProperty().addListener((obs, anterior, nuevo) -> debounceBusqueda.playFromStart());
        vista.getBtnFiltrarProductos().setOnAction(e -> {
            debounceBusqueda.stop();
            aplicarFiltroCatalogo(true);
        });
        vista.getCmbFiltroCategoria().setOnAction(e -> {
            cargarSubcategoriasEnCombo(vista.getCmbFiltroSubcategoria(), vista.getCmbFiltroCategoria().getValue());
            aplicarFiltroCatalogo(true);
        });
        vista.getCmbFiltroSubcategoria().setOnAction(e -> aplicarFiltroCatalogo(true));

        vista.getBtnRecargarCatalogo().setOnAction(e -> {
            debounceBusqueda.stop();
            vista.getTxtBuscarCatalogo().clear();
            vista.getCmbFiltroCategoria().getSelectionModel().selectFirst();
            cargarSubcategoriasEnCombo(vista.getCmbFiltroSubcategoria(), vista.getCmbFiltroCategoria().getValue());
            servicioProductos.filtrar("", "Todas las categorías", "Todas");
            servicioProductos.recargarProductos();
            catalogoSucio = false;
            actualizarContadorCatalogo();
            actualizarVistaPreviaProducto(null);
            vista.getLblMensajeEstado().setText("Catálogo completo recargado.");
        });

        vista.getBtnNuevoProducto().setOnAction(e -> mostrarDialogoProducto(null));
        vista.getBtnModificarProducto().setOnAction(e -> {
            Producto sel = vista.getTblCatalogoProductos().getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Catálogo", "Selección Requerida", "Seleccione un producto para modificar.", AlertType.WARNING);
                return;
            }
            mostrarDialogoProducto(sel);
        });
        vista.getBtnBajaLogicaProducto().setOnAction(e -> {
            Producto sel = vista.getTblCatalogoProductos().getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Catálogo", "Selección Requerida", "Seleccione un producto para dar de baja.", AlertType.WARNING);
                return;
            }
            if (confirmarAccion("Baja Lógica", "¿Confirma la baja lógica de '" + sel.getNombre() + "'?")) {
                try {
                    servicioProductos.darBajaLogica(sel);
                    vista.getTblCatalogoProductos().refresh();
                    inventarioSucio = true;
                    actualizarAlertaStock();
                    vista.getLblMensajeEstado().setText("Producto '" + sel.getCodigo() + "' desactivado lógicamente.");
                } catch (IllegalStateException ex) {
                    mostrarAlerta("Error de Persistencia", "No se pudo dar de baja", ex.getMessage(), AlertType.ERROR);
                }
            }
        });
        vista.getBtnAdministrarCategorias().setOnAction(e -> mostrarDialogoCategorias());
        vista.getBtnAdministrarImagenes().setOnAction(e -> asignarImagenAProductoSeleccionado());
    }

    private void recargarCombosCategorias() {
        List<String> opciones = new ArrayList<>();
        opciones.add("Todas las categorías");
        opciones.addAll(servicioProductos.obtenerNombresCategorias());

        actualizarComboManteniendoSeleccion(vista.getCmbFiltroCategoria(), opciones);
        cargarSubcategoriasEnCombo(vista.getCmbFiltroSubcategoria(), vista.getCmbFiltroCategoria().getValue());

        if (vista.getCmbCategoriaReporte() != null) {
            actualizarComboManteniendoSeleccion(vista.getCmbCategoriaReporte(), opciones);
            cargarSubcategoriasEnCombo(vista.getCmbSubcategoriaReporte(), vista.getCmbCategoriaReporte().getValue());
        }
    }

    private void actualizarComboManteniendoSeleccion(ComboBox<String> combo, List<String> opciones) {
        String previa = combo.getValue();
        combo.setItems(FXCollections.observableArrayList(opciones));
        if (previa != null && opciones.contains(previa)) {
            combo.setValue(previa);
        } else {
            combo.getSelectionModel().selectFirst();
        }
    }

    private void cargarSubcategoriasEnCombo(ComboBox<String> combo, String categoria) {
        if (combo == null) return;
        List<String> opciones = new ArrayList<>();
        opciones.add("Todas");
        opciones.addAll(servicioProductos.obtenerSubcategorias(categoria));
        combo.setItems(FXCollections.observableArrayList(opciones));
        combo.getSelectionModel().selectFirst();
    }

    private void mostrarDialogoCategorias() {
        Dialog<ButtonType> dialogo = new Dialog<>();
        dialogo.setTitle("Administrar Categorías y Subcategorías");
        dialogo.setHeaderText("Gestión real del catálogo de Papelería (persistente en Access)");

        ListView<Categoria> listaCategorias = new ListView<>();
        listaCategorias.setPrefSize(250, 290);
        Label lblDescripcion = new Label("Descripción: —");
        lblDescripcion.setWrapText(true);
        lblDescripcion.setMaxWidth(250);

        Button btnCatNueva = new Button("Nueva");
        Button btnCatRenombrar = new Button("Renombrar");
        Button btnCatEliminar = new Button("Eliminar");
        VBox panelCats = new VBox(8, new Label("Categorías:"), listaCategorias, lblDescripcion,
            new HBox(8, btnCatNueva, btnCatRenombrar, btnCatEliminar));
        HBox.setHgrow(panelCats, Priority.ALWAYS);

        ListView<Subcategoria> listaSubcategorias = new ListView<>();
        listaSubcategorias.setPrefSize(250, 290);
        Label lblPadreSub = new Label("Subcategorías de: —");
        lblPadreSub.setMaxWidth(250);

        Button btnSubNueva = new Button("Nueva");
        Button btnSubRenombrar = new Button("Renombrar");
        Button btnSubEliminar = new Button("Eliminar");
        VBox panelSubs = new VBox(8, lblPadreSub, listaSubcategorias,
            new HBox(8, btnSubNueva, btnSubRenombrar, btnSubEliminar));
        HBox.setHgrow(panelSubs, Priority.ALWAYS);

        Runnable refrescarSubcats = () -> {
            Categoria sel = listaCategorias.getSelectionModel().getSelectedItem();
            if (sel == null) {
                lblDescripcion.setText("Descripción: —");
                lblPadreSub.setText("Subcategorías: (seleccione categoría)");
                listaSubcategorias.getItems().clear();
            } else {
                String desc = sel.getDescripcion();
                lblDescripcion.setText("Descripción: " + (desc != null && !desc.isEmpty() ? desc : "—"));
                lblPadreSub.setText("Subcategorías de: " + sel.getNombre());
                listaSubcategorias.setItems(FXCollections.observableArrayList(
                    servicioProductos.obtenerSubcategoriasPorCategoria(sel.getId())
                ));
                if (!listaSubcategorias.getItems().isEmpty()) listaSubcategorias.getSelectionModel().selectFirst();
            }
        };

        Runnable refrescarCats = () -> {
            Categoria previa = listaCategorias.getSelectionModel().getSelectedItem();
            int idPrevio = previa != null ? previa.getId() : -1;
            List<Categoria> todas = servicioProductos.obtenerCategorias();
            listaCategorias.setItems(FXCollections.observableArrayList(todas));
            if (!todas.isEmpty()) {
                Categoria coincidencia = todas.stream().filter(c -> c.getId() == idPrevio).findFirst().orElse(todas.get(0));
                listaCategorias.getSelectionModel().select(coincidencia);
            }
            refrescarSubcats.run();
        };

        listaCategorias.getSelectionModel().selectedItemProperty().addListener((obs, ant, nue) -> refrescarSubcats.run());
        refrescarCats.run();

        btnCatNueva.setOnAction(ev -> pedirTexto("Nueva Categoría", "Registrar categoría de papelería", "Nombre:", "")
            .ifPresent(nombre -> {
                String desc = pedirTexto("Nueva Categoría", "Descripción de '" + nombre.trim() + "'",
                    "Descripción:", "Categoría de " + nombre.trim()).orElse("Categoría de " + nombre.trim());
                try {
                    servicioProductos.crearCategoria(nombre, desc);
                    refrescarCats.run();
                } catch (IllegalArgumentException ex) {
                    mostrarAlerta("Categorías", "No se pudo crear", ex.getMessage(), AlertType.WARNING);
                }
            }));

        btnCatRenombrar.setOnAction(ev -> {
            Categoria sel = listaCategorias.getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Categorías", "Selección Requerida", "Seleccione una categoría.", AlertType.WARNING);
                return;
            }
            pedirTexto("Renombrar Categoría", "Editar categoría: " + sel.getNombre(), "Nuevo nombre:", sel.getNombre())
                .ifPresent(nombre -> {
                    String desc = pedirTexto("Descripción de Categoría", "Actualizar descripción de '" + nombre.trim() + "'",
                        "Descripción:", sel.getDescripcion()).orElse(sel.getDescripcion());
                    try {
                        servicioProductos.editarCategoria(sel.getId(), nombre, desc);
                        inventarioSucio = true;
                        refrescarCats.run();
                    } catch (IllegalArgumentException ex) {
                        mostrarAlerta("Categorías", "No se pudo actualizar", ex.getMessage(), AlertType.WARNING);
                    }
                });
        });

        btnCatEliminar.setOnAction(ev -> {
            Categoria sel = listaCategorias.getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Categorías", "Selección Requerida", "Seleccione una categoría para eliminar.", AlertType.WARNING);
                return;
            }
            if (confirmarAccion("Eliminar Categoría", "¿Eliminar la categoría '" + sel.getNombre() + "' y sus subcategorías?")) {
                try {
                    servicioProductos.eliminarCategoria(sel.getId());
                    refrescarCats.run();
                } catch (IllegalArgumentException ex) {
                    mostrarAlerta("Categorías", "No se puede eliminar", ex.getMessage(), AlertType.WARNING);
                }
            }
        });

        btnSubNueva.setOnAction(ev -> {
            Categoria catSel = listaCategorias.getSelectionModel().getSelectedItem();
            if (catSel == null) {
                mostrarAlerta("Subcategorías", "Selección Requerida", "Seleccione primero una categoría.", AlertType.WARNING);
                return;
            }
            pedirTexto("Nueva Subcategoría", "Agregar subcategoría a: " + catSel.getNombre(), "Nombre:", "")
                .ifPresent(nombre -> {
                    try {
                        servicioProductos.crearSubcategoria(catSel.getId(), nombre);
                        refrescarSubcats.run();
                    } catch (IllegalArgumentException ex) {
                        mostrarAlerta("Subcategorías", "No se pudo crear", ex.getMessage(), AlertType.WARNING);
                    }
                });
        });

        btnSubRenombrar.setOnAction(ev -> {
            Subcategoria subSel = listaSubcategorias.getSelectionModel().getSelectedItem();
            if (subSel == null) {
                mostrarAlerta("Subcategorías", "Selección Requerida", "Seleccione una subcategoría para renombrar.", AlertType.WARNING);
                return;
            }
            pedirTexto("Renombrar Subcategoría", "Editar subcategoría: " + subSel.getNombre(), "Nuevo nombre:", subSel.getNombre())
                .ifPresent(nombre -> {
                    try {
                        servicioProductos.editarSubcategoria(subSel.getId(), nombre);
                        refrescarSubcats.run();
                    } catch (IllegalArgumentException ex) {
                        mostrarAlerta("Subcategorías", "No se pudo renombrar", ex.getMessage(), AlertType.WARNING);
                    }
                });
        });

        btnSubEliminar.setOnAction(ev -> {
            Subcategoria subSel = listaSubcategorias.getSelectionModel().getSelectedItem();
            if (subSel == null) {
                mostrarAlerta("Subcategorías", "Selección Requerida", "Seleccione una subcategoría para eliminar.", AlertType.WARNING);
                return;
            }
            if (confirmarAccion("Eliminar Subcategoría", "¿Eliminar la subcategoría '" + subSel.getNombre() + "'?")) {
                servicioProductos.eliminarSubcategoria(subSel.getId());
                refrescarSubcats.run();
            }
        });

        HBox contenedor = new HBox(16, panelCats, panelSubs);
        contenedor.setPadding(new Insets(12));
        dialogo.getDialogPane().setContent(contenedor);
        dialogo.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialogo.showAndWait();

        recargarCombosCategorias();
        aplicarFiltroCatalogo(false);
        vista.getTblCatalogoProductos().refresh();
        vista.getLblMensajeEstado().setText("Catálogo de categorías y subcategorías actualizado.");
    }

    private void asignarImagenAProductoSeleccionado() {
        Producto sel = vista.getTblCatalogoProductos().getSelectionModel().getSelectedItem();
        if (sel == null) {
            mostrarAlerta("Gestor de Imágenes", "Selección Requerida",
                "Seleccione un producto del catálogo para asignarle una imagen.", AlertType.WARNING);
            return;
        }
        FileChooser selector = new FileChooser();
        selector.setTitle("Seleccionar imagen para " + sel.getNombre());
        selector.getExtensionFilters().add(
            new FileChooser.ExtensionFilter("Imágenes (*.png, *.jpg, *.jpeg)", "*.png", "*.jpg", "*.jpeg")
        );
        File archivoElegido = selector.showOpenDialog(vista.getBtnAdministrarImagenes().getScene().getWindow());
        if (archivoElegido == null) return;

        try {
            String nombreGuardado = servicioProductos.asignarImagenProducto(sel, archivoElegido);
            cacheImagenes.remove(nombreGuardado);
            vista.getTblCatalogoProductos().refresh();
            vista.getTblCatalogoProductos().getSelectionModel().select(sel);
            actualizarVistaPreviaProducto(sel);
            vista.getLblMensajeEstado().setText("Imagen '" + nombreGuardado + "' optimizada y asignada a " + sel.getCodigo() + ".");
        } catch (IllegalArgumentException | IllegalStateException | IOException ex) {
            mostrarAlerta("Error de Imagen", "No se pudo asignar la imagen", ex.getMessage(), AlertType.ERROR);
        }
    }

    private void mostrarDialogoProducto(Producto existente) {
        Dialog<ButtonType> dialogo = new Dialog<>();
        dialogo.setTitle(existente == null ? "Registrar Nuevo Producto" : "Modificar Producto");
        dialogo.setHeaderText(existente == null ? "Datos del nuevo artículo" : "Actualizar: " + existente.getNombre());

        GridPane formulario = new GridPane();
        formulario.setHgap(10);
        formulario.setVgap(10);
        formulario.setPadding(new Insets(20, 60, 10, 10));

        TextField txtCodigo = new TextField();
        txtCodigo.setPromptText("Ej. PAP-0021");
        TextField txtNombre = new TextField();
        txtNombre.setPromptText("Descripción completa");

        List<String> categoriasDisponibles = servicioProductos.obtenerNombresCategorias();
        ComboBox<String> cmbCategoria = new ComboBox<>(FXCollections.observableArrayList(categoriasDisponibles));
        cmbCategoria.setPrefWidth(240);

        ComboBox<String> cmbSubcategoria = new ComboBox<>();
        cmbSubcategoria.setEditable(true);
        cmbSubcategoria.setPrefWidth(240);

        Runnable actualizarSubcats = () -> {
            List<String> subcategorias = servicioProductos.obtenerSubcategorias(cmbCategoria.getValue());
            cmbSubcategoria.setItems(FXCollections.observableArrayList(subcategorias));
            String inicial = subcategorias.isEmpty() ? "General" : subcategorias.get(0);
            cmbSubcategoria.setValue(inicial);
            cmbSubcategoria.getEditor().setText(inicial);
        };
        cmbCategoria.valueProperty().addListener((obs, ant, nue) -> actualizarSubcats.run());

        TextField txtPrecio = new TextField("0.00");
        TextField txtStock = new TextField("10");
        TextField txtStockMinimo = new TextField("5");

        String imagenInicial = (existente != null && existente.getImagen() != null && !existente.getImagen().trim().isEmpty())
            ? existente.getImagen().trim() : "default.png";
        TextField txtImagen = new TextField(imagenInicial);
        txtImagen.setEditable(false);
        File[] archivoImagenElegido = { null };
        Button btnElegirImg = new Button("Seleccionar imagen...");
        btnElegirImg.setOnAction(ev -> {
            FileChooser selector = new FileChooser();
            selector.setTitle("Seleccionar imagen del producto");
            selector.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Imágenes (*.png, *.jpg, *.jpeg)", "*.png", "*.jpg", "*.jpeg")
            );
            File elegido = selector.showOpenDialog(btnElegirImg.getScene().getWindow());
            if (elegido != null) {
                archivoImagenElegido[0] = elegido;
                txtImagen.setText(elegido.getName());
            }
        });
        HBox filaImagen = new HBox(8, txtImagen, btnElegirImg);
        HBox.setHgrow(txtImagen, Priority.ALWAYS);

        ComboBox<String> cmbEstado = new ComboBox<>(FXCollections.observableArrayList("Activo", "Inactivo"));
        cmbEstado.setPrefWidth(240);

        if (existente == null) {
            if (!categoriasDisponibles.isEmpty()) cmbCategoria.getSelectionModel().selectFirst();
            actualizarSubcats.run();
        } else {
            txtCodigo.setText(existente.getCodigo());
            txtCodigo.setEditable(false);
            txtNombre.setText(existente.getNombre());
            if (existente.getCategoria() != null && !categoriasDisponibles.contains(existente.getCategoria())) {
                cmbCategoria.getItems().add(existente.getCategoria());
            }
            cmbCategoria.setValue(existente.getCategoria());
            actualizarSubcats.run();
            if (existente.getSubcategoria() != null && !existente.getSubcategoria().trim().isEmpty()) {
                cmbSubcategoria.setValue(existente.getSubcategoria());
                cmbSubcategoria.getEditor().setText(existente.getSubcategoria());
            }
            txtPrecio.setText(String.valueOf(existente.getPrecio()));
            txtStock.setText(String.valueOf(existente.getStock()));
            txtStockMinimo.setText(String.valueOf(existente.getStockMinimo()));
            cmbEstado.setValue("Inactivo".equalsIgnoreCase(existente.getEstado()) ? "Inactivo" : "Activo");
        }

        formulario.add(new Label("Código:"), 0, 0); formulario.add(txtCodigo, 1, 0);
        formulario.add(new Label("Nombre:"), 0, 1); formulario.add(txtNombre, 1, 1);
        formulario.add(new Label("Categoría:"), 0, 2); formulario.add(cmbCategoria, 1, 2);
        formulario.add(new Label("Subcategoría:"), 0, 3); formulario.add(cmbSubcategoria, 1, 3);
        formulario.add(new Label("Precio ($):"), 0, 4); formulario.add(txtPrecio, 1, 4);
        formulario.add(new Label("Stock Inicial:"), 0, 5); formulario.add(txtStock, 1, 5);
        formulario.add(new Label("Stock Mínimo:"), 0, 6); formulario.add(txtStockMinimo, 1, 6);
        formulario.add(new Label("Imagen:"), 0, 7); formulario.add(filaImagen, 1, 7);
        if (existente != null) {
            formulario.add(new Label("Estado:"), 0, 8); formulario.add(cmbEstado, 1, 8);
        }

        dialogo.getDialogPane().setContent(formulario);
        dialogo.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        Optional<ButtonType> resultado = dialogo.showAndWait();
        if (resultado.isPresent() && resultado.get() == ButtonType.OK) {
            try {
                double precio = Double.parseDouble(txtPrecio.getText().trim());
                int stock = Integer.parseInt(txtStock.getText().trim());
                int stockMinimo = Integer.parseInt(txtStockMinimo.getText().trim());
                String textoSubcat = cmbSubcategoria.getEditor().getText();
                String subcategoria = (textoSubcat != null && !textoSubcat.trim().isEmpty())
                    ? textoSubcat.trim() : cmbSubcategoria.getValue();

                if (existente == null) {
                    servicioProductos.registrarProducto(txtCodigo.getText(), txtNombre.getText(),
                        cmbCategoria.getValue(), subcategoria, precio, stock, stockMinimo, "default.png");
                    Producto creado = servicioProductos.buscarPorCodigo(txtCodigo.getText());
                    if (creado != null && archivoImagenElegido[0] != null) {
                        String guardada = servicioProductos.asignarImagenProducto(creado, archivoImagenElegido[0]);
                        cacheImagenes.remove(guardada);
                    }
                    aplicarFiltroCatalogo(false);
                    if (creado != null) {
                        vista.getTblCatalogoProductos().getSelectionModel().select(creado);
                        actualizarVistaPreviaProducto(creado);
                    }
                    vista.getLblMensajeEstado().setText("Nuevo producto registrado con éxito.");
                } else {
                    servicioProductos.modificarProducto(existente, txtNombre.getText(), cmbCategoria.getValue(),
                        subcategoria, precio, stock, stockMinimo, cmbEstado.getValue(), existente.getImagen());
                    if (archivoImagenElegido[0] != null) {
                        String guardada = servicioProductos.asignarImagenProducto(existente, archivoImagenElegido[0]);
                        cacheImagenes.remove(guardada);
                    }
                    aplicarFiltroCatalogo(false);
                    vista.getTblCatalogoProductos().refresh();
                    vista.getTblCatalogoProductos().getSelectionModel().select(existente);
                    actualizarVistaPreviaProducto(existente);
                    vista.getLblMensajeEstado().setText("Producto '" + existente.getCodigo() + "' modificado.");
                }
                inventarioSucio = true;
                actualizarContadorCatalogo();
                actualizarAlertaStock();
            } catch (NumberFormatException ex) {
                mostrarAlerta("Error de Formato", "Valores numéricos incorrectos", "Revise que precio y stock sean números válidos.", AlertType.ERROR);
            } catch (IllegalArgumentException | IllegalStateException | IOException ex) {
                mostrarAlerta("Validación", "Error al guardar", ex.getMessage(), AlertType.WARNING);
            }
        }
    }

    // ==================== INVENTARIO ====================

    private void configurarEventosInventario() {
        vista.getCmbFiltroInventario().setOnAction(e -> {
            if (actualizandoFiltroInventario) return;
            actualizandoFiltroInventario = true;
            try {
                String criterio = vista.getCmbFiltroInventario().getValue();
                vista.getChkSoloBajoStock().setSelected(ServicioInventario.FILTRO_CRITICO.equalsIgnoreCase(criterio));
                servicioInventario.recargarInventario(criterio);
                inventarioSucio = false;
                vista.getLblMensajeEstado().setText(
                    "Filtro de inventario: " + criterio + " (" + servicioInventario.getListaInventario().size() + " productos).");
            } finally {
                actualizandoFiltroInventario = false;
            }
        });

        vista.getChkSoloBajoStock().setOnAction(e -> {
            if (actualizandoFiltroInventario) return;
            actualizandoFiltroInventario = true;
            try {
                boolean bajo = vista.getChkSoloBajoStock().isSelected();
                String criterio = bajo ? ServicioInventario.FILTRO_CRITICO : ServicioInventario.FILTRO_TODAS;
                vista.getCmbFiltroInventario().setValue(criterio);
                servicioInventario.recargarInventario(criterio);
                inventarioSucio = false;
                vista.getLblMensajeEstado().setText(bajo ? "Filtrando productos bajo stock mínimo." : "Mostrando todo el inventario.");
            } finally {
                actualizandoFiltroInventario = false;
            }
        });

        vista.getBtnRefrescarInventario().setOnAction(e -> {
            servicioInventario.recargarInventario(vista.getCmbFiltroInventario().getValue());
            inventarioSucio = false;
            actualizarAlertaStock();
            vista.getLblMensajeEstado().setText("Existencias sincronizadas.");
        });

        vista.getBtnEntradaStock().setOnAction(e -> {
            MovimientoInventario sel = vista.getTblInventario().getSelectionModel().getSelectedItem();
            mostrarDialogoMovimientoInventario("Entrada", sel, "Compra a proveedor", "10");
        });
        vista.getBtnSalidaStock().setOnAction(e -> {
            MovimientoInventario sel = vista.getTblInventario().getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Inventario", "Selección Requerida", "Seleccione un producto para registrar salida.", AlertType.WARNING);
                return;
            }
            mostrarDialogoMovimientoInventario("Salida", sel, "Merma / daño", "1");
        });
        vista.getBtnAjusteStock().setOnAction(e -> {
            MovimientoInventario sel = vista.getTblInventario().getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Inventario", "Selección Requerida", "Seleccione un producto para ajustar conteo.", AlertType.WARNING);
                return;
            }
            mostrarDialogoMovimientoInventario("Ajuste", sel, "Auditoría de inventario", String.valueOf(sel.getExistencias()));
        });
        vista.getBtnGenerarReporteStock().setOnAction(e -> {
            seleccionarPestana(vista.getTabReportes());
            vista.getCmbTipoReporte().getSelectionModel().select(ReporteJasper.Tipo.INVENTARIO_GENERAL.getTitulo());
            vista.getBtnVistaPreviaReporte().fire();
        });
    }

    private void mostrarDialogoMovimientoInventario(String tipo, MovimientoInventario sel,
                                                    String motivoSugerido, String cantidadInicial) {
        Dialog<ButtonType> dialogo = new Dialog<>();
        dialogo.setTitle(tipo + " de Inventario");
        dialogo.setHeaderText(sel != null
            ? tipo + " para: " + sel.getProducto() + " (Stock actual: " + sel.getExistencias() + ")"
            : "Registrar " + tipo.toLowerCase() + " de mercancía");

        GridPane formulario = new GridPane();
        formulario.setHgap(10);
        formulario.setVgap(10);
        formulario.setPadding(new Insets(16, 40, 10, 10));

        TextField txtCodigo = new TextField(sel != null ? sel.getCodigo() : "");
        txtCodigo.setPromptText("Ej. PAP-0001");
        if (sel != null && !"Entrada".equalsIgnoreCase(tipo)) txtCodigo.setEditable(false);

        TextField txtCantidadMov = new TextField(cantidadInicial);
        TextField txtMotivo = new TextField(motivoSugerido);
        txtMotivo.setPrefWidth(250);

        formulario.add(new Label("Código:"), 0, 0); formulario.add(txtCodigo, 1, 0);
        formulario.add(new Label("Ajuste".equalsIgnoreCase(tipo) ? "Existencias físicas:" : "Cantidad:"), 0, 1);
        formulario.add(txtCantidadMov, 1, 1);
        formulario.add(new Label("Motivo:"), 0, 2); formulario.add(txtMotivo, 1, 2);

        dialogo.getDialogPane().setContent(formulario);
        dialogo.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        Optional<ButtonType> resultado = dialogo.showAndWait();
        if (resultado.isPresent() && resultado.get() == ButtonType.OK) {
            try {
                String codigo = txtCodigo.getText().trim();
                int valor = Integer.parseInt(txtCantidadMov.getText().trim());
                String motivo = txtMotivo.getText().trim();

                if ("Entrada".equalsIgnoreCase(tipo)) {
                    servicioInventario.registrarEntrada(codigo, valor, motivo);
                    vista.getLblMensajeEstado().setText("Entrada de " + valor + " unidades registrada para " + codigo + ".");
                } else if ("Salida".equalsIgnoreCase(tipo)) {
                    servicioInventario.registrarSalida(codigo, valor, motivo);
                    vista.getLblMensajeEstado().setText("Salida de " + valor + " unidades registrada para " + codigo + ".");
                } else {
                    servicioInventario.registrarAjuste(codigo, valor, motivo);
                    vista.getLblMensajeEstado().setText("Ajuste físico actualizado a " + valor + " piezas para " + codigo + ".");
                }
                inventarioSucio = false;
                actualizarAlertaStock();
            } catch (NumberFormatException ex) {
                mostrarAlerta("Error de Formato", "Cantidad inválida", "Ingrese un número entero válido.", AlertType.ERROR);
            } catch (Exception ex) {
                mostrarAlerta("Error", "No se pudo procesar el movimiento", ex.getMessage(), AlertType.ERROR);
            }
        }
    }

    // ==================== DEVOLUCIONES ====================

    private void configurarEventosDevoluciones() {
        vista.getTxtFolioDevolucion().setOnAction(e -> vista.getBtnBuscarTicketDevolucion().fire());

        vista.getBtnBuscarTicketDevolucion().setOnAction(e -> {
            String folio = vista.getTxtFolioDevolucion().getText().trim();
            if (folio.isEmpty()) {
                mostrarAlerta("Devoluciones", "Folio Requerido", "Ingrese el número de ticket (Ej. TKT-1001).", AlertType.WARNING);
                return;
            }
            Venta venta = servicioDevoluciones.buscarVenta(folio);
            if (venta == null) {
                vista.getLblInfoTicketDevolucion().setText("Ticket #" + folio + " no localizado.");
                mostrarAlerta("No encontrado", "Venta Inexistente", "No existe venta registrada con el folio: " + folio, AlertType.WARNING);
            } else if (servicioDevoluciones.ventaYaDevueltaCompletamente()) {
                vista.getLblInfoTicketDevolucion().setText("Ticket #" + venta.getFolio() + " | YA DEVUELTO COMPLETAMENTE");
                vista.getLblMensajeEstado().setText("El ticket #" + venta.getFolio() + " ya no tiene unidades disponibles para devolver.");
                mostrarAlerta("Devolución Completada", "Sin unidades disponibles",
                    "Todos los artículos del ticket " + venta.getFolio() + " ya fueron devueltos previamente.", AlertType.INFORMATION);
            } else {
                vista.getLblInfoTicketDevolucion().setText("Ticket #" + venta.getFolio()
                    + " | Fecha: " + venta.getFechaHora().format(FORMATO_FECHA_CORTA)
                    + " | Total: " + formatearMoneda(venta.getTotal()));
                vista.getLblMensajeEstado().setText("Venta #" + venta.getFolio() + " cargada. Doble clic en un producto para indicar cantidad.");
            }
        });

        vista.getTblDevoluciones().setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                ItemDevolucion sel = vista.getTblDevoluciones().getSelectionModel().getSelectedItem();
                if (sel == null) return;
                int disponible = sel.getCantDisponible();
                if (disponible <= 0) {
                    mostrarAlerta("Devoluciones", "Artículo ya devuelto",
                        "Todas las unidades compradas de '" + sel.getDescripcion() + "' ya fueron devueltas.", AlertType.INFORMATION);
                    return;
                }
                pedirTexto("Cantidad a Devolver",
                    "Producto: " + sel.getDescripcion()
                        + "\nCompradas: " + sel.getCantComprada()
                        + " | Ya devueltas: " + sel.getCantYaDevuelta()
                        + " | Disponibles: " + disponible,
                    "Piezas a devolver (0 a " + disponible + "):",
                    String.valueOf(disponible)).ifPresent(textoCant -> {
                        try {
                            int cantidad = Integer.parseInt(textoCant.trim());
                            if (cantidad < 0 || cantidad > disponible) {
                                mostrarAlerta("Cantidad Inválida", "Rango excedido", "Debe ser entre 0 y " + disponible, AlertType.WARNING);
                                return;
                            }
                            sel.setCantDevolver(cantidad);
                            vista.getTblDevoluciones().refresh();
                            vista.getLblMensajeEstado().setText("Reembolso acumulado (con IVA/desc.): "
                                + formatearMoneda(servicioDevoluciones.calcularTotalReembolso()));
                        } catch (NumberFormatException ex) {
                            mostrarAlerta("Error", "Número Inválido", "Ingrese un número entero.", AlertType.ERROR);
                        }
                    });
            }
        });

        vista.getBtnProcesarDevolucion().setOnAction(e -> {
            String folioVenta = vista.getTxtFolioDevolucion().getText().trim();
            String motivo = vista.getCmbMotivoDevolucion().getValue();
            boolean reintegrar = vista.getChkReintegrarStock().isSelected();

            try {
                Devolucion devolucion = servicioDevoluciones.procesarDevolucion(folioVenta, motivo, reintegrar);
                inventarioSucio = true;
                actualizarAlertaStock();

                mostrarDialogoDocumentoTexto("Devolución Exitosa", devolucion.generarResumen(),
                    servicioDevoluciones.generarTextoComprobante(devolucion),
                    "Comprobante_" + devolucion.getFolioDevolucion() + ".txt");

                vista.getTxtFolioDevolucion().clear();
                vista.getLblInfoTicketDevolucion().setText("Ticket no consultado");
                vista.getLblMensajeEstado().setText("Devolución " + devolucion.getFolioDevolucion() + " procesada.");
            } catch (IllegalArgumentException ex) {
                mostrarAlerta("Atención", "No se puede procesar", ex.getMessage(), AlertType.WARNING);
            } catch (IllegalStateException ex) {
                mostrarAlerta("Error de Persistencia", "Transacción revertida", ex.getMessage(), AlertType.ERROR);
            }
        });
    }

    // ==================== REPORTES (JASPERREPORTS POO + CACHE DE PAGINAS) ====================

    private void configurarEventosReportes() {
        vista.getCmbCategoriaReporte().setOnAction(e ->
            cargarSubcategoriasEnCombo(vista.getCmbSubcategoriaReporte(), vista.getCmbCategoriaReporte().getValue())
        );
        vista.getBtnVistaPreviaReporte().setOnAction(e -> ejecutarTareaReporte(construirReporteSeleccionado(), null));
        vista.getBtnExportarPDF().setOnAction(e -> solicitarYExportarPdf());

        vista.getBtnPaginaAnterior().setOnAction(e -> {
            if (ultimoJasperPrint != null && paginaActualReporte > 0) {
                paginaActualReporte--;
                mostrarPaginaReporteActual();
            }
        });
        vista.getBtnPaginaSiguiente().setOnAction(e -> {
            if (ultimoJasperPrint != null && paginaActualReporte < ultimoJasperPrint.getPages().size() - 1) {
                paginaActualReporte++;
                mostrarPaginaReporteActual();
            }
        });
        vista.getBtnZoomMenos().setOnAction(e -> {
            if (ultimoJasperPrint != null && zoomReporte > 0.75f) {
                zoomReporte = Math.max(0.75f, zoomReporte - 0.2f);
                mostrarPaginaReporteActual();
            }
        });
        vista.getBtnZoomMas().setOnAction(e -> {
            if (ultimoJasperPrint != null && zoomReporte < 2.5f) {
                zoomReporte = Math.min(2.5f, zoomReporte + 0.2f);
                mostrarPaginaReporteActual();
            }
        });
    }

    private ReporteJasper construirReporteSeleccionado() {
        String tipoReporte = vista.getCmbTipoReporte().getValue();
        LocalDate fechaInicio = vista.getDpFechaInicio().getValue();
        LocalDate fechaFin = vista.getDpFechaFin().getValue();
        String categoria = vista.getCmbCategoriaReporte().getValue();
        String subcategoria = vista.getCmbSubcategoriaReporte() != null ? vista.getCmbSubcategoriaReporte().getValue() : "Todas";
        return ReporteJasper.crear(tipoReporte, fechaInicio, fechaFin, categoria, subcategoria);
    }

    private void solicitarYExportarPdf() {
        ReporteJasper reporte = construirReporteSeleccionado();
        FileChooser selector = new FileChooser();
        selector.setTitle("Exportar Reporte a PDF");
        selector.getExtensionFilters().add(new FileChooser.ExtensionFilter("Documento PDF (*.pdf)", "*.pdf"));
        selector.setInitialFileName(reporte.sugerirNombrePdf());

        File destino = selector.showSaveDialog(vista.getBtnExportarPDF().getScene().getWindow());
        if (destino == null) return;
        if (!destino.getName().toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            destino = new File(destino.getParentFile(), destino.getName() + ".pdf");
        }
        ejecutarTareaReporte(reporte, destino);
    }

    // Tarea unificada para vista previa y exportacion PDF
    private void ejecutarTareaReporte(ReporteJasper reporte, File archivoPdfDestino) {
        boolean exportarPdf = (archivoPdfDestino != null);
        vista.getBtnVistaPreviaReporte().setDisable(true);
        vista.getBtnExportarPDF().setDisable(true);
        vista.getLblEstadoReporte().setText(exportarPdf
            ? "Exportando PDF con JasperReports..."
            : "Compilando y generando reporte con JasperReports...");

        Task<JasperPrint> tarea = new Task<>() {
            @Override
            protected JasperPrint call() throws Exception {
                IReporte reporteInterfaz = reporte;
                JasperPrint impresion = reporteInterfaz.generar(repositorio.obtenerConexionJDBC());
                if (exportarPdf) {
                    reporteInterfaz.exportarPdf(impresion, archivoPdfDestino);
                }
                return impresion;
            }
        };

        tarea.setOnSucceeded(ev -> {
            ultimoJasperPrint = tarea.getValue();
            cachePaginasReporte.clear();
            if (exportarPdf) ultimoPdfExportado = archivoPdfDestino;
            paginaActualReporte = 0;
            mostrarPaginaReporteActual();
            vista.getTxtDetallesReporte().setText(reporte.construirResumenDetalles(ultimoJasperPrint, ultimoPdfExportado));

            if (exportarPdf) {
                vista.getLblEstadoReporte().setText("PDF exportado: " + archivoPdfDestino.getName());
                mostrarAlerta("Exportación Exitosa", "Reporte PDF generado con JasperReports",
                    "Archivo guardado en:\n" + archivoPdfDestino.getAbsolutePath(), AlertType.INFORMATION);
            } else {
                int paginas = (ultimoJasperPrint != null && ultimoJasperPrint.getPages() != null)
                    ? ultimoJasperPrint.getPages().size() : 0;
                vista.getLblEstadoReporte().setText("Vista previa lista (" + paginas + " pág.): " + reporte.getNombre());
            }
            vista.getBtnVistaPreviaReporte().setDisable(false);
            vista.getBtnExportarPDF().setDisable(false);
        });

        tarea.setOnFailed(ev -> {
            Throwable error = tarea.getException();
            String msg = error != null ? error.getMessage() : "Error desconocido en JasperReports.";
            vista.getLblEstadoReporte().setText(exportarPdf ? "Error al exportar PDF." : "Error al generar reporte.");
            vista.getTxtDetallesReporte().setText("Error en JasperReports:\n" + msg);
            mostrarAlerta(exportarPdf ? "Error de Exportación" : "Error de Reporte",
                exportarPdf ? "No se pudo exportar el PDF" : "No se pudo compilar o llenar el reporte",
                msg, AlertType.ERROR);
            vista.getBtnVistaPreviaReporte().setDisable(false);
            vista.getBtnExportarPDF().setDisable(false);
        });

        Thread hilo = new Thread(tarea, exportarPdf ? "jasper-export-pdf" : "jasper-preview");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void mostrarPaginaReporteActual() {
        if (ultimoJasperPrint == null || ultimoJasperPrint.getPages() == null || ultimoJasperPrint.getPages().isEmpty()) {
            vista.getImgVistaPreviaReporte().setImage(null);
            vista.getLblPaginacionReporte().setText("Página 0 de 0");
            vista.getBtnPaginaAnterior().setDisable(true);
            vista.getBtnPaginaSiguiente().setDisable(true);
            vista.getBtnZoomMenos().setDisable(true);
            vista.getBtnZoomMas().setDisable(true);
            return;
        }
        int totalPaginas = ultimoJasperPrint.getPages().size();
        paginaActualReporte = Math.max(0, Math.min(paginaActualReporte, totalPaginas - 1));

        String claveCache = paginaActualReporte + "@" + Math.round(zoomReporte * 100);
        Image imgPagina = cachePaginasReporte.get(claveCache);
        if (imgPagina == null) {
            try {
                imgPagina = ReporteBase.renderizarPaginaJavaFX(ultimoJasperPrint, paginaActualReporte, zoomReporte);
                if (imgPagina != null) cachePaginasReporte.put(claveCache, imgPagina);
            } catch (Exception ex) {
                mostrarAlerta("Vista Previa", "Error al renderizar página", ex.getMessage(), AlertType.ERROR);
            }
        }
        vista.getImgVistaPreviaReporte().setImage(imgPagina);
        vista.getLblPaginacionReporte().setText("Página " + (paginaActualReporte + 1) + " de " + totalPaginas);
        vista.getBtnPaginaAnterior().setDisable(paginaActualReporte <= 0);
        vista.getBtnPaginaSiguiente().setDisable(paginaActualReporte >= totalPaginas - 1);
        vista.getBtnZoomMenos().setDisable(false);
        vista.getBtnZoomMas().setDisable(false);
    }

    // ==================== AUXILIARES ====================

    private void seleccionarPestana(Tab pestana) {
        vista.getTabPanePrincipal().getSelectionModel().select(pestana);
    }

    private int leerCantidadSolicitada() {
        String texto = vista.getTxtCantidad().getText().trim();
        if (texto.isEmpty()) return 1;
        try {
            return Math.max(1, Integer.parseInt(texto));
        } catch (NumberFormatException ex) {
            return 1;
        }
    }

    private void agregarServicioRapido(String codigo, String nombre, double precio) {
        int cantidad = leerCantidadSolicitada();
        String msg = servicioVentas.agregarServicioRapido(codigo, nombre, precio, cantidad);
        vista.getTxtCantidad().setText("1");
        vista.getTblProductos().refresh();
        recalcularTotalesVenta();
        vista.getLblMensajeEstado().setText(msg);
        vista.getTxtCodigoBarras().requestFocus();
    }

    private void recalcularTotalesVenta() {
        vista.getLblNumArticulos().setText(String.valueOf(servicioVentas.calcularTotalArticulos()));
        vista.getLblSubtotal().setText(formatearMoneda(servicioVentas.calcularSubtotal()));
        vista.getLblDescuento().setText(formatearMoneda(servicioVentas.calcularDescuentos()));
        vista.getLblIva().setText(formatearMoneda(servicioVentas.calcularIVA()));
        vista.getLblTotal().setText(formatearMoneda(servicioVentas.calcularTotal()));
        calcularCambio();
    }

    private void calcularCambio() {
        try {
            String textoPago = vista.getTxtPagaCon().getText().trim();
            if (textoPago.isEmpty()) {
                vista.getLblCambio().setText(formatearMoneda(0.0));
                return;
            }
            double cambio = Math.max(0.0, Double.parseDouble(textoPago) - servicioVentas.calcularTotal());
            vista.getLblCambio().setText(formatearMoneda(cambio));
        } catch (NumberFormatException ex) {
            vista.getLblCambio().setText(formatearMoneda(0.0));
        }
    }

    private void actualizarAlertaStock() {
        int criticos = servicioInventario.obtenerCantidadProductosCriticos();
        vista.getLblAlertaStock().setText(criticos > 0 ? "[!] Alerta: " + criticos + " producto(s) con stock crítico" : "");
    }

    private void aplicarFiltroCatalogo(boolean actualizarMensaje) {
        String busqueda = vista.getTxtBuscarCatalogo().getText();
        String categoria = vista.getCmbFiltroCategoria().getValue();
        String subcategoria = vista.getCmbFiltroSubcategoria() != null ? vista.getCmbFiltroSubcategoria().getValue() : null;
        servicioProductos.filtrar(busqueda, categoria, subcategoria);
        actualizarContadorCatalogo();
        if (actualizarMensaje) {
            vista.getLblMensajeEstado().setText("Filtro aplicado: " + servicioProductos.getListaProductos().size() + " productos encontrados.");
        }
    }

    private void actualizarVistaPreviaProducto(Producto producto) {
        if (vista.getImgProductoPreview() == null) return;
        if (producto == null) {
            vista.getImgProductoPreview().setImage(null);
            vista.getLblPreviewSinImagen().setVisible(true);
            vista.getLblPreviewNombre().setText("Selecciona un artículo");
            vista.getLblPreviewCategoria().setText("Categoría · Subcategoría");
            vista.getLblPreviewCodigo().setText("Código: —");
            vista.getLblPreviewPrecio().setText(formatearMoneda(0.0));
            vista.getLblPreviewStock().setText("Existencias: —");
            vista.getLblPreviewImagenRuta().setText("Imagen: —");
            return;
        }
        vista.getLblPreviewNombre().setText(producto.getNombre());
        vista.getLblPreviewCategoria().setText(producto.getCategoria() + " · " + producto.getSubcategoria());
        vista.getLblPreviewCodigo().setText("Código: " + producto.getCodigo());
        vista.getLblPreviewPrecio().setText(formatearMoneda(producto.getPrecio()));
        vista.getLblPreviewStock().setText("Existencias: " + producto.getStock() + " (Mín: " + producto.getStockMinimo() + ")");
        String ruta = producto.getImagen();
        vista.getLblPreviewImagenRuta().setText("Imagen: " + (ruta != null && !ruta.isEmpty() ? ruta : "Sin asignar"));

        Image imagen = cargarImagenProducto(ruta);
        vista.getImgProductoPreview().setImage(imagen);
        vista.getLblPreviewSinImagen().setVisible(imagen == null);
    }

    // Carga con cache LRU y decodificacion asincrona en segundo plano (backgroundLoading = true)
    private Image cargarImagenProducto(String ruta) {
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

    private void actualizarContadorCatalogo() {
        vista.getLblTotalProductosRegistrados().setText(servicioProductos.getListaProductos().size() + " productos");
    }

    private void limpiarCamposVenta() {
        vista.getTxtCodigoBarras().clear();
        vista.getTxtCantidad().setText("1");
        vista.getTxtPagaCon().clear();
        vista.getLblCambio().setText(formatearMoneda(0.0));
        vista.getTxtCodigoBarras().requestFocus();
    }

    private Optional<String> pedirTexto(String titulo, String cabecera, String etiqueta, String valorInicial) {
        TextInputDialog dialogo = new TextInputDialog(valorInicial != null ? valorInicial : "");
        dialogo.setTitle(titulo);
        dialogo.setHeaderText(cabecera);
        dialogo.setContentText(etiqueta);
        return dialogo.showAndWait();
    }

    private boolean confirmarAccion(String titulo, String mensaje) {
        Alert confirmacion = new Alert(AlertType.CONFIRMATION, mensaje, ButtonType.YES, ButtonType.NO);
        confirmacion.setTitle(titulo);
        confirmacion.setHeaderText(null);
        Optional<ButtonType> respuesta = confirmacion.showAndWait();
        return respuesta.isPresent() && respuesta.get() == ButtonType.YES;
    }

    private void mostrarDialogoDocumentoTexto(String titulo, String cabecera, String contenido, String nombreArchivo) {
        Dialog<ButtonType> dialogo = new Dialog<>();
        dialogo.setTitle(titulo);
        dialogo.setHeaderText(cabecera);

        TextArea area = new TextArea(contenido);
        area.setEditable(false);
        area.setPrefColumnCount(48);
        area.setPrefRowCount(20);
        area.setStyle("-fx-font-family: 'Consolas', 'Courier New', monospace; -fx-font-size: 12px;");

        ButtonType tipoGuardar = new ButtonType("Guardar (.txt)", ButtonBar.ButtonData.LEFT);
        dialogo.getDialogPane().setContent(area);
        dialogo.getDialogPane().getButtonTypes().addAll(tipoGuardar, ButtonType.OK);

        Button botonGuardar = (Button) dialogo.getDialogPane().lookupButton(tipoGuardar);
        botonGuardar.addEventFilter(ActionEvent.ACTION, ev -> {
            ev.consume();
            FileChooser selector = new FileChooser();
            selector.setTitle("Guardar documento");
            selector.getExtensionFilters().add(new FileChooser.ExtensionFilter("Archivo de texto (*.txt)", "*.txt"));
            selector.setInitialFileName(nombreArchivo);
            File destino = selector.showSaveDialog(dialogo.getDialogPane().getScene().getWindow());
            if (destino != null) {
                try {
                    Files.writeString(destino.toPath(), contenido, StandardCharsets.UTF_8);
                    mostrarAlerta("Archivo Guardado", "Documento exportado", "Guardado en:\n" + destino.getAbsolutePath(), AlertType.INFORMATION);
                } catch (IOException ex) {
                    mostrarAlerta("Error", "No se pudo guardar el archivo", ex.getMessage(), AlertType.ERROR);
                }
            }
        });
        dialogo.showAndWait();
    }

    private void mostrarAlerta(String titulo, String cabecera, String contenido, AlertType tipo) {
        Alert alerta = new Alert(tipo);
        alerta.setTitle(titulo);
        alerta.setHeaderText(cabecera);
        alerta.setContentText(contenido);
        alerta.showAndWait();
    }

    public VistaControlador getVista() {
        return vista;
    }
}
