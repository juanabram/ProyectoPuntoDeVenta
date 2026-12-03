package application.controlador;

import application.modelo.ItemDevolucion;
import application.modelo.ItemVenta;
import application.modelo.MovimientoInventario;
import application.modelo.Producto;
<<<<<<< HEAD
import application.modelo.ia.SugerenciaReabastecimiento;
=======
>>>>>>> 65c6be271f5caa14788110a5128a3a4fd70cf717
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Separator;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
<<<<<<< HEAD
import javafx.scene.layout.HBox;
=======
>>>>>>> 65c6be271f5caa14788110a5128a3a4fd70cf717

// Referencias FXML fuertemente tipadas de los controles de la ventana principal
public class VistaControlador {

    // Menu superior
    @FXML private MenuItem menuNuevaVenta;
    @FXML private MenuItem menuCancelarVenta;
    @FXML private MenuItem menuSalir;
    @FXML private MenuItem menuAtajos;
    @FXML private MenuItem menuAcercaDe;

    // Encabezado
    @FXML private Label lblSesion;
    @FXML private Label lblFechaHora;

    // Pestanas
    @FXML private TabPane tabPanePrincipal;
    @FXML private Tab tabVentas;
    @FXML private Tab tabProductos;
    @FXML private Tab tabInventario;
    @FXML private Tab tabDevoluciones;
    @FXML private Tab tabReportes;
<<<<<<< HEAD
    @FXML private Tab tabAsistenteIA;
=======
>>>>>>> 65c6be271f5caa14788110a5128a3a4fd70cf717

    // Ventas
    @FXML private TextField txtCodigoBarras;
    @FXML private TextField txtCantidad;
    @FXML private Button btnAgregar;
    @FXML private Button btnBuscar;
    @FXML private Button btnSrvCopiaBN;
    @FXML private Button btnSrvImpresionColor;
    @FXML private Button btnSrvEngargolado;
    @FXML private Button btnSrvEnmicado;

    @FXML private TableView<ItemVenta> tblProductos;
    @FXML private TableColumn<ItemVenta, Integer> colNumero;
    @FXML private TableColumn<ItemVenta, String> colCodigo;
    @FXML private TableColumn<ItemVenta, String> colDescripcion;
    @FXML private TableColumn<ItemVenta, Double> colPrecio;
    @FXML private TableColumn<ItemVenta, Integer> colCantidad;
    @FXML private TableColumn<ItemVenta, Double> colDescuento;
    @FXML private TableColumn<ItemVenta, Double> colImporte;

    @FXML private Button btnEliminarArticulo;
    @FXML private Button btnModificarCantidad;
    @FXML private Button btnAplicarDescuento;
    @FXML private Button btnCancelarVenta;

    @FXML private Label lblNumArticulos;
    @FXML private Label lblSubtotal;
    @FXML private Label lblDescuento;
    @FXML private Label lblIva;
    @FXML private Label lblTotal;

    @FXML private ComboBox<String> cmbMetodoPago;
    @FXML private TextField txtPagaCon;
    @FXML private Label lblCambio;
    @FXML private CheckBox chkTicket;
    @FXML private Button btnCobrar;

    // Productos y categorias
    @FXML private TextField txtBuscarCatalogo;
    @FXML private ComboBox<String> cmbFiltroCategoria;
    @FXML private ComboBox<String> cmbFiltroSubcategoria;
    @FXML private Button btnFiltrarProductos;
    @FXML private Button btnRecargarCatalogo;
    @FXML private ImageView imgProductoPreview;
    @FXML private Label lblPreviewSinImagen;
    @FXML private Label lblPreviewNombre;
    @FXML private Label lblPreviewCategoria;
    @FXML private Label lblPreviewCodigo;
    @FXML private Label lblPreviewPrecio;
    @FXML private Label lblPreviewStock;
    @FXML private Label lblPreviewImagenRuta;

    @FXML private TableView<Producto> tblCatalogoProductos;
    @FXML private TableColumn<Producto, String> colCatCodigo;
    @FXML private TableColumn<Producto, String> colCatNombre;
    @FXML private TableColumn<Producto, String> colCatCategoria;
    @FXML private TableColumn<Producto, String> colCatSubcategoria;
    @FXML private TableColumn<Producto, Double> colCatPrecio;
    @FXML private TableColumn<Producto, Integer> colCatStock;
    @FXML private TableColumn<Producto, Integer> colCatStockMin;
    @FXML private TableColumn<Producto, String> colCatEstado;

    @FXML private Button btnNuevoProducto;
    @FXML private Button btnModificarProducto;
    @FXML private Button btnBajaLogicaProducto;
    @FXML private Button btnAdministrarCategorias;
    @FXML private Button btnAdministrarImagenes;
    @FXML private Label lblTotalProductosRegistrados;

    // Inventario
    @FXML private ComboBox<String> cmbFiltroInventario;
    @FXML private CheckBox chkSoloBajoStock;
    @FXML private Button btnRefrescarInventario;

    @FXML private TableView<MovimientoInventario> tblInventario;
    @FXML private TableColumn<MovimientoInventario, String> colInvCodigo;
    @FXML private TableColumn<MovimientoInventario, String> colInvProducto;
    @FXML private TableColumn<MovimientoInventario, String> colInvCategoria;
    @FXML private TableColumn<MovimientoInventario, Integer> colInvExistencias;
    @FXML private TableColumn<MovimientoInventario, Integer> colInvStockMinimo;
    @FXML private TableColumn<MovimientoInventario, String> colInvEstado;
    @FXML private TableColumn<MovimientoInventario, String> colInvUltimoMovimiento;

    @FXML private Button btnEntradaStock;
    @FXML private Button btnSalidaStock;
    @FXML private Button btnAjusteStock;
    @FXML private Button btnGenerarReporteStock;

    // Devoluciones
    @FXML private TextField txtFolioDevolucion;
    @FXML private Button btnBuscarTicketDevolucion;
    @FXML private Label lblInfoTicketDevolucion;

    @FXML private TableView<ItemDevolucion> tblDevoluciones;
    @FXML private TableColumn<ItemDevolucion, String> colDevCodigo;
    @FXML private TableColumn<ItemDevolucion, String> colDevDescripcion;
    @FXML private TableColumn<ItemDevolucion, Double> colDevPrecio;
    @FXML private TableColumn<ItemDevolucion, Integer> colDevCantComprada;
    @FXML private TableColumn<ItemDevolucion, Integer> colDevCantDevolver;
    @FXML private TableColumn<ItemDevolucion, Double> colDevSubtotalReembolso;

    @FXML private ComboBox<String> cmbMotivoDevolucion;
    @FXML private CheckBox chkReintegrarStock;
    @FXML private Button btnProcesarDevolucion;

    // Reportes
    @FXML private ComboBox<String> cmbTipoReporte;
    @FXML private DatePicker dpFechaInicio;
    @FXML private DatePicker dpFechaFin;
    @FXML private ComboBox<String> cmbCategoriaReporte;
    @FXML private ComboBox<String> cmbSubcategoriaReporte;
    @FXML private Button btnVistaPreviaReporte;
    @FXML private Button btnExportarPDF;
<<<<<<< HEAD
    @FXML private Button btnAnalizarReporteIA;
=======
>>>>>>> 65c6be271f5caa14788110a5128a3a4fd70cf717
    @FXML private Button btnPaginaAnterior;
    @FXML private Button btnPaginaSiguiente;
    @FXML private Label lblPaginacionReporte;
    @FXML private Button btnZoomMenos;
    @FXML private Button btnZoomMas;
    @FXML private ImageView imgVistaPreviaReporte;
    @FXML private Label lblEstadoReporte;
    @FXML private TextArea txtDetallesReporte;

<<<<<<< HEAD
    // Ventas: recomendaciones IA del carrito
    @FXML private HBox boxRecomendacionIA;
    @FXML private Label lblRecomendacionIA;
    @FXML private HBox contenedorChipsIA;

    // Asistente IA
    @FXML private Label lblEstadoIA;
    @FXML private Button btnAnalizarInventarioIA;
    @FXML private TableView<SugerenciaReabastecimiento> tblReabastecimiento;
    @FXML private TableColumn<SugerenciaReabastecimiento, String> colRebCodigo;
    @FXML private TableColumn<SugerenciaReabastecimiento, String> colRebProducto;
    @FXML private TableColumn<SugerenciaReabastecimiento, Integer> colRebStock;
    @FXML private TableColumn<SugerenciaReabastecimiento, Integer> colRebMinimo;
    @FXML private TableColumn<SugerenciaReabastecimiento, String> colRebVentaDia;
    @FXML private TableColumn<SugerenciaReabastecimiento, Integer> colRebSugerido;
    @FXML private TableColumn<SugerenciaReabastecimiento, String> colRebPrioridad;
    @FXML private Button btnGenerarDiagnosticoIA;
    @FXML private TextArea txtResumenIA;
    @FXML private Button btnChipResurtirIA;
    @FXML private Button btnChipMasVendidoIA;
    @FXML private Button btnChipResumenVentasIA;
    @FXML private TextArea txtChatHistorialIA;
    @FXML private TextField txtPreguntaIA;
    @FXML private Button btnConsultarIA;

=======
>>>>>>> 65c6be271f5caa14788110a5128a3a4fd70cf717
    // Barra inferior
    @FXML private Label lblAlertaStock;
    @FXML private Separator sepAlertaStock;
    @FXML private Label lblMensajeEstado;

    // Getters

    public MenuItem getMenuNuevaVenta() { return menuNuevaVenta; }
    public MenuItem getMenuCancelarVenta() { return menuCancelarVenta; }
    public MenuItem getMenuSalir() { return menuSalir; }
    public MenuItem getMenuAtajos() { return menuAtajos; }
    public MenuItem getMenuAcercaDe() { return menuAcercaDe; }

    public Label getLblSesion() { return lblSesion; }
    public Label getLblFechaHora() { return lblFechaHora; }

    public TabPane getTabPanePrincipal() { return tabPanePrincipal; }
    public Tab getTabVentas() { return tabVentas; }
    public Tab getTabProductos() { return tabProductos; }
    public Tab getTabInventario() { return tabInventario; }
    public Tab getTabDevoluciones() { return tabDevoluciones; }
    public Tab getTabReportes() { return tabReportes; }

    // Ventas
    public TextField getTxtCodigoBarras() { return txtCodigoBarras; }
    public TextField getTxtCantidad() { return txtCantidad; }
    public Button getBtnAgregar() { return btnAgregar; }
    public Button getBtnBuscar() { return btnBuscar; }
    public Button getBtnSrvCopiaBN() { return btnSrvCopiaBN; }
    public Button getBtnSrvImpresionColor() { return btnSrvImpresionColor; }
    public Button getBtnSrvEngargolado() { return btnSrvEngargolado; }
    public Button getBtnSrvEnmicado() { return btnSrvEnmicado; }

    public TableView<ItemVenta> getTblProductos() { return tblProductos; }
    public TableColumn<ItemVenta, Integer> getColNumero() { return colNumero; }
    public TableColumn<ItemVenta, String> getColCodigo() { return colCodigo; }
    public TableColumn<ItemVenta, String> getColDescripcion() { return colDescripcion; }
    public TableColumn<ItemVenta, Double> getColPrecio() { return colPrecio; }
    public TableColumn<ItemVenta, Integer> getColCantidad() { return colCantidad; }
    public TableColumn<ItemVenta, Double> getColDescuento() { return colDescuento; }
    public TableColumn<ItemVenta, Double> getColImporte() { return colImporte; }

    public Button getBtnEliminarArticulo() { return btnEliminarArticulo; }
    public Button getBtnModificarCantidad() { return btnModificarCantidad; }
    public Button getBtnAplicarDescuento() { return btnAplicarDescuento; }
    public Button getBtnCancelarVenta() { return btnCancelarVenta; }

    public Label getLblNumArticulos() { return lblNumArticulos; }
    public Label getLblSubtotal() { return lblSubtotal; }
    public Label getLblDescuento() { return lblDescuento; }
    public Label getLblIva() { return lblIva; }
    public Label getLblTotal() { return lblTotal; }

    public ComboBox<String> getCmbMetodoPago() { return cmbMetodoPago; }
    public TextField getTxtPagaCon() { return txtPagaCon; }
    public Label getLblCambio() { return lblCambio; }
    public CheckBox getChkTicket() { return chkTicket; }
    public Button getBtnCobrar() { return btnCobrar; }

    // Productos
    public TextField getTxtBuscarCatalogo() { return txtBuscarCatalogo; }
    public ComboBox<String> getCmbFiltroCategoria() { return cmbFiltroCategoria; }
    public ComboBox<String> getCmbFiltroSubcategoria() { return cmbFiltroSubcategoria; }
    public Button getBtnFiltrarProductos() { return btnFiltrarProductos; }
    public Button getBtnRecargarCatalogo() { return btnRecargarCatalogo; }
    public ImageView getImgProductoPreview() { return imgProductoPreview; }
    public Label getLblPreviewSinImagen() { return lblPreviewSinImagen; }
    public Label getLblPreviewNombre() { return lblPreviewNombre; }
    public Label getLblPreviewCategoria() { return lblPreviewCategoria; }
    public Label getLblPreviewCodigo() { return lblPreviewCodigo; }
    public Label getLblPreviewPrecio() { return lblPreviewPrecio; }
    public Label getLblPreviewStock() { return lblPreviewStock; }
    public Label getLblPreviewImagenRuta() { return lblPreviewImagenRuta; }

    public TableView<Producto> getTblCatalogoProductos() { return tblCatalogoProductos; }
    public TableColumn<Producto, String> getColCatCodigo() { return colCatCodigo; }
    public TableColumn<Producto, String> getColCatNombre() { return colCatNombre; }
    public TableColumn<Producto, String> getColCatCategoria() { return colCatCategoria; }
    public TableColumn<Producto, String> getColCatSubcategoria() { return colCatSubcategoria; }
    public TableColumn<Producto, Double> getColCatPrecio() { return colCatPrecio; }
    public TableColumn<Producto, Integer> getColCatStock() { return colCatStock; }
    public TableColumn<Producto, Integer> getColCatStockMin() { return colCatStockMin; }
    public TableColumn<Producto, String> getColCatEstado() { return colCatEstado; }

    public Button getBtnNuevoProducto() { return btnNuevoProducto; }
    public Button getBtnModificarProducto() { return btnModificarProducto; }
    public Button getBtnBajaLogicaProducto() { return btnBajaLogicaProducto; }
    public Button getBtnAdministrarCategorias() { return btnAdministrarCategorias; }
    public Button getBtnAdministrarImagenes() { return btnAdministrarImagenes; }
    public Label getLblTotalProductosRegistrados() { return lblTotalProductosRegistrados; }

    // Inventario
    public ComboBox<String> getCmbFiltroInventario() { return cmbFiltroInventario; }
    public CheckBox getChkSoloBajoStock() { return chkSoloBajoStock; }
    public Button getBtnRefrescarInventario() { return btnRefrescarInventario; }

    public TableView<MovimientoInventario> getTblInventario() { return tblInventario; }
    public TableColumn<MovimientoInventario, String> getColInvCodigo() { return colInvCodigo; }
    public TableColumn<MovimientoInventario, String> getColInvProducto() { return colInvProducto; }
    public TableColumn<MovimientoInventario, String> getColInvCategoria() { return colInvCategoria; }
    public TableColumn<MovimientoInventario, Integer> getColInvExistencias() { return colInvExistencias; }
    public TableColumn<MovimientoInventario, Integer> getColInvStockMinimo() { return colInvStockMinimo; }
    public TableColumn<MovimientoInventario, String> getColInvEstado() { return colInvEstado; }
    public TableColumn<MovimientoInventario, String> getColInvUltimoMovimiento() { return colInvUltimoMovimiento; }

    public Button getBtnEntradaStock() { return btnEntradaStock; }
    public Button getBtnSalidaStock() { return btnSalidaStock; }
    public Button getBtnAjusteStock() { return btnAjusteStock; }
    public Button getBtnGenerarReporteStock() { return btnGenerarReporteStock; }

    // Devoluciones
    public TextField getTxtFolioDevolucion() { return txtFolioDevolucion; }
    public Button getBtnBuscarTicketDevolucion() { return btnBuscarTicketDevolucion; }
    public Label getLblInfoTicketDevolucion() { return lblInfoTicketDevolucion; }

    public TableView<ItemDevolucion> getTblDevoluciones() { return tblDevoluciones; }
    public TableColumn<ItemDevolucion, String> getColDevCodigo() { return colDevCodigo; }
    public TableColumn<ItemDevolucion, String> getColDevDescripcion() { return colDevDescripcion; }
    public TableColumn<ItemDevolucion, Double> getColDevPrecio() { return colDevPrecio; }
    public TableColumn<ItemDevolucion, Integer> getColDevCantComprada() { return colDevCantComprada; }
    public TableColumn<ItemDevolucion, Integer> getColDevCantDevolver() { return colDevCantDevolver; }
    public TableColumn<ItemDevolucion, Double> getColDevSubtotalReembolso() { return colDevSubtotalReembolso; }

    public ComboBox<String> getCmbMotivoDevolucion() { return cmbMotivoDevolucion; }
    public CheckBox getChkReintegrarStock() { return chkReintegrarStock; }
    public Button getBtnProcesarDevolucion() { return btnProcesarDevolucion; }

    // Reportes
    public ComboBox<String> getCmbTipoReporte() { return cmbTipoReporte; }
    public DatePicker getDpFechaInicio() { return dpFechaInicio; }
    public DatePicker getDpFechaFin() { return dpFechaFin; }
    public ComboBox<String> getCmbCategoriaReporte() { return cmbCategoriaReporte; }
    public ComboBox<String> getCmbSubcategoriaReporte() { return cmbSubcategoriaReporte; }
    public Button getBtnVistaPreviaReporte() { return btnVistaPreviaReporte; }
    public Button getBtnExportarPDF() { return btnExportarPDF; }
<<<<<<< HEAD
    public Button getBtnAnalizarReporteIA() { return btnAnalizarReporteIA; }
=======
>>>>>>> 65c6be271f5caa14788110a5128a3a4fd70cf717
    public Button getBtnPaginaAnterior() { return btnPaginaAnterior; }
    public Button getBtnPaginaSiguiente() { return btnPaginaSiguiente; }
    public Label getLblPaginacionReporte() { return lblPaginacionReporte; }
    public Button getBtnZoomMenos() { return btnZoomMenos; }
    public Button getBtnZoomMas() { return btnZoomMas; }
    public ImageView getImgVistaPreviaReporte() { return imgVistaPreviaReporte; }
    public Label getLblEstadoReporte() { return lblEstadoReporte; }
    public TextArea getTxtDetallesReporte() { return txtDetallesReporte; }

<<<<<<< HEAD
    // Ventas: recomendaciones IA
    public HBox getBoxRecomendacionIA() { return boxRecomendacionIA; }
    public Label getLblRecomendacionIA() { return lblRecomendacionIA; }
    public HBox getContenedorChipsIA() { return contenedorChipsIA; }

    // Asistente IA
    public Tab getTabAsistenteIA() { return tabAsistenteIA; }
    public Label getLblEstadoIA() { return lblEstadoIA; }
    public Button getBtnAnalizarInventarioIA() { return btnAnalizarInventarioIA; }
    public TableView<SugerenciaReabastecimiento> getTblReabastecimiento() { return tblReabastecimiento; }
    public TableColumn<SugerenciaReabastecimiento, String> getColRebCodigo() { return colRebCodigo; }
    public TableColumn<SugerenciaReabastecimiento, String> getColRebProducto() { return colRebProducto; }
    public TableColumn<SugerenciaReabastecimiento, Integer> getColRebStock() { return colRebStock; }
    public TableColumn<SugerenciaReabastecimiento, Integer> getColRebMinimo() { return colRebMinimo; }
    public TableColumn<SugerenciaReabastecimiento, String> getColRebVentaDia() { return colRebVentaDia; }
    public TableColumn<SugerenciaReabastecimiento, Integer> getColRebSugerido() { return colRebSugerido; }
    public TableColumn<SugerenciaReabastecimiento, String> getColRebPrioridad() { return colRebPrioridad; }
    public Button getBtnGenerarDiagnosticoIA() { return btnGenerarDiagnosticoIA; }
    public TextArea getTxtResumenIA() { return txtResumenIA; }
    public Button getBtnChipResurtirIA() { return btnChipResurtirIA; }
    public Button getBtnChipMasVendidoIA() { return btnChipMasVendidoIA; }
    public Button getBtnChipResumenVentasIA() { return btnChipResumenVentasIA; }
    public TextArea getTxtChatHistorialIA() { return txtChatHistorialIA; }
    public TextField getTxtPreguntaIA() { return txtPreguntaIA; }
    public Button getBtnConsultarIA() { return btnConsultarIA; }

=======
>>>>>>> 65c6be271f5caa14788110a5128a3a4fd70cf717
    // Barra inferior
    public Label getLblAlertaStock() { return lblAlertaStock; }
    public Separator getSepAlertaStock() { return sepAlertaStock; }
    public Label getLblMensajeEstado() { return lblMensajeEstado; }
}
