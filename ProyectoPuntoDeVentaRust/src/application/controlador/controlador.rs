use std::path::PathBuf;
use std::sync::{Arc, Mutex};

use chrono::Local;
use serde::{Deserialize, Serialize};

use super::controlador_ia::{CeldaTabla, ControladorIA, FilaTabla};
use super::vista_controlador::VistaControlador;
use crate::application::modelo::datos::RepositorioDatos;
use crate::application::modelo::ia::{ClienteOllama, ServicioInteligenciaNegocio};
use crate::application::modelo::item_devolucion::ItemDevolucion;
use crate::application::modelo::item_venta::ItemVenta;
use crate::application::modelo::producto::Producto;
use crate::application::modelo::reporte::{
    IReporte, ParametrosReporte, ReporteJasper, ResultadoReporte, CATALOGO_REPORTES,
};
use crate::application::modelo::servicio::{
    ServicioDevoluciones, ServicioInventario, ServicioProductos, ServicioVentas,
};
use crate::application::modelo::venta::Venta;

// Eventos hacia el bucle principal de la ventana desktop (tao + wry).
#[derive(Debug, Clone)]
pub enum UserEvent {
    EjecutarJs(String),
    RelojTick(String),
    Salir,
}

// Abstraccion desacoplada para enviar scripts JS al WebView o capturarlos en pruebas.
pub trait UiDispatcher: Send + Sync {
    fn ejecutar_js(&self, script: String);
    fn solicitar_salir(&self);
}

#[derive(Debug, Deserialize)]
pub struct EventoIpc {
    #[serde(rename = "type")]
    pub tipo: String,
    pub id: Option<String>,
    pub value: Option<serde_json::Value>,
    pub checked: Option<bool>,
    pub text: Option<String>,
    pub codigo: Option<String>,
    pub cantidad: Option<serde_json::Value>,
    #[serde(rename = "rowKey")]
    pub row_key: Option<String>,
    #[serde(rename = "rowIndex")]
    pub row_index: Option<usize>,
    pub index: Option<usize>,
    pub key: Option<String>,
    #[serde(rename = "metodoPago")]
    pub metodo_pago: Option<String>,
    #[serde(rename = "pagaCon")]
    pub paga_con: Option<String>,
    pub ticket: Option<bool>,
    pub pregunta: Option<String>,
    pub producto: Option<Producto>,
    #[serde(rename = "tipo")]
    pub mov_tipo: Option<String>,
    pub motivo: Option<String>,
    pub accion: Option<String>,
    pub nombre: Option<String>,
    #[serde(rename = "idCat")]
    pub id_cat: Option<i32>,
    pub titulo: Option<String>,
    pub texto: Option<String>,
}

#[derive(Serialize)]
struct OpcionSelect {
    value: String,
    label: String,
}

struct EstadoPos {
    carrito: Vec<ItemVenta>,
    carrito_sel_idx: Option<usize>,
    prod_sel_codigo: Option<String>,
    inv_sel_codigo: Option<String>,
    dev_venta: Option<Venta>,
    dev_items: Vec<ItemDevolucion>,
    reporte_actual: Option<ResultadoReporte>,
    filtro_cat_texto: String,
    filtro_cat_categoria: String,
    filtro_cat_subcategoria: String,
    filtro_inv_opcion: String,
    filtro_inv_bajo_stock: bool,
    rpt_clave: String,
    rpt_fecha_ini: String,
    rpt_fecha_fin: String,
    rpt_cat: String,
    rpt_sub: String,
    dev_motivo: String,
    dev_reintegrar: bool,
}

impl Default for EstadoPos {
    fn default() -> Self {
        let hoy = Local::now().format("%Y-%m-%d").to_string();
        let ini_mes = Local::now().format("%Y-%m-01").to_string();
        Self {
            carrito: Vec::new(),
            carrito_sel_idx: None,
            prod_sel_codigo: None,
            inv_sel_codigo: None,
            dev_venta: None,
            dev_items: Vec::new(),
            reporte_actual: None,
            filtro_cat_texto: String::new(),
            filtro_cat_categoria: "Todas las categorías".to_string(),
            filtro_cat_subcategoria: "Todas".to_string(),
            filtro_inv_opcion: "Todas las existencias".to_string(),
            filtro_inv_bajo_stock: false,
            rpt_clave: "inv_general".to_string(),
            rpt_fecha_ini: ini_mes,
            rpt_fecha_fin: hoy,
            rpt_cat: "Todas las categorías".to_string(),
            rpt_sub: "Todas".to_string(),
            dev_motivo: "Producto defectuoso".to_string(),
            dev_reintegrar: true,
        }
    }
}

// Controlador principal de la aplicacion Punto de Venta (coordina vistas XML y servicios Rust).
pub struct Controlador {
    repo: Arc<RepositorioDatos>,
    srv_ventas: Arc<ServicioVentas>,
    srv_productos: Arc<ServicioProductos>,
    srv_inventario: Arc<ServicioInventario>,
    srv_devoluciones: Arc<ServicioDevoluciones>,
    jasper: Arc<ReporteJasper>,
    vista: VistaControlador,
    ctrl_ia: ControladorIA,
    ui: Arc<dyn UiDispatcher>,
    raiz_proyecto: PathBuf,
    estado: Mutex<EstadoPos>,
}

impl Controlador {
    pub fn new(
        repo: Arc<RepositorioDatos>,
        ids_xml: Vec<String>,
        raiz_proyecto: impl Into<PathBuf>,
        ui: Arc<dyn UiDispatcher>,
    ) -> Self {
        let raiz = raiz_proyecto.into();
        let srv_ventas = Arc::new(ServicioVentas::new(Arc::clone(&repo)));
        let srv_productos = Arc::new(ServicioProductos::new(Arc::clone(&repo), &raiz));
        let srv_inventario = Arc::new(ServicioInventario::new(Arc::clone(&repo)));
        let srv_devoluciones = Arc::new(ServicioDevoluciones::new(Arc::clone(&repo)));
        let ollama = Arc::new(ClienteOllama::new());
        let srv_ia = Arc::new(ServicioInteligenciaNegocio::new(Arc::clone(&repo), ollama));
        let jasper = Arc::new(ReporteJasper::new(Arc::clone(&repo), &raiz));
        let ctrl_ia = ControladorIA::new(srv_ia, Arc::clone(&ui));
        let vista = VistaControlador::new(ids_xml);

        Self {
            repo,
            srv_ventas,
            srv_productos,
            srv_inventario,
            srv_devoluciones,
            jasper,
            vista,
            ctrl_ia,
            ui,
            raiz_proyecto: raiz,
            estado: Mutex::new(EstadoPos::default()),
        }
    }

    pub fn verificar_vista_xml(&self) -> Vec<&'static str> {
        self.vista.verificar_controles_principales()
    }

    pub fn manejar_mensaje_raw(&self, raw: &str) {
        let Ok(ev) = serde_json::from_str::<EventoIpc>(raw) else {
            return;
        };
        self.manejar_evento(ev);
    }

    pub fn manejar_evento(&self, ev: EventoIpc) {
        match ev.tipo.as_str() {
            "ready" => self.inicializar_interfaz(),
            "menu" => {
                let id = ev.id.as_deref().unwrap_or("");
                match id {
                    "menuNuevaVenta" => self.accion_nueva_venta(),
                    "menuCancelarVenta" => self.accion_cancelar_venta(),
                    "menuSalir" => self.ui.solicitar_salir(),
                    "menuAtajos" => self.mostrar_ayuda_atajos(),
                    "menuAcercaDe" => self.mostrar_acerca_de(),
                    _ => {}
                }
            }
            "tabChanged" => {
                let id = ev.id.as_deref().unwrap_or("tabVentas");
                let title = ev.text.as_deref().unwrap_or("Ventas");
                let _ = title;
                let msg = match id {
                    "tabVentas" => "Pestaña activa: Caja / Ventas",
                    "tabProductos" => "Pestaña activa: Catálogo de Productos",
                    "tabInventario" => "Pestaña activa: Control de Inventario",
                    "tabDevoluciones" => "Pestaña activa: Devoluciones y Reembolsos",
                    "tabReportes" => "Pestaña activa: Reportes Jasper / PDF",
                    "tabAsistenteIA" => "Pestaña activa: Asistente Inteligente IA",
                    _ => "Pestaña activa",
                };
                self.ui
                    .ejecutar_js(VistaControlador::js_set_text("lblMensajeEstado", msg));
                if id == "tabProductos" {
                    self.refrescar_tabla_catalogo();
                } else if id == "tabInventario" {
                    self.refrescar_tabla_inventario();
                } else if id == "tabAsistenteIA" {
                    self.ctrl_ia.actualizar_estado_ia_async();
                }
            }
            "click" => {
                let id = ev.id.as_deref().unwrap_or("");
                self.manejar_click(id, &ev);
            }
            "enter" => {
                let id = ev.id.as_deref().unwrap_or("");
                match id {
                    "txtCodigoBarras" | "txtCantidad" => self.accion_agregar_producto(&ev),
                    "txtBuscarCatalogo" => {
                        if let Some(v) = val_as_string(&ev.value) {
                            self.estado.lock().unwrap().filtro_cat_texto = v;
                        }
                        self.refrescar_tabla_catalogo();
                    }
                    "txtFolioDevolucion" => {
                        let folio = val_as_string(&ev.value).unwrap_or_default();
                        self.buscar_ticket_devolucion(&folio);
                    }
                    "txtPreguntaIA" => {
                        let preg = val_as_string(&ev.value).unwrap_or_default();
                        self.ctrl_ia.enviar_consulta_chat_async(preg);
                    }
                    _ => {}
                }
            }
            "change" => self.manejar_change(&ev),
            "tableSelect" => self.manejar_seleccion_tabla(&ev),
            "tableDblClick" => self.manejar_doble_click_tabla(&ev),
            "shortcut" => self.manejar_atajo(ev.key.as_deref().unwrap_or("")),
            "agregarChipIA" | "agregarDesdeModalF2" => {
                if let Some(cod) = ev.codigo {
                    self.agregar_codigo_al_carrito(&cod, 1);
                }
            }
            "aplicarCantidad" => {
                if let (Some(idx), Some(val)) = (ev.index, val_as_f64(&ev.value)) {
                    let mut st = self.estado.lock().unwrap();
                    match self
                        .srv_ventas
                        .modificar_cantidad(&mut st.carrito, idx, val.round() as i32)
                    {
                        Ok(()) => {
                            drop(st);
                            self.refrescar_carrito();
                        }
                        Err(e) => {
                            self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err"));
                        }
                    }
                }
            }
            "aplicarDescuento" => {
                if let (Some(idx), Some(val)) = (ev.index, val_as_f64(&ev.value)) {
                    let mut st = self.estado.lock().unwrap();
                    match self.srv_ventas.aplicar_descuento(&mut st.carrito, idx, val) {
                        Ok(()) => {
                            drop(st);
                            self.refrescar_carrito();
                        }
                        Err(e) => {
                            self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err"));
                        }
                    }
                }
            }
            "guardarProducto" => {
                if let Some(prod) = ev.producto {
                    match self.srv_productos.guardar_producto(prod) {
                        Ok(guardado) => {
                            {
                                let mut st = self.estado.lock().unwrap();
                                st.prod_sel_codigo = Some(guardado.codigo.clone());
                            }
                            self.refrescar_tabla_catalogo();
                            self.refrescar_tabla_inventario();
                            self.refrescar_alerta_stock_barra();
                            self.actualizar_preview_producto(&guardado);
                            self.ui.ejecutar_js(VistaControlador::js_toast(
                                &format!("Producto {} guardado correctamente.", guardado.codigo),
                                "ok",
                            ));
                        }
                        Err(e) => self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err")),
                    }
                }
            }
            "confirmarMovimiento" => {
                let cod = ev.codigo.unwrap_or_default();
                let tipo = ev.mov_tipo.unwrap_or_else(|| "Entrada".to_string());
                let cant = val_as_f64(&ev.cantidad)
                    .or_else(|| val_as_f64(&ev.value))
                    .map(|v| v.round() as i32)
                    .unwrap_or(0);
                let motivo = ev.motivo.unwrap_or_default();
                self.procesar_movimiento_modal((cod, tipo, cant, motivo));
            }
            "devQty" => {
                let cod = ev.codigo.unwrap_or_default();
                let cant = val_as_f64(&ev.value).map(|v| v.round() as i32).unwrap_or(0);
                self.actualizar_cantidad_devolucion(&cod, cant);
            }
            "catAccion" => self.manejar_accion_categorias(&ev),
            "guardarTxt" => {
                let titulo = ev.titulo.as_deref().unwrap_or("documento");
                let texto = ev.texto.as_deref().unwrap_or("");
                self.guardar_documento_con_dialogo(titulo, texto);
            }
            _ => {}
        }
    }

    pub fn inicializar_interfaz(&self) {
        let hora = Local::now().format("%d/%m/%Y %H:%M:%S").to_string();
        let mut scripts = Vec::new();
        scripts.push(VistaControlador::js_set_text("lblSesion", "Sesión: Cajero Principal"));
        scripts.push(VistaControlador::js_set_text("lblFechaHora", &hora));
        scripts.push(VistaControlador::js_set_value(
            "txtChatHistorialIA",
            &self.ctrl_ia.historial_inicial(),
        ));

        let metodos = ["Efectivo", "Tarjeta Débito", "Tarjeta Crédito", "Transferencia"];
        scripts.push(VistaControlador::js_set_select_options(
            "cmbMetodoPago",
            &metodos,
            Some("Efectivo"),
        ));

        let motivos = [
            "Producto defectuoso",
            "Error del cliente",
            "Cambio por otro artículo",
            "Pieza incompleta",
            "Otro",
        ];
        scripts.push(VistaControlador::js_set_select_options(
            "cmbMotivoDevolucion",
            &motivos,
            Some("Producto defectuoso"),
        ));

        let tipos_rpt: Vec<OpcionSelect> = CATALOGO_REPORTES
            .iter()
            .map(|(k, v)| OpcionSelect {
                value: (*k).to_string(),
                label: (*v).to_string(),
            })
            .collect();
        scripts.push(VistaControlador::js_set_select_options(
            "cmbTipoReporte",
            &tipos_rpt,
            Some("inv_general"),
        ));

        let st = self.estado.lock().unwrap();
        scripts.push(VistaControlador::js_set_value("dpFechaInicio", &st.rpt_fecha_ini));
        scripts.push(VistaControlador::js_set_value("dpFechaFin", &st.rpt_fecha_fin));
        drop(st);

        scripts.push(VistaControlador::js_focus("txtCodigoBarras"));
        self.ui.ejecutar_js(scripts.join("\n"));

        self.cargar_combos_categorias();
        self.refrescar_carrito();
        self.refrescar_tabla_catalogo();
        self.refrescar_tabla_inventario();
        self.refrescar_alerta_stock_barra();
        self.ctrl_ia.actualizar_estado_ia_async();
        self.ctrl_ia.analizar_abastecimiento_async();
    }

    fn cargar_combos_categorias(&self) {
        let cats = self.srv_productos.listar_categorias().unwrap_or_default();
        let mut opts_cat = vec!["Todas las categorías".to_string()];
        for c in &cats {
            opts_cat.push(c.nombre.clone());
        }
        let mut opts_inv = vec![
            "Todas las existencias".to_string(),
            "Solo bajo stock".to_string(),
            "Sin stock".to_string(),
        ];
        for c in &cats {
            opts_inv.push(c.nombre.clone());
        }

        let subs = vec!["Todas".to_string()];
        let scripts = [
            VistaControlador::js_set_select_options(
                "cmbFiltroCategoria",
                &opts_cat,
                Some("Todas las categorías"),
            ),
            VistaControlador::js_set_select_options("cmbFiltroSubcategoria", &subs, Some("Todas")),
            VistaControlador::js_set_select_options(
                "cmbCategoriaReporte",
                &opts_cat,
                Some("Todas las categorías"),
            ),
            VistaControlador::js_set_select_options("cmbSubcategoriaReporte", &subs, Some("Todas")),
            VistaControlador::js_set_select_options(
                "cmbFiltroInventario",
                &opts_inv,
                Some("Todas las existencias"),
            ),
        ];
        self.ui.ejecutar_js(scripts.join("\n"));
    }

    fn actualizar_combo_subcategorias(&self, cat_nombre: &str, target_combo: &str) {
        let mut opts = vec!["Todas".to_string()];
        if let Ok(cats) = self.srv_productos.listar_categorias() {
            if let Some(c) = cats.into_iter().find(|x| x.nombre.eq_ignore_ascii_case(cat_nombre)) {
                opts.extend(c.subcategorias);
            }
        }
        self.ui
            .ejecutar_js(VistaControlador::js_set_select_options(target_combo, &opts, Some("Todas")));
    }

    fn manejar_click(&self, id: &str, ev: &EventoIpc) {
        match id {
            "btnAgregar" => self.accion_agregar_producto(ev),
            "btnBuscar" => self.abrir_modal_busqueda_f2(),
            "btnSrvCopiaBN" => self.agregar_servicio_rapido("SRV-COPIA-BN", "Copia Blanco y Negro", 1.50),
            "btnSrvImpresionColor" => self.agregar_servicio_rapido("SRV-IMP-COLOR", "Impresión a Color", 5.00),
            "btnSrvEngargolado" => self.agregar_servicio_rapido("SRV-ENGARG", "Engargolado Espiral", 35.00),
            "btnSrvEnmicado" => self.agregar_servicio_rapido("SRV-ENMIC", "Enmicado Térmico", 15.00),
            "btnEliminarArticulo" => self.accion_eliminar_articulo(),
            "btnModificarCantidad" => self.accion_abrir_modal_cantidad(),
            "btnAplicarDescuento" => self.accion_abrir_modal_descuento(),
            "btnCancelarVenta" => self.accion_cancelar_venta(),
            "btnCobrar" => self.accion_cobrar(ev),
            "btnFiltrarProductos" => self.refrescar_tabla_catalogo(),
            "btnRecargarCatalogo" => {
                {
                    let mut st = self.estado.lock().unwrap();
                    st.filtro_cat_texto.clear();
                    st.filtro_cat_categoria = "Todas las categorías".to_string();
                    st.filtro_cat_subcategoria = "Todas".to_string();
                }
                self.ui.ejecutar_js(format!(
                    "{}{}",
                    VistaControlador::js_set_value("txtBuscarCatalogo", ""),
                    VistaControlador::js_set_value("cmbFiltroCategoria", "Todas las categorías")
                ));
                self.actualizar_combo_subcategorias("", "cmbFiltroSubcategoria");
                self.refrescar_tabla_catalogo();
            }
            "btnNuevoProducto" => self.abrir_modal_producto(false),
            "btnModificarProducto" => self.abrir_modal_producto(true),
            "btnBajaLogicaProducto" => self.accion_baja_logica(),
            "btnAdministrarCategorias" => self.abrir_modal_categorias(),
            "btnAdministrarImagenes" => self.accion_cambiar_imagen_producto(),
            "btnRefrescarInventario" => self.refrescar_tabla_inventario(),
            "btnEntradaStock" => self.abrir_modal_movimiento("Entrada"),
            "btnSalidaStock" => self.abrir_modal_movimiento("Salida"),
            "btnAjusteStock" => self.abrir_modal_movimiento("Ajuste"),
            "btnGenerarReporteStock" => self.accion_reporte_rapido_stock(),
            "btnBuscarTicketDevolucion" => {
                // JS change sincroniza, o tomamos value si se envio
                let folio = val_as_string(&ev.value).unwrap_or_default();
                if !folio.is_empty() {
                    self.buscar_ticket_devolucion(&folio);
                } else {
                    self.ui.ejecutar_js(
                        "window.ipc.postMessage(JSON.stringify({type:'enter',id:'txtFolioDevolucion',value:document.getElementById('txtFolioDevolucion').value}));"
                            .to_string(),
                    );
                }
            }
            "btnProcesarDevolucion" => self.accion_procesar_devolucion(),
            "btnVistaPreviaReporte" => self.generar_vista_previa_reporte(),
            "btnExportarPDF" => self.accion_exportar_pdf(),
            "btnAnalizarReporteIA" => self.accion_analizar_reporte_ia(),
            "btnPaginaAnterior" => self.ui.ejecutar_js("window.posUI.moveReportPage(-1);".into()),
            "btnPaginaSiguiente" => self.ui.ejecutar_js("window.posUI.moveReportPage(1);".into()),
            "btnZoomMenos" => self.ui.ejecutar_js("window.posUI.zoomReport(-0.15);".into()),
            "btnZoomMas" => self.ui.ejecutar_js("window.posUI.zoomReport(0.15);".into()),
            "btnAnalizarInventarioIA" => self.ctrl_ia.analizar_abastecimiento_async(),
            "btnGenerarDiagnosticoIA" => self.ctrl_ia.generar_diagnostico_async(),
            "btnChipResurtirIA" => {
                self.ctrl_ia
                    .enviar_consulta_chat_async("¿Qué productos urge resurtir hoy?".into());
            }
            "btnChipMasVendidoIA" => {
                self.ctrl_ia
                    .enviar_consulta_chat_async("¿Cuál es el producto más vendido?".into());
            }
            "btnChipResumenVentasIA" => {
                self.ctrl_ia
                    .enviar_consulta_chat_async("Dame un resumen general de ventas y devoluciones".into());
            }
            "btnConsultarIA" => {
                let preg = ev.pregunta.clone().unwrap_or_default();
                self.ctrl_ia.enviar_consulta_chat_async(preg);
            }
            _ => {}
        }
    }

    fn manejar_change(&self, ev: &EventoIpc) {
        let id = ev.id.as_deref().unwrap_or("");
        let val = val_as_string(&ev.value).unwrap_or_default();
        match id {
            "txtBuscarCatalogo" => {
                self.estado.lock().unwrap().filtro_cat_texto = val;
                self.refrescar_tabla_catalogo();
            }
            "cmbFiltroCategoria" => {
                {
                    let mut st = self.estado.lock().unwrap();
                    st.filtro_cat_categoria = val.clone();
                    st.filtro_cat_subcategoria = "Todas".to_string();
                }
                self.actualizar_combo_subcategorias(&val, "cmbFiltroSubcategoria");
                self.refrescar_tabla_catalogo();
            }
            "cmbFiltroSubcategoria" => {
                self.estado.lock().unwrap().filtro_cat_subcategoria = val;
                self.refrescar_tabla_catalogo();
            }
            "cmbFiltroInventario" => {
                self.estado.lock().unwrap().filtro_inv_opcion = val;
                self.refrescar_tabla_inventario();
            }
            "chkSoloBajoStock" => {
                self.estado.lock().unwrap().filtro_inv_bajo_stock = ev.checked.unwrap_or(false);
                self.refrescar_tabla_inventario();
            }
            "cmbTipoReporte" => self.estado.lock().unwrap().rpt_clave = val,
            "dpFechaInicio" => self.estado.lock().unwrap().rpt_fecha_ini = val,
            "dpFechaFin" => self.estado.lock().unwrap().rpt_fecha_fin = val,
            "cmbCategoriaReporte" => {
                {
                    let mut st = self.estado.lock().unwrap();
                    st.rpt_cat = val.clone();
                    st.rpt_sub = "Todas".to_string();
                }
                self.actualizar_combo_subcategorias(&val, "cmbSubcategoriaReporte");
            }
            "cmbSubcategoriaReporte" => self.estado.lock().unwrap().rpt_sub = val,
            "cmbMotivoDevolucion" => self.estado.lock().unwrap().dev_motivo = val,
            "chkReintegrarStock" => {
                self.estado.lock().unwrap().dev_reintegrar = ev.checked.unwrap_or(true);
            }
            _ => {}
        }
    }

    fn manejar_seleccion_tabla(&self, ev: &EventoIpc) {
        let id = ev.id.as_deref().unwrap_or("");
        let key = ev.row_key.as_deref().unwrap_or("");
        match id {
            "tblProductos" => {
                self.estado.lock().unwrap().carrito_sel_idx = ev.row_index;
            }
            "tblCatalogoProductos" => {
                self.estado.lock().unwrap().prod_sel_codigo = Some(key.to_string());
                if let Ok(Some(prod)) = self.srv_productos.buscar_por_codigo(key) {
                    self.actualizar_preview_producto(&prod);
                }
            }
            "tblInventario" => {
                self.estado.lock().unwrap().inv_sel_codigo = Some(key.to_string());
            }
            _ => {}
        }
    }

    fn manejar_doble_click_tabla(&self, ev: &EventoIpc) {
        let id = ev.id.as_deref().unwrap_or("");
        let key = ev.row_key.as_deref().unwrap_or("");
        match id {
            "tblCatalogoProductos" => {
                self.estado.lock().unwrap().prod_sel_codigo = Some(key.to_string());
                self.abrir_modal_producto(true);
            }
            "tblReabastecimiento" => {
                self.estado.lock().unwrap().inv_sel_codigo = Some(key.to_string());
                self.abrir_modal_movimiento("Entrada");
            }
            _ => {}
        }
    }

    fn manejar_atajo(&self, key: &str) {
        match key {
            "F1" => self.mostrar_ayuda_atajos(),
            "F2" => self.abrir_modal_busqueda_f2(),
            "F4" => self.accion_abrir_modal_cantidad(),
            "F12" => {
                self.ui.ejecutar_js(
                    "window.ipc.postMessage(JSON.stringify({type:'click',id:'btnCobrar',metodoPago:document.getElementById('cmbMetodoPago').value,pagaCon:document.getElementById('txtPagaCon').value,ticket:document.getElementById('chkTicket').checked}));".to_string(),
                );
            }
            "Delete" => self.accion_eliminar_articulo(),
            "Escape" => self.accion_cancelar_venta(),
            "Ctrl+N" => self.accion_nueva_venta(),
            _ => {}
        }
    }

    // ==================== VENTAS ====================

    fn accion_agregar_producto(&self, ev: &EventoIpc) {
        let codigo = ev
            .codigo
            .as_deref()
            .or_else(|| val_as_string_ref(&ev.value))
            .unwrap_or("")
            .trim()
            .to_string();
        if codigo.is_empty() {
            self.abrir_modal_busqueda_f2();
            return;
        }
        let cant = val_as_f64(&ev.cantidad)
            .map(|v| v.round() as i32)
            .unwrap_or(1)
            .max(1);
        self.agregar_codigo_al_carrito(&codigo, cant);
    }

    fn agregar_codigo_al_carrito(&self, codigo_o_texto: &str, cantidad: i32) {
        match self.srv_ventas.buscar_producto(codigo_o_texto) {
            Ok(Some(prod)) => {
                let mut st = self.estado.lock().unwrap();
                match self
                    .srv_ventas
                    .agregar_producto_carrito(&mut st.carrito, &prod, cantidad)
                {
                    Ok(idx) => {
                        st.carrito_sel_idx = Some(idx);
                        drop(st);
                        self.ui.ejecutar_js(format!(
                            "{}{}{}",
                            VistaControlador::js_set_value("txtCodigoBarras", ""),
                            VistaControlador::js_set_value("txtCantidad", "1"),
                            VistaControlador::js_focus("txtCodigoBarras")
                        ));
                        self.refrescar_carrito();
                    }
                    Err(err) => self.ui.ejecutar_js(VistaControlador::js_toast(&err, "err")),
                }
            }
            Ok(None) => {
                // Buscar coincidencia parcial
                let matches = self
                    .srv_productos
                    .buscar(codigo_o_texto, None, None, true)
                    .unwrap_or_default();
                if matches.len() == 1 {
                    let unico = &matches[0];
                    self.agregar_codigo_al_carrito(&unico.codigo, cantidad);
                } else if !matches.is_empty() {
                    let modal = serde_json::json!({
                        "kind": "buscarF2",
                        "title": format!("Coincidencias para '{}'", codigo_o_texto),
                        "productos": matches,
                    });
                    self.ui.ejecutar_js(VistaControlador::js_open_modal(&modal));
                } else {
                    self.ui.ejecutar_js(VistaControlador::js_toast(
                        &format!("No se encontró producto '{codigo_o_texto}'."),
                        "warn",
                    ));
                }
            }
            Err(e) => self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err")),
        }
    }

    fn agregar_servicio_rapido(&self, codigo: &str, desc: &str, precio: f64) {
        let mut st = self.estado.lock().unwrap();
        if let Ok(idx) = self
            .srv_ventas
            .agregar_servicio_rapido(&mut st.carrito, codigo, desc, precio, 1)
        {
            st.carrito_sel_idx = Some(idx);
            drop(st);
            self.refrescar_carrito();
        }
    }

    fn accion_eliminar_articulo(&self) {
        let mut st = self.estado.lock().unwrap();
        let Some(idx) = st.carrito_sel_idx else {
            self.ui.ejecutar_js(VistaControlador::js_toast(
                "Seleccione un artículo de la tabla para quitar.",
                "warn",
            ));
            return;
        };
        if let Err(e) = self.srv_ventas.eliminar_item(&mut st.carrito, idx) {
            self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err"));
            return;
        }
        st.carrito_sel_idx = if st.carrito.is_empty() {
            None
        } else {
            Some(idx.min(st.carrito.len() - 1))
        };
        drop(st);
        self.refrescar_carrito();
    }

    fn accion_abrir_modal_cantidad(&self) {
        let st = self.estado.lock().unwrap();
        let Some(idx) = st.carrito_sel_idx.filter(|i| *i < st.carrito.len()) else {
            self.ui.ejecutar_js(VistaControlador::js_toast(
                "Seleccione un artículo del carrito para cambiar su cantidad.",
                "warn",
            ));
            return;
        };
        let item = &st.carrito[idx];
        let spec = serde_json::json!({
            "kind": "promptNumber",
            "title": "Modificar Cantidad",
            "label": format!("Nueva cantidad para '{}':", item.descripcion),
            "value": item.cantidad,
            "step": "1",
            "action": "aplicarCantidad",
            "index": idx,
        });
        self.ui.ejecutar_js(VistaControlador::js_open_modal(&spec));
    }

    fn accion_abrir_modal_descuento(&self) {
        let st = self.estado.lock().unwrap();
        let Some(idx) = st.carrito_sel_idx.filter(|i| *i < st.carrito.len()) else {
            self.ui.ejecutar_js(VistaControlador::js_toast(
                "Seleccione un artículo del carrito para aplicar descuento.",
                "warn",
            ));
            return;
        };
        let item = &st.carrito[idx];
        let spec = serde_json::json!({
            "kind": "promptNumber",
            "title": "Aplicar Descuento ($)",
            "label": format!("Descuento en pesos para '{}':", item.descripcion),
            "value": item.descuento,
            "step": "0.50",
            "action": "aplicarDescuento",
            "index": idx,
        });
        self.ui.ejecutar_js(VistaControlador::js_open_modal(&spec));
    }

    fn accion_nueva_venta(&self) {
        self.accion_cancelar_venta();
        self.ui.ejecutar_js(format!(
            "{}{}",
            VistaControlador::js_select_tab("tabVentas"),
            VistaControlador::js_focus("txtCodigoBarras")
        ));
    }

    fn accion_cancelar_venta(&self) {
        {
            let mut st = self.estado.lock().unwrap();
            st.carrito.clear();
            st.carrito_sel_idx = None;
        }
        self.ui.ejecutar_js(format!(
            "{}{}{}",
            VistaControlador::js_set_value("txtPagaCon", ""),
            VistaControlador::js_set_text("lblCambio", "$ 0.00"),
            VistaControlador::js_focus("txtCodigoBarras")
        ));
        self.refrescar_carrito();
    }

    fn accion_cobrar(&self, ev: &EventoIpc) {
        let carrito_snapshot = self.estado.lock().unwrap().carrito.clone();
        if carrito_snapshot.is_empty() {
            self.ui.ejecutar_js(VistaControlador::js_toast(
                "Agregue al menos un artículo antes de cobrar.",
                "warn",
            ));
            return;
        }
        let metodo = ev
            .metodo_pago
            .clone()
            .unwrap_or_else(|| "Efectivo".to_string());
        let paga_con: f64 = ev
            .paga_con
            .as_deref()
            .unwrap_or("0")
            .trim()
            .replace(',', ".")
            .parse()
            .unwrap_or(0.0);
        let imprimir_ticket = ev.ticket.unwrap_or(true);

        match self
            .srv_ventas
            .liquidar_venta(&carrito_snapshot, "Cajero Principal", &metodo, paga_con)
        {
            Ok(venta) => {
                {
                    let mut st = self.estado.lock().unwrap();
                    st.carrito.clear();
                    st.carrito_sel_idx = None;
                }
                self.refrescar_carrito();
                self.refrescar_tabla_catalogo();
                self.refrescar_tabla_inventario();
                self.refrescar_alerta_stock_barra();

                let mut extra_js = format!(
                    "{}{}{}{}",
                    VistaControlador::js_set_value("txtPagaCon", ""),
                    VistaControlador::js_set_text("lblCambio", &format!("$ {:.2}", venta.cambio)),
                    VistaControlador::js_focus("txtCodigoBarras"),
                    VistaControlador::js_toast(
                        &format!("Venta {} cobrada por ${:.2}", venta.folio, venta.total),
                        "ok"
                    )
                );

                if imprimir_ticket {
                    let ticket_txt = self.srv_ventas.generar_ticket_texto(&venta);
                    let spec = serde_json::json!({
                        "kind": "documento",
                        "title": format!("Ticket {}", venta.folio),
                        "texto": ticket_txt,
                    });
                    extra_js.push_str(&VistaControlador::js_open_modal(&spec));
                }
                self.ui.ejecutar_js(extra_js);
            }
            Err(err) => self.ui.ejecutar_js(VistaControlador::js_toast(&err, "err")),
        }
    }

    fn refrescar_carrito(&self) {
        let st = self.estado.lock().unwrap();
        let tot = self.srv_ventas.calcular_totales(&st.carrito);
        let filas: Vec<FilaTabla> = st
            .carrito
            .iter()
            .map(|i| FilaTabla {
                key: i.codigo.clone(),
                cells: vec![
                    CeldaTabla::num(i.numero.to_string()),
                    CeldaTabla::texto(&i.codigo),
                    CeldaTabla::texto(&i.descripcion),
                    CeldaTabla::num(format!("${:.2}", i.precio)),
                    CeldaTabla::num(i.cantidad.to_string()),
                    CeldaTabla::num(format!("${:.2}", i.descuento)),
                    CeldaTabla::num(format!("${:.2}", i.importe)),
                ],
            })
            .collect();
        let sel_key = st
            .carrito_sel_idx
            .and_then(|idx| st.carrito.get(idx))
            .map(|i| i.codigo.clone());
        let carrito_para_ia = st.carrito.clone();
        drop(st);

        let js = format!(
            "{}{}{}{}{}{}{}",
            VistaControlador::js_set_table_rows(
                "tblProductos",
                &filas,
                sel_key.as_deref(),
                "Escanea un código o presiona F2 para agregar artículos"
            ),
            VistaControlador::js_set_text("lblNumArticulos", &tot.num_articulos.to_string()),
            VistaControlador::js_set_text("lblSubtotal", &format!("$ {:.2}", tot.subtotal)),
            VistaControlador::js_set_text("lblDescuento", &format!("$ {:.2}", tot.descuento_total)),
            VistaControlador::js_set_text("lblIva", &format!("$ {:.2}", tot.iva)),
            VistaControlador::js_set_text("lblTotal", &format!("$ {:.2}", tot.total)),
            VistaControlador::js_set_total(tot.total)
        );
        self.ui.ejecutar_js(js);
        self.ctrl_ia.recomendar_carrito_async(carrito_para_ia);
    }

    fn abrir_modal_busqueda_f2(&self) {
        let prods = self.srv_productos.listar_activos().unwrap_or_default();
        let spec = serde_json::json!({
            "kind": "buscarF2",
            "title": "Buscar Producto en Catálogo (F2)",
            "productos": prods,
        });
        self.ui.ejecutar_js(VistaControlador::js_open_modal(&spec));
    }

    // ==================== PRODUCTOS Y CATEGORIAS ====================

    fn refrescar_tabla_catalogo(&self) {
        let (filtro, cat, sub, sel) = {
            let st = self.estado.lock().unwrap();
            (
                st.filtro_cat_texto.clone(),
                st.filtro_cat_categoria.clone(),
                st.filtro_cat_subcategoria.clone(),
                st.prod_sel_codigo.clone(),
            )
        };
        let prods = self
            .srv_productos
            .buscar(&filtro, Some(&cat), Some(&sub), false)
            .unwrap_or_default();
        let count = prods.len();
        let filas: Vec<FilaTabla> = prods
            .iter()
            .map(|p| {
                let badge = if p.estado.eq_ignore_ascii_case("Activo") {
                    "badge-estable"
                } else {
                    "badge-inactivo"
                };
                FilaTabla {
                    key: p.codigo.clone(),
                    cells: vec![
                        CeldaTabla::texto(&p.codigo),
                        CeldaTabla::texto(&p.nombre),
                        CeldaTabla::texto(&p.categoria),
                        CeldaTabla::texto(&p.subcategoria),
                        CeldaTabla::num(format!("${:.2}", p.precio)),
                        CeldaTabla::num(p.stock.to_string()),
                        CeldaTabla::num(p.stock_minimo.to_string()),
                        CeldaTabla::badge(&p.estado, badge),
                    ],
                }
            })
            .collect();

        let js = format!(
            "{}{}",
            VistaControlador::js_set_table_rows(
                "tblCatalogoProductos",
                &filas,
                sel.as_deref(),
                "No se encontraron productos con los filtros actuales"
            ),
            VistaControlador::js_set_text(
                "lblTotalProductosRegistrados",
                &format!("{count} producto(s)")
            )
        );
        self.ui.ejecutar_js(js);
    }

    fn actualizar_preview_producto(&self, prod: &Producto) {
        let url_img = self.srv_productos.url_imagen_web(prod);
        let js = format!(
            "{}{}{}{}{}{}{}",
            VistaControlador::js_set_image("imgProductoPreview", &url_img),
            VistaControlador::js_set_text("lblPreviewNombre", &prod.nombre),
            VistaControlador::js_set_text(
                "lblPreviewCategoria",
                &format!("{} · {}", prod.categoria, prod.subcategoria)
            ),
            VistaControlador::js_set_text("lblPreviewCodigo", &format!("Código: {}", prod.codigo)),
            VistaControlador::js_set_text("lblPreviewPrecio", &format!("${:.2}", prod.precio)),
            VistaControlador::js_set_text(
                "lblPreviewStock",
                &format!("Existencias: {} (Mín: {})", prod.stock, prod.stock_minimo)
            ),
            VistaControlador::js_set_text("lblPreviewImagenRuta", &format!("Imagen: {}", prod.imagen))
        );
        self.ui.ejecutar_js(js);
    }

    fn abrir_modal_producto(&self, edicion: bool) {
        let cats = self.srv_productos.listar_categorias().unwrap_or_default();
        let prod_opt = if edicion {
            let sel = self.estado.lock().unwrap().prod_sel_codigo.clone();
            let Some(cod) = sel else {
                self.ui.ejecutar_js(VistaControlador::js_toast(
                    "Seleccione un producto de la tabla para modificar.",
                    "warn",
                ));
                return;
            };
            self.srv_productos.buscar_por_codigo(&cod).ok().flatten()
        } else {
            None
        };
        let sug_cod = self.srv_productos.siguiente_codigo(false).unwrap_or_else(|_| "PAP-0401".into());
        let spec = serde_json::json!({
            "kind": "producto",
            "title": if edicion { "Modificar Producto" } else { "Nuevo Producto" },
            "edicion": edicion,
            "producto": prod_opt,
            "codigoSugerido": sug_cod,
            "categorias": cats,
        });
        self.ui.ejecutar_js(VistaControlador::js_open_modal(&spec));
    }

    fn accion_baja_logica(&self) {
        let Some(cod) = self.estado.lock().unwrap().prod_sel_codigo.clone() else {
            self.ui.ejecutar_js(VistaControlador::js_toast(
                "Seleccione un producto del catálogo.",
                "warn",
            ));
            return;
        };
        match self.srv_productos.dar_baja_logica(&cod) {
            Ok(nuevo_est) => {
                self.refrescar_tabla_catalogo();
                self.refrescar_alerta_stock_barra();
                self.ui.ejecutar_js(VistaControlador::js_toast(
                    &format!("Estado de {cod} actualizado a {nuevo_est}."),
                    "ok",
                ));
            }
            Err(e) => self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err")),
        }
    }

    fn abrir_modal_categorias(&self) {
        let cats = self.srv_productos.listar_categorias().unwrap_or_default();
        let spec = serde_json::json!({
            "kind": "categorias",
            "title": "Administrar Categorías y Subcategorías",
            "categorias": cats,
        });
        self.ui.ejecutar_js(VistaControlador::js_open_modal(&spec));
    }

    fn manejar_accion_categorias(&self, ev: &EventoIpc) {
        let acc = ev.accion.as_deref().unwrap_or("");
        let nom = ev.nombre.as_deref().unwrap_or("");
        let id = ev.id.as_deref().and_then(|s| s.parse::<i32>().ok()).or(ev.id_cat).unwrap_or(0);
        let res = match acc {
            "agregarCat" => self.srv_productos.agregar_categoria(nom, "").map(|_| "Categoría agregada.".to_string()),
            "renombrarCat" => self.srv_productos.actualizar_categoria(id, nom, "").map(|_| "Categoría renombrada.".to_string()),
            "eliminarCat" => self.srv_productos.eliminar_categoria(id).map(|_| "Categoría eliminada.".to_string()),
            "agregarSub" => {
                let id_c = ev.id_cat.unwrap_or(0);
                self.srv_productos.agregar_subcategoria(id_c, nom).map(|_| "Subcategoría agregada.".to_string())
            }
            "eliminarSub" => {
                let id_c = ev.id_cat.unwrap_or(0);
                let subs = self.srv_productos.listar_subcategorias(Some(id_c)).unwrap_or_default();
                if let Some(sub) = subs.into_iter().find(|s| s.nombre.eq_ignore_ascii_case(nom)) {
                    self.srv_productos.eliminar_subcategoria(sub.id).map(|_| "Subcategoría eliminada.".to_string())
                } else {
                    Err("Seleccione una subcategoría para eliminar.".to_string())
                }
            }
            _ => Err("Acción de categoría desconocida".to_string()),
        };
        match res {
            Ok(msg) => {
                self.cargar_combos_categorias();
                self.refrescar_tabla_catalogo();
                self.ui.ejecutar_js(VistaControlador::js_toast(&msg, "ok"));
                self.abrir_modal_categorias();
            }
            Err(e) => self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err")),
        }
    }

    fn accion_cambiar_imagen_producto(&self) {
        let Some(cod) = self.estado.lock().unwrap().prod_sel_codigo.clone() else {
            self.ui.ejecutar_js(VistaControlador::js_toast(
                "Seleccione un producto primero para asignarle imagen.",
                "warn",
            ));
            return;
        };
        let archivo = rfd::FileDialog::new()
            .set_title(&format!("Seleccionar imagen para {cod}"))
            .add_filter("Imágenes", &["png", "jpg", "jpeg", "webp"])
            .set_directory(&self.raiz_proyecto.join("imagenes"))
            .pick_file();
        let Some(ruta) = archivo else {
            return;
        };
        match self.srv_productos.importar_imagen_producto(&cod, &ruta) {
            Ok(_) => {
                if let Ok(Some(prod)) = self.srv_productos.buscar_por_codigo(&cod) {
                    self.actualizar_preview_producto(&prod);
                }
                self.ui.ejecutar_js(VistaControlador::js_toast(
                    &format!("Imagen actualizada para {cod}."),
                    "ok",
                ));
            }
            Err(e) => self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err")),
        }
    }

    // ==================== INVENTARIO ====================

    fn refrescar_tabla_inventario(&self) {
        let (opc, bajo, sel) = {
            let st = self.estado.lock().unwrap();
            (
                st.filtro_inv_opcion.clone(),
                st.filtro_inv_bajo_stock,
                st.inv_sel_codigo.clone(),
            )
        };
        let items = self
            .srv_inventario
            .listar_inventario(Some(&opc), bajo)
            .unwrap_or_default();
        let filas: Vec<FilaTabla> = items
            .into_iter()
            .map(|m| {
                let badge = if m.existencias <= 0 {
                    "badge-urgente"
                } else if m.existencias <= m.stock_minimo {
                    "badge-pronto"
                } else {
                    "badge-estable"
                };
                FilaTabla {
                    key: m.codigo.clone(),
                    cells: vec![
                        CeldaTabla::texto(m.codigo),
                        CeldaTabla::texto(m.producto),
                        CeldaTabla::texto(m.categoria),
                        CeldaTabla::num(m.existencias.to_string()),
                        CeldaTabla::num(m.stock_minimo.to_string()),
                        CeldaTabla::badge(m.estado_alerta, badge),
                        CeldaTabla::texto(m.ultimo_movimiento),
                    ],
                }
            })
            .collect();

        self.ui.ejecutar_js(VistaControlador::js_set_table_rows(
            "tblInventario",
            &filas,
            sel.as_deref(),
            "Sin registros de inventario para el filtro aplicado",
        ));
    }

    fn refrescar_alerta_stock_barra(&self) {
        if let Ok((crit, agot)) = self.srv_inventario.contar_alertas_stock() {
            let total = crit + agot;
            let (vis, txt) = if total == 0 {
                (false, String::new())
            } else {
                (true, format!("⚠ {total} artículo(s) con bajo stock ({agot} agotados)"))
            };
            let js = format!(
                "{}{}{}",
                VistaControlador::js_set_text("lblAlertaStock", &txt),
                VistaControlador::js_set_visible("lblAlertaStock", vis),
                VistaControlador::js_set_visible("sepAlertaStock", vis)
            );
            self.ui.ejecutar_js(js);
        }
    }

    fn abrir_modal_movimiento(&self, tipo: &str) {
        let Some(cod) = self.estado.lock().unwrap().inv_sel_codigo.clone() else {
            self.ui.ejecutar_js(VistaControlador::js_toast(
                "Seleccione un producto de la tabla de inventario.",
                "warn",
            ));
            return;
        };
        let Ok(Some(prod)) = self.srv_productos.buscar_por_codigo(&cod) else {
            return;
        };
        let spec = serde_json::json!({
            "kind": "movimiento",
            "title": format!("{tipo} de Stock"),
            "tipo": tipo,
            "codigo": prod.codigo,
            "nombre": prod.nombre,
            "stockActual": prod.stock,
        });
        self.ui.ejecutar_js(VistaControlador::js_open_modal(&spec));
    }

    fn procesar_movimiento_modal(&self, args: (String, String, i32, String)) {
        let (cod, tipo, cantidad, motivo) = args;
        match self
            .srv_inventario
            .aplicar_movimiento(&cod, &tipo, cantidad, &motivo)
        {
            Ok(_) => {
                self.refrescar_tabla_inventario();
                self.refrescar_tabla_catalogo();
                self.refrescar_alerta_stock_barra();
                self.ui.ejecutar_js(VistaControlador::js_toast(
                    &format!("Movimiento '{tipo}' aplicado a {cod}."),
                    "ok",
                ));
            }
            Err(e) => self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err")),
        }
    }

    fn accion_reporte_rapido_stock(&self) {
        match self.srv_inventario.generar_reporte_stock_texto() {
            Ok(txt) => {
                let spec = serde_json::json!({
                    "kind": "documento",
                    "title": "Reporte Rápido de Existencias",
                    "texto": txt,
                });
                self.ui.ejecutar_js(VistaControlador::js_open_modal(&spec));
            }
            Err(e) => self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err")),
        }
    }

    // ==================== DEVOLUCIONES ====================

    fn buscar_ticket_devolucion(&self, folio: &str) {
        match self.srv_devoluciones.buscar_ticket_para_devolucion(folio) {
            Ok((venta, items)) => {
                let info = format!(
                    "Ticket {} | {} | Total: ${:.2} | Cajero: {}",
                    venta.folio,
                    venta.fecha_hora.format("%d/%m/%Y %H:%M"),
                    venta.total,
                    venta.cajero
                );
                {
                    let mut st = self.estado.lock().unwrap();
                    st.dev_venta = Some(venta);
                    st.dev_items = items;
                }
                self.ui.ejecutar_js(VistaControlador::js_set_text(
                    "lblInfoTicketDevolucion",
                    &info,
                ));
                self.refrescar_tabla_devoluciones();
            }
            Err(e) => {
                self.ui.ejecutar_js(format!(
                    "{}{}",
                    VistaControlador::js_set_text("lblInfoTicketDevolucion", "Ticket no encontrado"),
                    VistaControlador::js_toast(&e, "warn")
                ));
            }
        }
    }

    fn actualizar_cantidad_devolucion(&self, codigo: &str, cant: i32) {
        {
            let mut st = self.estado.lock().unwrap();
            if let Some(it) = st
                .dev_items
                .iter_mut()
                .find(|i| i.codigo.eq_ignore_ascii_case(codigo))
            {
                let clamped = cant.clamp(0, it.cant_disponible);
                it.set_cant_devolver(clamped);
            }
        }
        self.refrescar_tabla_devoluciones();
    }

    fn refrescar_tabla_devoluciones(&self) {
        let st = self.estado.lock().unwrap();
        let filas: Vec<FilaTabla> = st
            .dev_items
            .iter()
            .map(|i| FilaTabla {
                key: i.codigo.clone(),
                cells: vec![
                    CeldaTabla::texto(&i.codigo),
                    CeldaTabla::texto(&i.descripcion),
                    CeldaTabla::num(format!("${:.2}", i.precio)),
                    CeldaTabla::num(format!("{} (disp. {})", i.cant_comprada, i.cant_disponible)),
                    CeldaTabla {
                        text: i.cant_devolver.to_string(),
                        num: true,
                        badge: None,
                        qty_input: true,
                        value: Some(i.cant_devolver),
                        max: Some(i.cant_disponible),
                    },
                    CeldaTabla::num(format!("${:.2}", i.subtotal_reembolso)),
                ],
            })
            .collect();
        drop(st);

        self.ui.ejecutar_js(VistaControlador::js_set_table_rows(
            "tblDevoluciones",
            &filas,
            None,
            "Consulte un folio de venta para iniciar una devolución",
        ));
    }

    fn accion_procesar_devolucion(&self) {
        let (folio_opt, parejas, motivo, reint) = {
            let st = self.estado.lock().unwrap();
            let folio = st.dev_venta.as_ref().map(|v| v.folio.clone());
            let list: Vec<(String, i32)> = st
                .dev_items
                .iter()
                .map(|i| (i.codigo.clone(), i.cant_devolver))
                .collect();
            (folio, list, st.dev_motivo.clone(), st.dev_reintegrar)
        };
        let Some(folio) = folio_opt else {
            self.ui.ejecutar_js(VistaControlador::js_toast(
                "Primero consulte un ticket válido.",
                "warn",
            ));
            return;
        };

        match self
            .srv_devoluciones
            .procesar_devolucion(&folio, &parejas, &motivo, reint)
        {
            Ok(dev) => {
                let comp = self.srv_devoluciones.generar_comprobante_texto(&dev);
                self.buscar_ticket_devolucion(&folio);
                self.refrescar_tabla_catalogo();
                self.refrescar_tabla_inventario();
                self.refrescar_alerta_stock_barra();
                let spec = serde_json::json!({
                    "kind": "documento",
                    "title": format!("Devolución {}", dev.folio_devolucion),
                    "texto": comp,
                });
                self.ui.ejecutar_js(format!(
                    "{}{}",
                    VistaControlador::js_open_modal(&spec),
                    VistaControlador::js_toast(
                        &format!("Devolución {} procesada (${:.2}).", dev.folio_devolucion, dev.total_reembolso),
                        "ok"
                    )
                ));
            }
            Err(e) => self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err")),
        }
    }

    // ==================== REPORTES JASPER / PDF ====================

    fn generar_vista_previa_reporte(&self) {
        let params = {
            let st = self.estado.lock().unwrap();
            ParametrosReporte {
                clave: st.rpt_clave.clone(),
                fecha_inicio: st.rpt_fecha_ini.clone(),
                fecha_fin: st.rpt_fecha_fin.clone(),
                categoria: st.rpt_cat.clone(),
                subcategoria: st.rpt_sub.clone(),
            }
        };
        match self.jasper.generar(&params) {
            Ok(res) => {
                let estado_txt = format!(
                    "Vista previa generada: {} registros ({} pág.)",
                    res.filas.len(),
                    res.paginas_html.len()
                );
                let js = format!(
                    "{}{}{}",
                    VistaControlador::js_set_report_pages(&res.paginas_html),
                    VistaControlador::js_set_value("txtDetallesReporte", &res.detalles_tecnicos),
                    VistaControlador::js_set_text("lblEstadoReporte", &estado_txt)
                );
                self.estado.lock().unwrap().reporte_actual = Some(res);
                self.ui.ejecutar_js(js);
            }
            Err(e) => self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err")),
        }
    }

    fn accion_exportar_pdf(&self) {
        if self.estado.lock().unwrap().reporte_actual.is_none() {
            self.generar_vista_previa_reporte();
        }
        let Some(rpt) = self.estado.lock().unwrap().reporte_actual.clone() else {
            return;
        };
        let nombre_sug = format!("{}.pdf", rpt.clave);
        let destino = rfd::FileDialog::new()
            .set_title("Guardar Reporte PDF")
            .set_file_name(&nombre_sug)
            .add_filter("Documento PDF", &["pdf"])
            .save_file();
        let Some(ruta) = destino else {
            return;
        };
        match self.jasper.exportar_pdf(&rpt, &ruta) {
            Ok(()) => {
                self.ui.ejecutar_js(format!(
                    "{}{}",
                    VistaControlador::js_set_text(
                        "lblEstadoReporte",
                        &format!("PDF guardado en {}", ruta.display())
                    ),
                    VistaControlador::js_toast("Reporte exportado a PDF exitosamente.", "ok")
                ));
            }
            Err(e) => self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err")),
        }
    }

    fn accion_analizar_reporte_ia(&self) {
        if self.estado.lock().unwrap().reporte_actual.is_none() {
            self.generar_vista_previa_reporte();
        }
        let Some(rpt) = self.estado.lock().unwrap().reporte_actual.clone() else {
            return;
        };
        let filas_txt: Vec<String> = rpt
            .filas
            .iter()
            .map(|f| f.join(" | "))
            .collect();
        self.ctrl_ia.analizar_reporte_async(
            rpt.clave,
            rpt.titulo,
            rpt.detalles_tecnicos,
            filas_txt,
        );
    }

    // ==================== AYUDA Y ARCHIVOS ====================

    fn guardar_documento_con_dialogo(&self, titulo: &str, texto: &str) {
        let slug: String = titulo
            .chars()
            .map(|c| if c.is_ascii_alphanumeric() { c } else { '_' })
            .collect();
        if let Some(ruta) = rfd::FileDialog::new()
            .set_title("Guardar Comprobante / Reporte TXT")
            .set_file_name(&format!("{slug}.txt"))
            .add_filter("Texto plano", &["txt"])
            .save_file()
        {
            match ServicioVentas::guardar_documento_txt(&ruta, texto) {
                Ok(()) => self.ui.ejecutar_js(VistaControlador::js_toast(
                    &format!("Archivo guardado en {}", ruta.display()),
                    "ok",
                )),
                Err(e) => self.ui.ejecutar_js(VistaControlador::js_toast(&e, "err")),
            }
        }
    }

    fn mostrar_ayuda_atajos(&self) {
        let txt = "ATAJOS DE TECLADO RÁPIDOS\n\n\
            F1       Mostrar esta ayuda\n\
            F2       Buscar producto en el catálogo\n\
            F4       Modificar cantidad del artículo seleccionado\n\
            F12      Cobrar y liquidar la venta actual\n\
            Supr     Quitar artículo seleccionado del carrito\n\
            Esc      Limpiar / cancelar venta actual\n\
            Ctrl+N   Iniciar nueva venta\n";
        let spec = serde_json::json!({
            "kind": "ayuda",
            "title": "Atajos del Punto de Venta",
            "texto": txt,
        });
        self.ui.ejecutar_js(VistaControlador::js_open_modal(&spec));
    }

    fn mostrar_acerca_de(&self) {
        let txt = "PUNTO DE VENTA - PAPELERÍA (EDICIÓN RUST)\n\n\
            Arquitectura por capas migrada fielmente:\n\
            • App: src/application/app (wry WebView2 + tao desktop)\n\
            • Vista: src/application/vista (PuntoDeVenta.xml + estilos.css)\n\
            • Controladores: Controlador, VistaControlador, ControladorIA\n\
            • Servicios: Ventas, Productos, Inventario, Devoluciones, IA\n\
            • Reportes: 13 plantillas .jrxml + visor multipágina + printpdf\n\
            • Datos: ODBC x64 directo a PuntoDeVenta.accdb\n";
        let spec = serde_json::json!({
            "kind": "ayuda",
            "title": "Acerca de Punto de Venta Papelería",
            "texto": txt,
        });
        self.ui.ejecutar_js(VistaControlador::js_open_modal(&spec));
    }

    // Helper para pruebas automatizadas de integracion UI/Servicios sin ventana
    pub fn estado_resumen_debug(&self) -> (usize, usize, String) {
        let st = self.estado.lock().unwrap();
        let prods = self.repo.listar_todos_productos().map(|v| v.len()).unwrap_or(0);
        (st.carrito.len(), prods, st.rpt_clave.clone())
    }
}

fn val_as_string(v: &Option<serde_json::Value>) -> Option<String> {
    match v {
        Some(serde_json::Value::String(s)) => Some(s.clone()),
        Some(serde_json::Value::Number(n)) => Some(n.to_string()),
        _ => None,
    }
}

fn val_as_string_ref<'a>(v: &'a Option<serde_json::Value>) -> Option<&'a str> {
    match v {
        Some(serde_json::Value::String(s)) => Some(s.as_str()),
        _ => None,
    }
}

fn val_as_f64(v: &Option<serde_json::Value>) -> Option<f64> {
    match v {
        Some(serde_json::Value::Number(n)) => n.as_f64(),
        Some(serde_json::Value::String(s)) => s.trim().replace(',', ".").parse::<f64>().ok(),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::application::modelo::datos::BaseDatos;
    use crate::application::vista::VistaLoader;

    struct DummyUi {
        scripts: Mutex<Vec<String>>,
    }

    impl UiDispatcher for DummyUi {
        fn ejecutar_js(&self, script: String) {
            self.scripts.lock().unwrap().push(script);
        }
        fn solicitar_salir(&self) {}
    }

    #[test]
    fn prueba_controlador_xml_bd_y_carrito_completo() {
        let raiz = PathBuf::from(env!("CARGO_MANIFEST_DIR"));
        let loader = VistaLoader::new(&raiz);
        let vista = loader.cargar().expect("Vista XML cargada");
        let bd = Arc::new(BaseDatos::new().expect("Access ODBC"));
        let repo = Arc::new(RepositorioDatos::new(bd));
        let ui = Arc::new(DummyUi {
            scripts: Mutex::new(Vec::new()),
        });
        let ctrl = Controlador::new(repo, vista.ids_encontrados, &raiz, Arc::clone(&ui) as Arc<dyn UiDispatcher>);

        let faltantes = ctrl.verificar_vista_xml();
        assert!(faltantes.is_empty(), "Controles faltantes en XML: {faltantes:?}");

        ctrl.inicializar_interfaz();
        ctrl.manejar_mensaje_raw(r#"{"type":"click","id":"btnSrvCopiaBN"}"#);
        ctrl.manejar_mensaje_raw(r#"{"type":"enter","id":"txtCodigoBarras","codigo":"PAP-0001","cantidad":"2"}"#);

        let (items_en_carrito, total_prods, _) = ctrl.estado_resumen_debug();
        assert_eq!(total_prods, 400);
        assert_eq!(items_en_carrito, 2, "Debe haber 2 lineas en carrito (Copia B/N + PAP-0001)");

        ctrl.manejar_mensaje_raw(r#"{"type":"click","id":"btnVistaPreviaReporte"}"#);
        let scripts_emitidos = ui.scripts.lock().unwrap();
        assert!(scripts_emitidos.iter().any(|s| s.contains("setReportPages")));
    }
}
