package application.Controlador;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import application.modelo.Categoria;
import application.modelo.ItemDevolucion;
import application.modelo.ItemVenta;
import application.modelo.MovimientoInventario;
import application.modelo.Producto;
import application.modelo.Subcategoria;
import application.modelo.Venta;
import application.modelo.servicio.ServicioDevoluciones;
import application.modelo.servicio.ServicioInventario;
import application.modelo.servicio.ServicioProductos;
import application.modelo.servicio.ServicioReportes;
import application.modelo.servicio.ServicioVentas;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import net.sf.jasperreports.engine.JasperPrint;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

// Conecta los controles FXML con los servicios del modelo
public class Controlador {

    private final VistaControlador vista;

    // Servicios de Backend
    private final ServicioVentas servicioVentas = new ServicioVentas();
    private final ServicioProductos servicioProductos = new ServicioProductos();
    private final ServicioInventario servicioInventario = new ServicioInventario();
    private final ServicioDevoluciones servicioDevoluciones = new ServicioDevoluciones();
    private final ServicioReportes servicioReportes = new ServicioReportes();

    // Estado de vista previa JasperReports (100% JavaFX)
    private JasperPrint ultimoJasperPrint;
    private int paginaActualReporte = 0;
    private float zoomReporte = 1.35f;
    private File ultimoPdfExportado;

    private static final NumberFormat FORMATO_MONEDA = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("es-MX"));

    public static String formatearMoneda(double monto) {
        return FORMATO_MONEDA.format(monto);
    }

    public Controlador(VistaControlador vista) {
        this.vista = vista;
        inicializarTablas();
        inicializarNavegacionPestanas();
        inicializarDatosComponentes();
        configurarEventosVentas();
        configurarEventosProductos();
        configurarEventosInventario();
        configurarEventosDevoluciones();
        configurarEventosReportes();
    }

    // Enlaza columnas y celdas de las 4 tablas
    @SuppressWarnings("unchecked")
    private void inicializarTablas() {
        // 1. Tabla de Ventas (Carrito de Compras)
        vista.getColNumero().setCellValueFactory(new PropertyValueFactory<>("numero"));
        vista.getColCodigo().setCellValueFactory(new PropertyValueFactory<>("codigo"));
        vista.getColDescripcion().setCellValueFactory(new PropertyValueFactory<>("descripcion"));
        vista.getColPrecio().setCellValueFactory(new PropertyValueFactory<>("precio"));
        vista.getColCantidad().setCellValueFactory(new PropertyValueFactory<>("cantidad"));
        vista.getColDescuento().setCellValueFactory(new PropertyValueFactory<>("descuento"));
        vista.getColImporte().setCellValueFactory(new PropertyValueFactory<>("importe"));

        formatearColumnaMoneda(vista.getColPrecio());
        formatearColumnaMoneda(vista.getColDescuento());
        formatearColumnaMoneda(vista.getColImporte());

        vista.getTblProductos().setItems(servicioVentas.getCarrito());

        // 2. Tabla de Catálogo de Productos
        vista.getColCatCodigo().setCellValueFactory(new PropertyValueFactory<>("codigo"));
        vista.getColCatNombre().setCellValueFactory(new PropertyValueFactory<>("nombre"));
        vista.getColCatCategoria().setCellValueFactory(new PropertyValueFactory<>("categoria"));
        vista.getColCatSubcategoria().setCellValueFactory(new PropertyValueFactory<>("subcategoria"));
        vista.getColCatPrecio().setCellValueFactory(new PropertyValueFactory<>("precio"));
        vista.getColCatStock().setCellValueFactory(new PropertyValueFactory<>("stock"));
        vista.getColCatStockMin().setCellValueFactory(new PropertyValueFactory<>("stockMinimo"));
        vista.getColCatEstado().setCellValueFactory(new PropertyValueFactory<>("estado"));

        formatearColumnaMoneda(vista.getColCatPrecio());
        vista.getTblCatalogoProductos().setItems(servicioProductos.getListaProductos());

        // 3. Tabla de Inventario y Stock
        vista.getColInvCodigo().setCellValueFactory(new PropertyValueFactory<>("codigo"));
        vista.getColInvProducto().setCellValueFactory(new PropertyValueFactory<>("producto"));
        vista.getColInvCategoria().setCellValueFactory(new PropertyValueFactory<>("categoria"));
        vista.getColInvExistencias().setCellValueFactory(new PropertyValueFactory<>("existencias"));
        vista.getColInvStockMinimo().setCellValueFactory(new PropertyValueFactory<>("stockMinimo"));
        vista.getColInvEstado().setCellValueFactory(new PropertyValueFactory<>("estadoAlerta"));
        vista.getColInvUltimoMovimiento().setCellValueFactory(new PropertyValueFactory<>("ultimoMovimiento"));

        vista.getTblInventario().setItems(servicioInventario.getListaInventario());

        // 4. Tabla de Devoluciones
        vista.getColDevCodigo().setCellValueFactory(new PropertyValueFactory<>("codigo"));
        vista.getColDevDescripcion().setCellValueFactory(new PropertyValueFactory<>("descripcion"));
        vista.getColDevPrecio().setCellValueFactory(new PropertyValueFactory<>("precio"));
        vista.getColDevCantComprada().setCellValueFactory(new PropertyValueFactory<>("cantComprada"));
        vista.getColDevCantDevolver().setCellValueFactory(new PropertyValueFactory<>("cantDevolver"));
        vista.getColDevSubtotalReembolso().setCellValueFactory(new PropertyValueFactory<>("subtotalReembolso"));

        formatearColumnaMoneda(vista.getColDevPrecio());
        formatearColumnaMoneda(vista.getColDevSubtotalReembolso());
        vista.getTblDevoluciones().setItems(servicioDevoluciones.getItemsDevolucion());
    }

    @SuppressWarnings("rawtypes")
    private void formatearColumnaMoneda(TableColumn col) {
        col.setCellFactory(c -> new TableCell<Object, Double>() {
            @Override
            protected void updateItem(Double item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(formatearMoneda(item));
                }
            }
        });
    }

    // Navegacion entre pestanas y menu superior
    private void inicializarNavegacionPestanas() {
        vista.getTabPanePrincipal().getSelectionModel().selectedItemProperty().addListener((obs, anteriorTab, nuevaTab) -> {
            if (nuevaTab != null) {
                vista.getLblMensajeEstado().setText("Pestaña activa: " + nuevaTab.getText());
                
                if (nuevaTab == vista.getTabVentas()) {
                    vista.getTxtCodigoBarras().requestFocus();
                } else if (nuevaTab == vista.getTabProductos()) {
                    servicioProductos.recargarProductos();
                    actualizarContadorCatalogo();
                    vista.getTxtBuscarCatalogo().requestFocus();
                } else if (nuevaTab == vista.getTabInventario()) {
                    servicioInventario.recargarInventario(vista.getChkSoloBajoStock().isSelected());
                    actualizarAlertaStock();
                } else if (nuevaTab == vista.getTabDevoluciones()) {
                    vista.getTxtFolioDevolucion().requestFocus();
                }
            }
        });

        // Menú Sistema y Ayuda
        vista.getMenuNuevaVenta().setOnAction(e -> {
            seleccionarPestana(vista.getTabVentas());
            limpiarCamposVenta();
        });
        vista.getMenuCancelarVenta().setOnAction(e -> vista.getBtnCancelarVenta().fire());
        vista.getMenuSalir().setOnAction(e -> Platform.exit());

        vista.getMenuAtajos().setOnAction(e -> {
            mostrarAlerta("Atajos de Teclado", "Guía Rápida POS",
                "[F1] Ayuda\n[F2] Buscar en Catálogo\n[F4] Modificar Cantidad\n[F12] Cobrar / Finalizar Venta\n[Esc] Limpiar / Cancelar\n[Enter] Agregar producto escaneado", AlertType.INFORMATION);
        });

        vista.getMenuAcercaDe().setOnAction(e -> {
            mostrarAlerta("Acerca del Proyecto", "Proyecto Integrador - Sistema Punto de Venta",
                "Arquitectura MVC con JavaFX y Backend desacoplado.\nCapa DAO preparada para conexión con Base de Datos Relacional.\nUniversidad Autónoma de Tamaulipas - FIT.", AlertType.INFORMATION);
        });
    }

    private void seleccionarPestana(javafx.scene.control.Tab tab) {
        vista.getTabPanePrincipal().getSelectionModel().select(tab);
    }

    // Carga inicial de combos, validaciones y atajos
    private void inicializarDatosComponentes() {
        DateTimeFormatter formatoFecha = DateTimeFormatter.ofPattern("dd/MM/yyyy | HH:mm");
        vista.getLblFechaHora().setText(LocalDateTime.now().format(formatoFecha));

        // Pestaña 1: Métodos de Pago
        vista.getCmbMetodoPago().setItems(FXCollections.observableArrayList(
            "Efectivo", "Tarjeta de Débito", "Tarjeta de Crédito", "Transferencia Bancaria"
        ));
        vista.getCmbMetodoPago().getSelectionModel().selectFirst();

        // Pestaña 3: Filtros de Inventario
        vista.getCmbFiltroInventario().setItems(FXCollections.observableArrayList(
            "Todas las existencias", "Solo productos con stock normal", "Solo productos con stock crítico (< 5)"
        ));
        vista.getCmbFiltroInventario().getSelectionModel().selectFirst();

        // Pestaña 4: Motivos de Devolución (Papelería)
        vista.getCmbMotivoDevolucion().setItems(FXCollections.observableArrayList(
            "Artículo defectuoso / tinta seca", "Tipo de rayado o medida incorrecta",
            "Empaque roto / dañado", "Cambio de artículo", "Cobro incorrecto"
        ));
        vista.getCmbMotivoDevolucion().getSelectionModel().selectFirst();

        // Pestaña 5: Tipos de Reportes (13 reportes mínimos obligatorios JasperReports)
        vista.getCmbTipoReporte().setItems(FXCollections.observableArrayList(
            "1. Inventario General",
            "2. Inventario por Categoría",
            "3. Inventario por Subcategoría",
            "4. Productos con Bajo Stock",
            "5. Ventas Diarias",
            "6. Ventas por Periodo",
            "7. Ventas por Categoría",
            "8. Productos Más Vendidos",
            "9. Devoluciones por Periodo",
            "10. Productos Devueltos",
            "11. Resumen Ejecutivo - Ingresos por Periodo",
            "12. Resumen Ejecutivo - Comparativo Mensual",
            "13. Resumen Ejecutivo - Estadísticas Generales"
        ));
        vista.getCmbTipoReporte().getSelectionModel().selectFirst();
        recargarCombosCategorias();

        // Enlace reactivo para alerta de stock
        vista.getLblAlertaStock().visibleProperty().bind(vista.getLblAlertaStock().textProperty().isNotEmpty());
        vista.getLblAlertaStock().managedProperty().bind(vista.getLblAlertaStock().textProperty().isNotEmpty());
        if (vista.getSepAlertaStock() != null) {
            vista.getSepAlertaStock().visibleProperty().bind(vista.getLblAlertaStock().textProperty().isNotEmpty());
            vista.getSepAlertaStock().managedProperty().bind(vista.getLblAlertaStock().textProperty().isNotEmpty());
        }

        // Validación de entradas numéricas
        vista.getTxtCantidad().textProperty().addListener((obs, oldVal, newVal) -> {
            if (!newVal.matches("\\d*")) {
                vista.getTxtCantidad().setText(newVal.replaceAll("[^\\d]", ""));
            }
        });

        vista.getTxtPagaCon().textProperty().addListener((obs, oldVal, newVal) -> {
            if (!newVal.matches("\\d*(\\.\\d{0,2})?")) {
                vista.getTxtPagaCon().setText(oldVal);
                return;
            }
            calcularCambio();
        });

        // Enter en el escáner de código de barras
        vista.getTxtCodigoBarras().setOnAction(e -> vista.getBtnAgregar().fire());

        actualizarAlertaStock();
        actualizarContadorCatalogo();
        recalcularTotalesVenta();
        vista.getLblMensajeEstado().setText("Pestaña activa: Ventas");
        Platform.runLater(() -> vista.getTxtCodigoBarras().requestFocus());
    }

    // Eventos de Ventas
    private void configurarEventosVentas() {
        vista.getBtnSrvCopiaBN().setOnAction(e -> agregarServicioRapido("SRV-COP-BN", "Copia Blanco y Negro", 1.50));
        vista.getBtnSrvImpresionColor().setOnAction(e -> agregarServicioRapido("SRV-IMP-COL", "Impresión a Color", 5.00));
        vista.getBtnSrvEngargolado().setOnAction(e -> agregarServicioRapido("SRV-ENG", "Servicio de Engargolado", 35.00));
        vista.getBtnSrvEnmicado().setOnAction(e -> agregarServicioRapido("SRV-ENM", "Servicio de Enmicado", 15.00));

        vista.getBtnAgregar().setOnAction(e -> {
            String codigo = vista.getTxtCodigoBarras().getText().trim();
            String cantStr = vista.getTxtCantidad().getText().trim();
            int cant = 1;
            try {
                if (!cantStr.isEmpty()) cant = Integer.parseInt(cantStr);
            } catch (NumberFormatException ex) {
                cant = 1;
            }

            try {
                String nombre = servicioVentas.agregarArticulo(codigo, cant);
                recalcularTotalesVenta();
                vista.getLblMensajeEstado().setText("'" + nombre + "' agregado (x" + cant + ").");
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
            ItemVenta seleccionado = (ItemVenta) vista.getTblProductos().getSelectionModel().getSelectedItem();
            if (seleccionado == null) {
                mostrarAlerta("Carrito", "Selección Requerida", "Seleccione un artículo de la tabla para eliminarlo.", AlertType.WARNING);
                return;
            }
            servicioVentas.quitarArticulo(seleccionado);
            recalcularTotalesVenta();
            vista.getLblMensajeEstado().setText("Artículo '" + seleccionado.getDescripcion() + "' removido del carrito.");
        });

        vista.getBtnModificarCantidad().setOnAction(e -> {
            ItemVenta seleccionado = (ItemVenta) vista.getTblProductos().getSelectionModel().getSelectedItem();
            if (seleccionado == null) {
                mostrarAlerta("Carrito", "Selección Requerida", "Seleccione un artículo para cambiar su cantidad.", AlertType.WARNING);
                return;
            }
            TextInputDialog dialog = new TextInputDialog(String.valueOf(seleccionado.getCantidad()));
            dialog.setTitle("Modificar Cantidad");
            dialog.setHeaderText("Ajustar unidades de: " + seleccionado.getDescripcion());
            dialog.setContentText("Nueva cantidad:");
            dialog.showAndWait().ifPresent(cantStr -> {
                try {
                    int c = Integer.parseInt(cantStr.trim());
                    servicioVentas.modificarCantidad(seleccionado, c);
                    vista.getTblProductos().refresh();
                    recalcularTotalesVenta();
                    vista.getLblMensajeEstado().setText("Cantidad actualizada a " + c + " unidad(es).");
                } catch (NumberFormatException ex) {
                    mostrarAlerta("Error", "Entrada inválida", "Debe ingresar un número entero válido.", AlertType.ERROR);
                } catch (IllegalArgumentException ex) {
                    mostrarAlerta("Stock insuficiente", "No es posible asignar cantidad", ex.getMessage(), AlertType.WARNING);
                }
            });
        });

        vista.getBtnAplicarDescuento().setOnAction(e -> {
            ItemVenta seleccionado = (ItemVenta) vista.getTblProductos().getSelectionModel().getSelectedItem();
            if (seleccionado == null) {
                mostrarAlerta("Descuentos", "Selección Requerida", "Seleccione un artículo para aplicar descuento.", AlertType.WARNING);
                return;
            }
            TextInputDialog dialog = new TextInputDialog(String.valueOf(seleccionado.getDescuento()));
            dialog.setTitle("Aplicar Descuento");
            dialog.setHeaderText("Descuento para: " + seleccionado.getDescripcion());
            dialog.setContentText("Monto en $ a descontar:");
            dialog.showAndWait().ifPresent(descStr -> {
                try {
                    double d = Double.parseDouble(descStr.trim());
                    servicioVentas.aplicarDescuento(seleccionado, d);
                    vista.getTblProductos().refresh();
                    recalcularTotalesVenta();
                    vista.getLblMensajeEstado().setText("Descuento de $" + d + " aplicado a '" + seleccionado.getDescripcion() + "'.");
                } catch (NumberFormatException ex) {
                    mostrarAlerta("Error", "Monto inválido", "Ingrese una cantidad numérica válida.", AlertType.ERROR);
                } catch (IllegalArgumentException ex) {
                    mostrarAlerta("Descuento no válido", "Monto excedido", ex.getMessage(), AlertType.WARNING);
                }
            });
        });

        vista.getBtnCancelarVenta().setOnAction(e -> {
            if (servicioVentas.getCarrito().isEmpty()) return;
            Alert confirm = new Alert(AlertType.CONFIRMATION, "¿Desea cancelar y vaciar la venta actual?", ButtonType.YES, ButtonType.NO);
            confirm.setTitle("Cancelar Venta");
            confirm.setHeaderText(null);
            confirm.showAndWait().ifPresent(resp -> {
                if (resp == ButtonType.YES) {
                    servicioVentas.vaciarCarrito();
                    limpiarCamposVenta();
                    recalcularTotalesVenta();
                    vista.getLblMensajeEstado().setText("Venta cancelada. Listo para nueva operación.");
                }
            });
        });

        vista.getBtnCobrar().setOnAction(e -> {
            if (servicioVentas.getCarrito().isEmpty()) {
                mostrarAlerta("Venta Vacía", "No hay artículos", "Agregue productos antes de cobrar.", AlertType.WARNING);
                return;
            }
            String metodo = vista.getCmbMetodoPago().getValue();
            double pagaCon = 0.0;
            if ("Efectivo".equalsIgnoreCase(metodo)) {
                String strPaga = vista.getTxtPagaCon().getText().trim();
                if (strPaga.isEmpty()) {
                    mostrarAlerta("Cobro en Efectivo", "Monto Faltante", "Ingrese con cuánto paga el cliente.", AlertType.WARNING);
                    vista.getTxtPagaCon().requestFocus();
                    return;
                }
                try {
                    pagaCon = Double.parseDouble(strPaga);
                } catch (NumberFormatException ex) {
                    mostrarAlerta("Error", "Monto Inválido", "Ingrese un valor numérico correcto.", AlertType.ERROR);
                    return;
                }
            } else {
                pagaCon = servicioVentas.calcularTotal();
            }

            try {
                boolean ticket = vista.getChkTicket().isSelected();
                Venta ventaRealizada = servicioVentas.liquidarVenta(metodo, pagaCon, ticket);
                
                // Actualizar inventario y alerta en segundo plano
                servicioInventario.recargarInventario(false);
                actualizarAlertaStock();
                
                String textoTicket = servicioVentas.generarTextoTicket(ventaRealizada);
                
                Alert exito = new Alert(AlertType.INFORMATION);
                exito.setTitle("Venta Concluida con Éxito");
                exito.setHeaderText("Folio: " + ventaRealizada.getFolio() + " | Total: " + formatearMoneda(ventaRealizada.getTotal()));
                exito.setContentText("Transacción registrada correctamente en el backend.\n\n" + (ticket ? "TICKET DE VENTA:\n" + textoTicket : ""));
                exito.showAndWait();

                limpiarCamposVenta();
                recalcularTotalesVenta();
                vista.getLblMensajeEstado().setText("Venta " + ventaRealizada.getFolio() + " completada con éxito.");
            } catch (IllegalArgumentException ex) {
                mostrarAlerta("Cobro Denegado", "No es posible liquidar", ex.getMessage(), AlertType.WARNING);
            }
        });
    }

    // Eventos de Productos
    private void configurarEventosProductos() {
        // Actualizar vista previa lateral al seleccionar un producto
        vista.getTblCatalogoProductos().getSelectionModel().selectedItemProperty().addListener((obs, oldSel, newSel) -> {
            actualizarVistaPreviaProducto((Producto) newSel);
        });

        // Doble clic en producto para llevarlo a la venta
        vista.getTblCatalogoProductos().setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                Producto sel = (Producto) vista.getTblCatalogoProductos().getSelectionModel().getSelectedItem();
                if (sel != null) {
                    seleccionarPestana(vista.getTabVentas());
                    vista.getTxtCodigoBarras().setText(sel.getCodigo());
                    vista.getBtnAgregar().fire();
                }
            }
        });

        vista.getBtnFiltrarProductos().setOnAction(e -> aplicarFiltroCatalogo(true));

        vista.getTxtBuscarCatalogo().textProperty().addListener((obs, oldVal, newVal) -> aplicarFiltroCatalogo(false));

        vista.getCmbFiltroCategoria().setOnAction(e -> {
            cargarSubcategoriasFiltro(vista.getCmbFiltroCategoria().getValue());
            aplicarFiltroCatalogo(true);
        });

        vista.getCmbFiltroSubcategoria().setOnAction(e -> aplicarFiltroCatalogo(true));

        vista.getBtnRecargarCatalogo().setOnAction(e -> {
            vista.getTxtBuscarCatalogo().clear();
            vista.getCmbFiltroCategoria().getSelectionModel().selectFirst();
            cargarSubcategoriasFiltro(vista.getCmbFiltroCategoria().getValue());
            servicioProductos.recargarProductos();
            actualizarContadorCatalogo();
            actualizarVistaPreviaProducto(null);
            vista.getLblMensajeEstado().setText("Catálogo completo recargado.");
        });

        vista.getBtnNuevoProducto().setOnAction(e -> mostrarDialogoProducto(null));

        vista.getBtnModificarProducto().setOnAction(e -> {
            Producto sel = (Producto) vista.getTblCatalogoProductos().getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Catálogo", "Selección Requerida", "Seleccione un producto para modificar.", AlertType.WARNING);
                return;
            }
            mostrarDialogoProducto(sel);
        });

        vista.getBtnBajaLogicaProducto().setOnAction(e -> {
            Producto sel = (Producto) vista.getTblCatalogoProductos().getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Catálogo", "Selección Requerida", "Seleccione un producto para dar de baja.", AlertType.WARNING);
                return;
            }
            Alert confirm = new Alert(AlertType.CONFIRMATION, "¿Confirma la baja lógica de '" + sel.getNombre() + "'?", ButtonType.YES, ButtonType.NO);
            confirm.setTitle("Baja Lógica");
            confirm.setHeaderText(null);
            confirm.showAndWait().ifPresent(resp -> {
                if (resp == ButtonType.YES) {
                    servicioProductos.darBajaLogica(sel);
                    vista.getTblCatalogoProductos().refresh();
                    vista.getLblMensajeEstado().setText("Producto '" + sel.getCodigo() + "' desactivado lógicamente.");
                }
            });
        });

        vista.getBtnAdministrarCategorias().setOnAction(e -> mostrarDialogoCategorias());

        vista.getBtnAdministrarImagenes().setOnAction(e -> asignarImagenAProductoSeleccionado());
    }

    // Recarga combos de categorias de Catalogo y Reportes desde BD
    private void recargarCombosCategorias() {
        List<String> opciones = new ArrayList<>();
        opciones.add("Todas las categorías");
        opciones.addAll(servicioProductos.obtenerNombresCategorias());

        String selFiltro = vista.getCmbFiltroCategoria().getValue();
        vista.getCmbFiltroCategoria().setItems(FXCollections.observableArrayList(opciones));
        if (selFiltro != null && opciones.contains(selFiltro)) {
            vista.getCmbFiltroCategoria().setValue(selFiltro);
        } else {
            vista.getCmbFiltroCategoria().getSelectionModel().selectFirst();
        }
        cargarSubcategoriasFiltro(vista.getCmbFiltroCategoria().getValue());

        if (vista.getCmbCategoriaReporte() != null) {
            String selRep = vista.getCmbCategoriaReporte().getValue();
            vista.getCmbCategoriaReporte().setItems(FXCollections.observableArrayList(opciones));
            if (selRep != null && opciones.contains(selRep)) {
                vista.getCmbCategoriaReporte().setValue(selRep);
            } else {
                vista.getCmbCategoriaReporte().getSelectionModel().selectFirst();
            }
            cargarSubcategoriasReporte(vista.getCmbCategoriaReporte().getValue());
        }
    }

    // Dialogo CRUD real para administrar Categorias y Subcategorias
    private void mostrarDialogoCategorias() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Administrar Categorías y Subcategorías");
        dialog.setHeaderText("Gestión real del catálogo de Papelería (persistente en Access)");

        ListView<Categoria> lvCategorias = new ListView<>();
        lvCategorias.setPrefSize(250, 290);
        Label lblDescCategoria = new Label("Descripción: —");
        lblDescCategoria.setWrapText(true);
        lblDescCategoria.setMaxWidth(250);

        Button btnCatNueva = new Button("Nueva");
        Button btnCatRenombrar = new Button("Renombrar");
        Button btnCatEliminar = new Button("Eliminar");
        HBox botonesCat = new HBox(8, btnCatNueva, btnCatRenombrar, btnCatEliminar);
        VBox panelCats = new VBox(8, new Label("Categorías:"), lvCategorias, lblDescCategoria, botonesCat);
        HBox.setHgrow(panelCats, Priority.ALWAYS);

        ListView<Subcategoria> lvSubcategorias = new ListView<>();
        lvSubcategorias.setPrefSize(250, 290);
        Label lblPadreSub = new Label("Subcategorías de: —");
        lblPadreSub.setMaxWidth(250);

        Button btnSubNueva = new Button("Nueva");
        Button btnSubRenombrar = new Button("Renombrar");
        Button btnSubEliminar = new Button("Eliminar");
        HBox botonesSub = new HBox(8, btnSubNueva, btnSubRenombrar, btnSubEliminar);
        VBox panelSubs = new VBox(8, lblPadreSub, lvSubcategorias, botonesSub);
        HBox.setHgrow(panelSubs, Priority.ALWAYS);

        Runnable refrescarSubcats = () -> {
            Categoria sel = lvCategorias.getSelectionModel().getSelectedItem();
            if (sel == null) {
                lblDescCategoria.setText("Descripción: —");
                lblPadreSub.setText("Subcategorías: (seleccione categoría)");
                lvSubcategorias.getItems().clear();
            } else {
                lblDescCategoria.setText("Descripción: " + (sel.getDescripcion() != null && !sel.getDescripcion().isEmpty() ? sel.getDescripcion() : "—"));
                lblPadreSub.setText("Subcategorías de: " + sel.getNombre());
                lvSubcategorias.setItems(FXCollections.observableArrayList(
                    servicioProductos.obtenerSubcategoriasPorCategoria(sel.getId())
                ));
                if (!lvSubcategorias.getItems().isEmpty()) {
                    lvSubcategorias.getSelectionModel().selectFirst();
                }
            }
        };

        Runnable refrescarCats = () -> {
            Categoria previa = lvCategorias.getSelectionModel().getSelectedItem();
            int idPrevio = previa != null ? previa.getId() : -1;
            List<Categoria> todas = servicioProductos.obtenerCategorias();
            lvCategorias.setItems(FXCollections.observableArrayList(todas));
            if (!todas.isEmpty()) {
                Categoria coincidencia = todas.stream().filter(c -> c.getId() == idPrevio).findFirst().orElse(todas.get(0));
                lvCategorias.getSelectionModel().select(coincidencia);
            }
            refrescarSubcats.run();
        };

        lvCategorias.getSelectionModel().selectedItemProperty().addListener((obs, oldV, newV) -> refrescarSubcats.run());
        refrescarCats.run();

        btnCatNueva.setOnAction(ev -> {
            TextInputDialog inNom = new TextInputDialog();
            inNom.setTitle("Nueva Categoría");
            inNom.setHeaderText("Registrar categoría de papelería");
            inNom.setContentText("Nombre:");
            inNom.showAndWait().ifPresent(nom -> {
                TextInputDialog inDesc = new TextInputDialog("Categoría de " + nom.trim());
                inDesc.setTitle("Nueva Categoría");
                inDesc.setHeaderText("Descripción de '" + nom.trim() + "'");
                inDesc.setContentText("Descripción:");
                String desc = inDesc.showAndWait().orElse("Categoría de " + nom.trim());
                try {
                    servicioProductos.crearCategoria(nom, desc);
                    refrescarCats.run();
                    lvCategorias.getItems().stream()
                        .filter(c -> c.getNombre().equalsIgnoreCase(nom.trim()))
                        .findFirst()
                        .ifPresent(c -> lvCategorias.getSelectionModel().select(c));
                } catch (IllegalArgumentException ex) {
                    mostrarAlerta("Categorías", "No se pudo crear", ex.getMessage(), AlertType.WARNING);
                }
            });
        });

        btnCatRenombrar.setOnAction(ev -> {
            Categoria sel = lvCategorias.getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Categorías", "Selección Requerida", "Seleccione una categoría.", AlertType.WARNING);
                return;
            }
            TextInputDialog inNom = new TextInputDialog(sel.getNombre());
            inNom.setTitle("Renombrar Categoría");
            inNom.setHeaderText("Editar categoría: " + sel.getNombre());
            inNom.setContentText("Nuevo nombre:");
            inNom.showAndWait().ifPresent(nom -> {
                TextInputDialog inDesc = new TextInputDialog(sel.getDescripcion());
                inDesc.setTitle("Descripción de Categoría");
                inDesc.setHeaderText("Actualizar descripción de '" + nom.trim() + "'");
                inDesc.setContentText("Descripción:");
                String desc = inDesc.showAndWait().orElse(sel.getDescripcion());
                try {
                    servicioProductos.editarCategoria(sel.getId(), nom, desc);
                    refrescarCats.run();
                } catch (IllegalArgumentException ex) {
                    mostrarAlerta("Categorías", "No se pudo actualizar", ex.getMessage(), AlertType.WARNING);
                }
            });
        });

        btnCatEliminar.setOnAction(ev -> {
            Categoria sel = lvCategorias.getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Categorías", "Selección Requerida", "Seleccione una categoría para eliminar.", AlertType.WARNING);
                return;
            }
            Alert conf = new Alert(AlertType.CONFIRMATION,
                "¿Eliminar la categoría '" + sel.getNombre() + "' y sus subcategorías?",
                ButtonType.YES, ButtonType.NO);
            conf.setTitle("Eliminar Categoría");
            conf.setHeaderText(null);
            conf.showAndWait().ifPresent(resp -> {
                if (resp == ButtonType.YES) {
                    try {
                        servicioProductos.eliminarCategoria(sel.getId());
                        refrescarCats.run();
                    } catch (IllegalArgumentException ex) {
                        mostrarAlerta("Categorías", "No se puede eliminar", ex.getMessage(), AlertType.WARNING);
                    }
                }
            });
        });

        btnSubNueva.setOnAction(ev -> {
            Categoria catSel = lvCategorias.getSelectionModel().getSelectedItem();
            if (catSel == null) {
                mostrarAlerta("Subcategorías", "Selección Requerida", "Seleccione primero una categoría.", AlertType.WARNING);
                return;
            }
            TextInputDialog inSub = new TextInputDialog();
            inSub.setTitle("Nueva Subcategoría");
            inSub.setHeaderText("Agregar subcategoría a: " + catSel.getNombre());
            inSub.setContentText("Nombre:");
            inSub.showAndWait().ifPresent(nom -> {
                try {
                    servicioProductos.crearSubcategoria(catSel.getId(), nom);
                    refrescarSubcats.run();
                } catch (IllegalArgumentException ex) {
                    mostrarAlerta("Subcategorías", "No se pudo crear", ex.getMessage(), AlertType.WARNING);
                }
            });
        });

        btnSubRenombrar.setOnAction(ev -> {
            Subcategoria subSel = lvSubcategorias.getSelectionModel().getSelectedItem();
            if (subSel == null) {
                mostrarAlerta("Subcategorías", "Selección Requerida", "Seleccione una subcategoría para renombrar.", AlertType.WARNING);
                return;
            }
            TextInputDialog inSub = new TextInputDialog(subSel.getNombre());
            inSub.setTitle("Renombrar Subcategoría");
            inSub.setHeaderText("Editar subcategoría: " + subSel.getNombre());
            inSub.setContentText("Nuevo nombre:");
            inSub.showAndWait().ifPresent(nom -> {
                try {
                    servicioProductos.editarSubcategoria(subSel.getId(), nom);
                    refrescarSubcats.run();
                } catch (IllegalArgumentException ex) {
                    mostrarAlerta("Subcategorías", "No se pudo renombrar", ex.getMessage(), AlertType.WARNING);
                }
            });
        });

        btnSubEliminar.setOnAction(ev -> {
            Subcategoria subSel = lvSubcategorias.getSelectionModel().getSelectedItem();
            if (subSel == null) {
                mostrarAlerta("Subcategorías", "Selección Requerida", "Seleccione una subcategoría para eliminar.", AlertType.WARNING);
                return;
            }
            Alert conf = new Alert(AlertType.CONFIRMATION,
                "¿Eliminar la subcategoría '" + subSel.getNombre() + "'?",
                ButtonType.YES, ButtonType.NO);
            conf.setTitle("Eliminar Subcategoría");
            conf.setHeaderText(null);
            conf.showAndWait().ifPresent(resp -> {
                if (resp == ButtonType.YES) {
                    servicioProductos.eliminarSubcategoria(subSel.getId());
                    refrescarSubcats.run();
                }
            });
        });

        HBox contenedor = new HBox(16, panelCats, panelSubs);
        contenedor.setPadding(new Insets(12));
        dialog.getDialogPane().setContent(contenedor);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.showAndWait();

        recargarCombosCategorias();
        aplicarFiltroCatalogo(false);
        vista.getTblCatalogoProductos().refresh();
        vista.getLblMensajeEstado().setText("Catálogo de categorías y subcategorías actualizado.");
    }

    // Asignacion real de imagen para el producto seleccionado
    private void asignarImagenAProductoSeleccionado() {
        Producto sel = (Producto) vista.getTblCatalogoProductos().getSelectionModel().getSelectedItem();
        if (sel == null) {
            mostrarAlerta("Gestor de Imágenes", "Selección Requerida",
                "Seleccione un producto del catálogo para asignarle una imagen.", AlertType.WARNING);
            return;
        }

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Seleccionar imagen para " + sel.getNombre());
        chooser.getExtensionFilters().add(
            new FileChooser.ExtensionFilter("Imágenes (*.png, *.jpg, *.jpeg)", "*.png", "*.jpg", "*.jpeg")
        );
        File archivoElegido = chooser.showOpenDialog(vista.getBtnAdministrarImagenes().getScene().getWindow());
        if (archivoElegido == null) return;

        try {
            String nombreGuardado = servicioProductos.asignarImagenProducto(sel, archivoElegido);
            vista.getTblCatalogoProductos().refresh();
            vista.getTblCatalogoProductos().getSelectionModel().select(sel);
            actualizarVistaPreviaProducto(sel);
            vista.getLblMensajeEstado().setText("Imagen '" + nombreGuardado + "' asignada a " + sel.getCodigo() + ".");
        } catch (IllegalArgumentException | IOException ex) {
            mostrarAlerta("Error de Imagen", "No se pudo asignar la imagen", ex.getMessage(), AlertType.ERROR);
        }
    }

    // Dialogo para alta o edicion de producto
    private void mostrarDialogoProducto(Producto existente) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(existente == null ? "Registrar Nuevo Producto" : "Modificar Producto");
        dialog.setHeaderText(existente == null ? "Datos del nuevo artículo" : "Actualizar: " + existente.getNombre());

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(20, 60, 10, 10));

        TextField txtCod = new TextField();
        txtCod.setPromptText("Ej. PAP-0021");
        TextField txtNom = new TextField();
        txtNom.setPromptText("Descripción completa");

        List<String> categoriasDisponibles = servicioProductos.obtenerNombresCategorias();
        ComboBox<String> cmbCat = new ComboBox<>(FXCollections.observableArrayList(categoriasDisponibles));
        cmbCat.setPrefWidth(240);

        ComboBox<String> cmbSubcat = new ComboBox<>();
        cmbSubcat.setEditable(true);
        cmbSubcat.setPrefWidth(240);

        Runnable actualizarSubcats = () -> {
            String catActual = cmbCat.getValue();
            List<String> subs = servicioProductos.obtenerSubcategorias(catActual);
            cmbSubcat.setItems(FXCollections.observableArrayList(subs));
            if (!subs.isEmpty()) {
                cmbSubcat.getSelectionModel().selectFirst();
                cmbSubcat.getEditor().setText(subs.get(0));
            } else {
                cmbSubcat.setValue("General");
                cmbSubcat.getEditor().setText("General");
            }
        };

        cmbCat.valueProperty().addListener((obs, oldV, newV) -> actualizarSubcats.run());

        TextField txtPrecio = new TextField("0.00");
        TextField txtStock = new TextField("10");
        TextField txtMin = new TextField("5");

        String imagenInicial = (existente != null && existente.getImagen() != null && !existente.getImagen().trim().isEmpty())
            ? existente.getImagen().trim() : "default.png";
        TextField txtImagen = new TextField(imagenInicial);
        txtImagen.setEditable(false);
        File[] archivoImagenElegido = { null };
        Button btnElegirImg = new Button("Seleccionar imagen...");
        btnElegirImg.setOnAction(ev -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Seleccionar imagen del producto");
            chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Imágenes (*.png, *.jpg, *.jpeg)", "*.png", "*.jpg", "*.jpeg")
            );
            File elegido = chooser.showOpenDialog(btnElegirImg.getScene().getWindow());
            if (elegido != null) {
                archivoImagenElegido[0] = elegido;
                txtImagen.setText(elegido.getName());
            }
        });
        HBox hImagen = new HBox(8, txtImagen, btnElegirImg);
        HBox.setHgrow(txtImagen, Priority.ALWAYS);

        ComboBox<String> cmbEstado = new ComboBox<>(FXCollections.observableArrayList("Activo", "Inactivo"));
        cmbEstado.setPrefWidth(240);

        if (existente == null) {
            if (!categoriasDisponibles.isEmpty()) {
                cmbCat.getSelectionModel().selectFirst();
            }
            actualizarSubcats.run();
        } else {
            txtCod.setText(existente.getCodigo());
            txtCod.setEditable(false);
            txtNom.setText(existente.getNombre());
            if (existente.getCategoria() != null && !categoriasDisponibles.contains(existente.getCategoria())) {
                cmbCat.getItems().add(existente.getCategoria());
            }
            cmbCat.setValue(existente.getCategoria());
            actualizarSubcats.run();
            if (existente.getSubcategoria() != null && !existente.getSubcategoria().trim().isEmpty()) {
                cmbSubcat.setValue(existente.getSubcategoria());
                cmbSubcat.getEditor().setText(existente.getSubcategoria());
            }
            txtPrecio.setText(String.valueOf(existente.getPrecio()));
            txtStock.setText(String.valueOf(existente.getStock()));
            txtMin.setText(String.valueOf(existente.getStockMinimo()));
            cmbEstado.setValue("Inactivo".equalsIgnoreCase(existente.getEstado()) ? "Inactivo" : "Activo");
        }

        grid.add(new Label("Código:"), 0, 0); grid.add(txtCod, 1, 0);
        grid.add(new Label("Nombre:"), 0, 1); grid.add(txtNom, 1, 1);
        grid.add(new Label("Categoría:"), 0, 2); grid.add(cmbCat, 1, 2);
        grid.add(new Label("Subcategoría:"), 0, 3); grid.add(cmbSubcat, 1, 3);
        grid.add(new Label("Precio ($):"), 0, 4); grid.add(txtPrecio, 1, 4);
        grid.add(new Label("Stock Inicial:"), 0, 5); grid.add(txtStock, 1, 5);
        grid.add(new Label("Stock Mínimo:"), 0, 6); grid.add(txtMin, 1, 6);
        grid.add(new Label("Imagen:"), 0, 7); grid.add(hImagen, 1, 7);
        if (existente != null) {
            grid.add(new Label("Estado:"), 0, 8); grid.add(cmbEstado, 1, 8);
        }

        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        Optional<ButtonType> res = dialog.showAndWait();
        if (res.isPresent() && res.get() == ButtonType.OK) {
            try {
                double precio = Double.parseDouble(txtPrecio.getText().trim());
                int stock = Integer.parseInt(txtStock.getText().trim());
                int min = Integer.parseInt(txtMin.getText().trim());
                String subcatTexto = cmbSubcat.getEditor().getText();
                String subcat = (subcatTexto != null && !subcatTexto.trim().isEmpty())
                    ? subcatTexto.trim() : cmbSubcat.getValue();

                if (existente == null) {
                    servicioProductos.registrarProducto(txtCod.getText(), txtNom.getText(), cmbCat.getValue(),
                        subcat, precio, stock, min, "default.png");
                    Producto creado = servicioProductos.buscarPorCodigo(txtCod.getText());
                    if (creado != null && archivoImagenElegido[0] != null) {
                        servicioProductos.asignarImagenProducto(creado, archivoImagenElegido[0]);
                    }
                    vista.getLblMensajeEstado().setText("Nuevo producto registrado con éxito.");
                    aplicarFiltroCatalogo(false);
                    Producto selCreado = servicioProductos.buscarPorCodigo(txtCod.getText());
                    if (selCreado != null) {
                        vista.getTblCatalogoProductos().getSelectionModel().select(selCreado);
                        actualizarVistaPreviaProducto(selCreado);
                    }
                } else {
                    servicioProductos.modificarProducto(existente, txtNom.getText(), cmbCat.getValue(),
                        subcat, precio, stock, min, cmbEstado.getValue(), existente.getImagen());
                    if (archivoImagenElegido[0] != null) {
                        servicioProductos.asignarImagenProducto(existente, archivoImagenElegido[0]);
                    }
                    aplicarFiltroCatalogo(false);
                    vista.getTblCatalogoProductos().refresh();
                    vista.getTblCatalogoProductos().getSelectionModel().select(existente);
                    actualizarVistaPreviaProducto(existente);
                    vista.getLblMensajeEstado().setText("Producto '" + existente.getCodigo() + "' modificado.");
                }
                actualizarContadorCatalogo();
                actualizarAlertaStock();
            } catch (NumberFormatException ex) {
                mostrarAlerta("Error de Formato", "Valores numéricos incorrectos", "Revise que precio y stock sean números válidos.", AlertType.ERROR);
            } catch (IllegalArgumentException | IOException ex) {
                mostrarAlerta("Validación", "Error al guardar", ex.getMessage(), AlertType.WARNING);
            }
        }
    }

    // Eventos de Inventario
    private void configurarEventosInventario() {
        vista.getChkSoloBajoStock().setOnAction(e -> {
            boolean bajo = vista.getChkSoloBajoStock().isSelected();
            servicioInventario.recargarInventario(bajo);
            vista.getLblMensajeEstado().setText(bajo ? "Filtrando productos bajo stock mínimo." : "Mostrando todo el inventario.");
        });

        vista.getBtnRefrescarInventario().setOnAction(e -> {
            servicioInventario.recargarInventario(vista.getChkSoloBajoStock().isSelected());
            actualizarAlertaStock();
            vista.getLblMensajeEstado().setText("Existencias sincronizadas.");
        });

        vista.getBtnEntradaStock().setOnAction(e -> {
            MovimientoInventario sel = (MovimientoInventario) vista.getTblInventario().getSelectionModel().getSelectedItem();
            String codInicial = sel != null ? sel.getCodigo() : "";
            TextInputDialog d = new TextInputDialog(codInicial);
            d.setTitle("Entrada de Mercancía");
            d.setHeaderText("Recepción de Stock");
            d.setContentText("Código del producto:");
            d.showAndWait().ifPresent(cod -> {
                TextInputDialog dCant = new TextInputDialog("10");
                dCant.setTitle("Cantidad a ingresar");
                dCant.setHeaderText("Unidades recibidas de proveedor");
                dCant.setContentText("Cantidad:");
                dCant.showAndWait().ifPresent(cantStr -> {
                    try {
                        int c = Integer.parseInt(cantStr.trim());
                        servicioInventario.registrarEntrada(cod, c, "Compra a proveedor");
                        actualizarAlertaStock();
                        vista.getLblMensajeEstado().setText("Entrada de " + c + " unidades registrada.");
                    } catch (Exception ex) {
                        mostrarAlerta("Error", "No se pudo procesar", ex.getMessage(), AlertType.ERROR);
                    }
                });
            });
        });

        vista.getBtnSalidaStock().setOnAction(e -> {
            MovimientoInventario sel = (MovimientoInventario) vista.getTblInventario().getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Inventario", "Selección Requerida", "Seleccione un producto para registrar salida.", AlertType.WARNING);
                return;
            }
            TextInputDialog dCant = new TextInputDialog("1");
            dCant.setTitle("Salida / Merma");
            dCant.setHeaderText("Retiro de existencias para: " + sel.getProducto());
            dCant.setContentText("Unidades a retirar:");
            dCant.showAndWait().ifPresent(cantStr -> {
                try {
                    int c = Integer.parseInt(cantStr.trim());
                    servicioInventario.registrarSalida(sel.getCodigo(), c, "Merma / daño");
                    actualizarAlertaStock();
                    vista.getLblMensajeEstado().setText("Salida registrada con éxito.");
                } catch (Exception ex) {
                    mostrarAlerta("Error", "No se pudo retirar", ex.getMessage(), AlertType.ERROR);
                }
            });
        });

        vista.getBtnAjusteStock().setOnAction(e -> {
            MovimientoInventario sel = (MovimientoInventario) vista.getTblInventario().getSelectionModel().getSelectedItem();
            if (sel == null) {
                mostrarAlerta("Inventario", "Selección Requerida", "Seleccione un producto para ajustar conteo.", AlertType.WARNING);
                return;
            }
            TextInputDialog dCant = new TextInputDialog(String.valueOf(sel.getExistencias()));
            dCant.setTitle("Ajuste Físico");
            dCant.setHeaderText("Conteo físico verificado para: " + sel.getProducto());
            dCant.setContentText("Existencias reales contadas:");
            dCant.showAndWait().ifPresent(cantStr -> {
                try {
                    int c = Integer.parseInt(cantStr.trim());
                    servicioInventario.registrarAjuste(sel.getCodigo(), c, "Auditoría de inventario");
                    actualizarAlertaStock();
                    vista.getLblMensajeEstado().setText("Ajuste físico actualizado a " + c + " piezas.");
                } catch (Exception ex) {
                    mostrarAlerta("Error", "Error en ajuste", ex.getMessage(), AlertType.ERROR);
                }
            });
        });

        vista.getBtnGenerarReporteStock().setOnAction(e -> {
            seleccionarPestana(vista.getTabReportes());
            vista.getCmbTipoReporte().getSelectionModel().select("1. Inventario General");
            vista.getBtnVistaPreviaReporte().fire();
        });
    }

    // Eventos de Devoluciones
    private void configurarEventosDevoluciones() {
        vista.getBtnBuscarTicketDevolucion().setOnAction(e -> {
            String folio = vista.getTxtFolioDevolucion().getText().trim();
            if (folio.isEmpty()) {
                mostrarAlerta("Devoluciones", "Folio Requerido", "Ingrese el número de ticket (Ej. TKT-1001).", AlertType.WARNING);
                return;
            }
            Venta v = servicioDevoluciones.buscarVenta(folio);
            if (v == null) {
                vista.getLblInfoTicketDevolucion().setText("Ticket #" + folio + " no localizado.");
                mostrarAlerta("No encontrado", "Venta Inexistente", "No existe venta registrada con el folio: " + folio, AlertType.WARNING);
            } else {
                vista.getLblInfoTicketDevolucion().setText("Ticket #" + folio + " | Fecha: " + v.getFechaHora().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) + " | Total: " + formatearMoneda(v.getTotal()));
                vista.getLblMensajeEstado().setText("Venta #" + folio + " cargada. Seleccione los productos a devolver.");
            }
        });

        // Al hacer doble clic en un ítem de devolución, solicitar cantidad a devolver
        vista.getTblDevoluciones().setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                ItemDevolucion sel = (ItemDevolucion) vista.getTblDevoluciones().getSelectionModel().getSelectedItem();
                if (sel != null) {
                    TextInputDialog d = new TextInputDialog(String.valueOf(sel.getCantComprada()));
                    d.setTitle("Cantidad a Devolver");
                    d.setHeaderText("Producto: " + sel.getDescripcion() + " (Compradas: " + sel.getCantComprada() + ")");
                    d.setContentText("Piezas a devolver:");
                    d.showAndWait().ifPresent(cantStr -> {
                        try {
                            int c = Integer.parseInt(cantStr.trim());
                            if (c < 0 || c > sel.getCantComprada()) {
                                mostrarAlerta("Cantidad Inválida", "Rango excedido", "Debe ser entre 0 y " + sel.getCantComprada(), AlertType.WARNING);
                                return;
                            }
                            sel.setCantDevolver(c);
                            vista.getTblDevoluciones().refresh();
                            vista.getLblMensajeEstado().setText("Reembolso acumulado: " + formatearMoneda(servicioDevoluciones.calcularTotalReembolso()));
                        } catch (NumberFormatException ex) {
                            mostrarAlerta("Error", "Número Inválido", "Ingrese un entero.", AlertType.ERROR);
                        }
                    });
                }
            }
        });

        vista.getBtnProcesarDevolucion().setOnAction(e -> {
            String folioVenta = vista.getTxtFolioDevolucion().getText().trim();
            String motivo = vista.getCmbMotivoDevolucion().getValue();
            boolean reintegra = vista.getChkReintegrarStock().isSelected();

            try {
                application.modelo.Devolucion dev = servicioDevoluciones.procesarDevolucion(folioVenta, motivo, reintegra);
                servicioInventario.recargarInventario(false);
                actualizarAlertaStock();

                mostrarAlerta("Devolución Exitosa", "Nota de Crédito Generada: " + dev.getFolioDevolucion(),
                    "Reembolso autorizado al cliente: " + formatearMoneda(dev.getTotalReembolso()) + "\n" +
                    (reintegra ? "Las piezas han sido reintegradas al stock disponible." : "No se reintegró al stock."), AlertType.INFORMATION);

                vista.getTxtFolioDevolucion().clear();
                vista.getLblInfoTicketDevolucion().setText("Ticket no consultado");
                vista.getLblMensajeEstado().setText("Devolución " + dev.getFolioDevolucion() + " procesada.");
            } catch (IllegalArgumentException ex) {
                mostrarAlerta("Atención", "No se puede procesar", ex.getMessage(), AlertType.WARNING);
            }
        });
    }

    // Eventos de Reportes (JasperReports real + vista previa JavaFX + exportacion PDF)
    private void configurarEventosReportes() {
        vista.getCmbCategoriaReporte().setOnAction(e -> {
            cargarSubcategoriasReporte(vista.getCmbCategoriaReporte().getValue());
        });

        vista.getBtnVistaPreviaReporte().setOnAction(e -> generarVistaPreviaReporte());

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

        vista.getBtnExportarPDF().setOnAction(e -> exportarReporteAPDF());
    }

    private void cargarSubcategoriasReporte(String categoria) {
        if (vista.getCmbSubcategoriaReporte() == null) return;
        List<String> opciones = new ArrayList<>();
        opciones.add("Todas");
        opciones.addAll(servicioProductos.obtenerSubcategorias(categoria));
        vista.getCmbSubcategoriaReporte().setItems(FXCollections.observableArrayList(opciones));
        vista.getCmbSubcategoriaReporte().getSelectionModel().selectFirst();
    }

    private void generarVistaPreviaReporte() {
        String rep = vista.getCmbTipoReporte().getValue();
        LocalDate ini = vista.getDpFechaInicio().getValue();
        LocalDate fin = vista.getDpFechaFin().getValue();
        String cat = vista.getCmbCategoriaReporte().getValue();
        String sub = vista.getCmbSubcategoriaReporte() != null ? vista.getCmbSubcategoriaReporte().getValue() : "Todas";

        vista.getBtnVistaPreviaReporte().setDisable(true);
        vista.getBtnExportarPDF().setDisable(true);
        vista.getLblEstadoReporte().setText("Compilando y generando reporte con JasperReports...");

        Task<JasperPrint> tarea = new Task<>() {
            @Override
            protected JasperPrint call() throws Exception {
                return servicioReportes.compilarYLlenar(rep, ini, fin, cat, sub);
            }
        };

        tarea.setOnSucceeded(ev -> {
            ultimoJasperPrint = tarea.getValue();
            paginaActualReporte = 0;
            mostrarPaginaReporteActual();
            vista.getTxtDetallesReporte().setText(
                servicioReportes.construirResumenDetalles(rep, ini, fin, cat, sub, ultimoJasperPrint, ultimoPdfExportado)
            );
            int totalPags = (ultimoJasperPrint != null && ultimoJasperPrint.getPages() != null)
                ? ultimoJasperPrint.getPages().size() : 0;
            vista.getLblEstadoReporte().setText("Vista previa lista (" + totalPags + " pág.): " + rep);
            vista.getBtnVistaPreviaReporte().setDisable(false);
            vista.getBtnExportarPDF().setDisable(false);
        });

        tarea.setOnFailed(ev -> {
            Throwable err = tarea.getException();
            String msg = err != null ? err.getMessage() : "Error desconocido al generar el reporte.";
            vista.getLblEstadoReporte().setText("Error al generar reporte.");
            vista.getTxtDetallesReporte().setText("Error en JasperReports:\n" + msg);
            mostrarAlerta("Error de Reporte", "No se pudo compilar o llenar el reporte", msg, AlertType.ERROR);
            vista.getBtnVistaPreviaReporte().setDisable(false);
            vista.getBtnExportarPDF().setDisable(false);
        });

        Thread hilo = new Thread(tarea, "jasper-preview");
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
        int totalPags = ultimoJasperPrint.getPages().size();
        paginaActualReporte = Math.max(0, Math.min(paginaActualReporte, totalPags - 1));
        try {
            Image imgPagina = servicioReportes.renderizarPaginaJavaFX(ultimoJasperPrint, paginaActualReporte, zoomReporte);
            vista.getImgVistaPreviaReporte().setImage(imgPagina);
        } catch (Exception ex) {
            mostrarAlerta("Vista Previa", "Error al renderizar página", ex.getMessage(), AlertType.ERROR);
        }
        vista.getLblPaginacionReporte().setText("Página " + (paginaActualReporte + 1) + " de " + totalPags);
        vista.getBtnPaginaAnterior().setDisable(paginaActualReporte <= 0);
        vista.getBtnPaginaSiguiente().setDisable(paginaActualReporte >= totalPags - 1);
        vista.getBtnZoomMenos().setDisable(false);
        vista.getBtnZoomMas().setDisable(false);
    }

    private void exportarReporteAPDF() {
        String rep = vista.getCmbTipoReporte().getValue();
        LocalDate ini = vista.getDpFechaInicio().getValue();
        LocalDate fin = vista.getDpFechaFin().getValue();
        String cat = vista.getCmbCategoriaReporte().getValue();
        String sub = vista.getCmbSubcategoriaReporte() != null ? vista.getCmbSubcategoriaReporte().getValue() : "Todas";

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Exportar Reporte a PDF");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Documento PDF (*.pdf)", "*.pdf"));
        chooser.setInitialFileName(servicioReportes.sugerirNombrePdf(rep));

        File destino = chooser.showSaveDialog(vista.getBtnExportarPDF().getScene().getWindow());
        if (destino == null) return;
        if (!destino.getName().toLowerCase().endsWith(".pdf")) {
            destino = new File(destino.getParentFile(), destino.getName() + ".pdf");
        }
        final File archivoFinal = destino;

        vista.getBtnVistaPreviaReporte().setDisable(true);
        vista.getBtnExportarPDF().setDisable(true);
        vista.getLblEstadoReporte().setText("Exportando PDF con JasperReports...");

        Task<JasperPrint> tarea = new Task<>() {
            @Override
            protected JasperPrint call() throws Exception {
                JasperPrint print = servicioReportes.compilarYLlenar(rep, ini, fin, cat, sub);
                servicioReportes.exportarAPDF(print, archivoFinal);
                return print;
            }
        };

        tarea.setOnSucceeded(ev -> {
            ultimoJasperPrint = tarea.getValue();
            ultimoPdfExportado = archivoFinal;
            paginaActualReporte = 0;
            mostrarPaginaReporteActual();
            vista.getTxtDetallesReporte().setText(
                servicioReportes.construirResumenDetalles(rep, ini, fin, cat, sub, ultimoJasperPrint, ultimoPdfExportado)
            );
            vista.getLblEstadoReporte().setText("PDF exportado: " + archivoFinal.getName());
            mostrarAlerta("Exportación Exitosa", "Reporte PDF generado con JasperReports",
                "Archivo guardado en:\n" + archivoFinal.getAbsolutePath(), AlertType.INFORMATION);
            vista.getBtnVistaPreviaReporte().setDisable(false);
            vista.getBtnExportarPDF().setDisable(false);
        });

        tarea.setOnFailed(ev -> {
            Throwable err = tarea.getException();
            String msg = err != null ? err.getMessage() : "Error desconocido al exportar PDF.";
            vista.getLblEstadoReporte().setText("Error al exportar PDF.");
            mostrarAlerta("Error de Exportación", "No se pudo exportar el PDF", msg, AlertType.ERROR);
            vista.getBtnVistaPreviaReporte().setDisable(false);
            vista.getBtnExportarPDF().setDisable(false);
        });

        Thread hilo = new Thread(tarea, "jasper-export-pdf");
        hilo.setDaemon(true);
        hilo.start();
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
            String strPaga = vista.getTxtPagaCon().getText().trim();
            if (strPaga.isEmpty()) {
                vista.getLblCambio().setText(formatearMoneda(0.0));
                return;
            }
            double pagaCon = Double.parseDouble(strPaga);
            double total = servicioVentas.calcularTotal();
            double cambio = Math.max(0.0, pagaCon - total);
            vista.getLblCambio().setText(formatearMoneda(cambio));
        } catch (NumberFormatException e) {
            vista.getLblCambio().setText(formatearMoneda(0.0));
        }
    }

    private void actualizarAlertaStock() {
        int criticos = servicioInventario.obtenerCantidadProductosCriticos();
        if (criticos > 0) {
            vista.getLblAlertaStock().setText("[!] Alerta: " + criticos + " producto(s) con stock crítico");
        } else {
            vista.getLblAlertaStock().setText("");
        }
    }

    private void agregarServicioRapido(String codigo, String nombre, double precio) {
        int cant = 1;
        try {
            String txt = vista.getTxtCantidad().getText().trim();
            if (!txt.isEmpty()) cant = Math.max(1, Integer.parseInt(txt));
        } catch (NumberFormatException ignored) {
        }
        String msg = servicioVentas.agregarServicioRapido(codigo, nombre, precio, cant);
        vista.getTxtCantidad().setText("1");
        vista.getTblProductos().refresh();
        recalcularTotalesVenta();
        vista.getLblMensajeEstado().setText(msg);
        vista.getTxtCodigoBarras().requestFocus();
    }

    private void cargarSubcategoriasFiltro(String categoria) {
        if (vista.getCmbFiltroSubcategoria() == null) return;
        List<String> opciones = new ArrayList<>();
        opciones.add("Todas");
        opciones.addAll(servicioProductos.obtenerSubcategorias(categoria));
        vista.getCmbFiltroSubcategoria().setItems(FXCollections.observableArrayList(opciones));
        vista.getCmbFiltroSubcategoria().getSelectionModel().selectFirst();
    }

    private void aplicarFiltroCatalogo(boolean actualizarMensaje) {
        String busqueda = vista.getTxtBuscarCatalogo().getText();
        String cat = vista.getCmbFiltroCategoria().getValue();
        String sub = vista.getCmbFiltroSubcategoria() != null ? vista.getCmbFiltroSubcategoria().getValue() : null;
        servicioProductos.filtrar(busqueda, cat, sub);
        actualizarContadorCatalogo();
        if (actualizarMensaje) {
            vista.getLblMensajeEstado().setText("Filtro aplicado: " + servicioProductos.getListaProductos().size() + " productos encontrados.");
        }
    }

    private void actualizarVistaPreviaProducto(Producto p) {
        if (vista.getImgProductoPreview() == null) return;
        if (p == null) {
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

        vista.getLblPreviewNombre().setText(p.getNombre());
        vista.getLblPreviewCategoria().setText(p.getCategoria() + " · " + p.getSubcategoria());
        vista.getLblPreviewCodigo().setText("Código: " + p.getCodigo());
        vista.getLblPreviewPrecio().setText(formatearMoneda(p.getPrecio()));
        vista.getLblPreviewStock().setText("Existencias: " + p.getStock() + " (Mín: " + p.getStockMinimo() + ")");

        String ruta = p.getImagen();
        vista.getLblPreviewImagenRuta().setText("Imagen: " + (ruta != null && !ruta.isEmpty() ? ruta : "Sin asignar"));

        Image img = cargarImagenProducto(ruta);
        vista.getImgProductoPreview().setImage(img);
        vista.getLblPreviewSinImagen().setVisible(img == null);
    }

    private Image cargarImagenProducto(String ruta) {
        if (ruta == null || ruta.trim().isEmpty()) return null;
        try {
            File archivo = new File(ruta);
            if (!archivo.exists()) archivo = new File("imagenes", ruta);
            if (archivo.exists() && archivo.isFile()) {
                Image img = new Image(archivo.toURI().toString(), 182, 146, true, true);
                if (!img.isError()) return img;
            }
            URL recurso = getClass().getResource("/application/vista/imagenes/" + ruta);
            if (recurso != null) {
                Image img = new Image(recurso.toExternalForm(), 182, 146, true, true);
                if (!img.isError()) return img;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void actualizarContadorCatalogo() {
        int total = servicioProductos.getListaProductos().size();
        vista.getLblTotalProductosRegistrados().setText(total + " productos");
    }

    private void limpiarCamposVenta() {
        vista.getTxtCodigoBarras().clear();
        vista.getTxtCantidad().setText("1");
        vista.getTxtPagaCon().clear();
        vista.getLblCambio().setText(formatearMoneda(0.0));
        vista.getTxtCodigoBarras().requestFocus();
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
