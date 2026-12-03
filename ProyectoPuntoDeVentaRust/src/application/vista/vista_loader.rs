use std::fs;
use std::path::PathBuf;

use crate::application::modelo::reporte::reporte_base::esc_html;

#[derive(Debug, Clone)]
pub struct VistaCargada {
    pub html: String,
    pub ids_encontrados: Vec<String>,
    pub tabs: Vec<(String, String)>,
}

// Cargador en tiempo de ejecucion de la vista XML (PuntoDeVenta.xml) y estilos (estilos.css).
pub struct VistaLoader {
    raiz_proyecto: PathBuf,
}

impl VistaLoader {
    pub fn new(raiz_proyecto: impl Into<PathBuf>) -> Self {
        Self {
            raiz_proyecto: raiz_proyecto.into(),
        }
    }

    pub fn cargar(&self) -> Result<VistaCargada, String> {
        let xml_path = self
            .raiz_proyecto
            .join("src")
            .join("application")
            .join("vista")
            .join("PuntoDeVenta.xml");
        let css_path = self
            .raiz_proyecto
            .join("src")
            .join("application")
            .join("vista")
            .join("estilos.css");

        let xml_raw = fs::read_to_string(&xml_path)
            .map_err(|e| format!("No se pudo leer {}: {e}", xml_path.display()))?;
        let css_raw = fs::read_to_string(&css_path).unwrap_or_default();

        self.compilar_html_desde_fuentes(&xml_raw, &css_raw)
    }

    pub fn compilar_html_desde_fuentes(
        &self,
        xml_raw: &str,
        fx_css_raw: &str,
    ) -> Result<VistaCargada, String> {
        let doc = roxmltree::Document::parse(xml_raw)
            .map_err(|e| format!("Error parseando PuntoDeVenta.xml: {e}"))?;

        let mut ids = Vec::new();
        let mut tabs = Vec::new();
        let root_elem = doc.root_element();
        let body_dom = Self::render_nodo(root_elem, &mut ids, &mut tabs, "");

        let css_traducido = Self::traducir_fx_css(fx_css_raw);
        let html = format!(
            r#"<!DOCTYPE html>
<html lang="es">
<head>
<meta charset="UTF-8" />
<meta name="viewport" content="width=device-width, initial-scale=1.0" />
<title>Punto de Venta - Papelería</title>
<style>
{BASE_CSS}
/* === estilos.css traducido desde JavaFX === */
{css_traducido}
</style>
</head>
<body>
<div id="appRoot">
{body_dom}
</div>
<div id="modalBackdrop" class="modal-backdrop hidden">
  <div id="modalDialog" class="modal-dialog" role="dialog" aria-modal="true">
    <div class="modal-header">
      <span id="modalTitle">Diálogo</span>
      <button type="button" class="modal-close" onclick="window.posUI.closeModal()">✕</button>
    </div>
    <div id="modalBody" class="modal-body"></div>
    <div id="modalFooter" class="modal-footer"></div>
  </div>
</div>
<div id="toastContainer" class="toast-container"></div>
<script>
{CLIENT_JS}
</script>
</body>
</html>"#
        );

        Ok(VistaCargada {
            html,
            ids_encontrados: ids,
            tabs,
        })
    }

    fn fx_id(node: roxmltree::Node) -> Option<String> {
        for attr in node.attributes() {
            if attr.name() == "id" {
                let v = attr.value().trim();
                if !v.is_empty() {
                    return Some(v.to_string());
                }
            }
        }
        None
    }

    fn registrar_id(node: roxmltree::Node, ids: &mut Vec<String>) -> Option<String> {
        let id = Self::fx_id(node)?;
        if !ids.contains(&id) {
            ids.push(id.clone());
        }
        Some(id)
    }

    fn clases_atr(node: roxmltree::Node, base: &str) -> String {
        let mut cls = base.to_string();
        if let Some(sc) = node.attribute("styleClass") {
            for part in sc.split(|c: char| c.is_whitespace() || c == ',') {
                let t = part.trim();
                if !t.is_empty() {
                    cls.push(' ');
                    cls.push_str(t);
                }
            }
        }
        cls
    }

    fn estilos_comunes(node: roxmltree::Node, es_hbox_hijo: bool, es_vbox_hijo: bool) -> String {
        let mut s = String::new();
        if let Some(inline) = node.attribute("style") {
            s.push_str(&Self::traducir_declaraciones_fx(inline));
        }
        if let Some(sp) = node.attribute("spacing").and_then(|v| v.parse::<f32>().ok()) {
            s.push_str(&format!("gap:{sp}px;"));
        }
        if let Some(pw) = node.attribute("prefWidth") {
            if let Ok(v) = pw.parse::<f32>() {
                s.push_str(&format!("width:{v}px;"));
            }
        }
        if let Some(mw) = node.attribute("minWidth") {
            if let Ok(v) = mw.parse::<f32>() {
                s.push_str(&format!("min-width:{v}px;"));
            }
        }
        if let Some(xw) = node.attribute("maxWidth") {
            if xw.eq_ignore_ascii_case("Infinity") {
                s.push_str("width:100%;max-width:100%;");
            } else if let Ok(v) = xw.parse::<f32>() {
                s.push_str(&format!("max-width:{v}px;"));
            }
        }
        if let Some(ph) = node.attribute("prefHeight") {
            if let Ok(v) = ph.parse::<f32>() {
                s.push_str(&format!("height:{v}px;"));
            }
        }
        if let Some(mh) = node.attribute("minHeight") {
            if let Ok(v) = mh.parse::<f32>() {
                s.push_str(&format!("min-height:{v}px;"));
            }
        }
        if node.attribute("visible") == Some("false") || node.attribute("managed") == Some("false") {
            s.push_str("display:none;");
        }
        if let Some(align) = node.attribute("alignment") {
            s.push_str(&Self::map_alignment(align, node.tag_name().name()));
        }

        for attr in node.attributes() {
            match attr.name() {
                "hgrow" => {
                    if attr.value() == "ALWAYS" {
                        s.push_str("flex:1 1 0%;min-width:0;");
                    }
                }
                "vgrow" => {
                    if attr.value() == "ALWAYS" {
                        s.push_str("flex:1 1 0%;min-height:0;");
                    } else if attr.value() == "SOMETIMES" {
                        s.push_str("flex:1 1 auto;min-height:0;");
                    }
                }
                "columnIndex" => {
                    if let Ok(c) = attr.value().parse::<usize>() {
                        let span = node
                            .attributes()
                            .find(|a| a.name() == "columnSpan")
                            .and_then(|a| a.value().parse::<usize>().ok())
                            .unwrap_or(1);
                        s.push_str(&format!("grid-column:{} / span {};", c + 1, span));
                    }
                }
                "rowIndex" => {
                    if let Ok(r) = attr.value().parse::<usize>() {
                        s.push_str(&format!("grid-row:{};", r + 1));
                    }
                }
                _ => {}
            }
        }
        let _ = (es_hbox_hijo, es_vbox_hijo);

        // Revisar <padding><Insets .../></padding>
        for ch in node.children().filter(|n| n.is_element()) {
            if ch.tag_name().name() == "padding" {
                for ins in ch.children().filter(|n| n.is_element() && n.tag_name().name() == "Insets") {
                    let top = ins.attribute("top").unwrap_or("0");
                    let right = ins.attribute("right").unwrap_or("0");
                    let bottom = ins.attribute("bottom").unwrap_or("0");
                    let left = ins.attribute("left").unwrap_or("0");
                    s.push_str(&format!("padding:{top}px {right}px {bottom}px {left}px;"));
                }
            }
        }
        s
    }

    fn hijos_directos<'a>(node: roxmltree::Node<'a, 'a>) -> Vec<roxmltree::Node<'a, 'a>> {
        let mut out = Vec::new();
        for ch in node.children().filter(|n| n.is_element()) {
            match ch.tag_name().name() {
                "children" | "items" | "tabs" | "menus" => {
                    for g in ch.children().filter(|n| n.is_element()) {
                        out.push(g);
                    }
                }
                "content" => {
                    for g in ch.children().filter(|n| n.is_element()) {
                        out.push(g);
                    }
                }
                "padding" | "font" | "columnConstraints" | "rowConstraints"
                | "columnResizePolicy" | "columns" | "effect" | "graphic" => {}
                _ => out.push(ch),
            }
        }
        out
    }

    fn render_nodo(
        node: roxmltree::Node,
        ids: &mut Vec<String>,
        tabs: &mut Vec<(String, String)>,
        ctx_padre: &str,
    ) -> String {
        if !node.is_element() {
            return String::new();
        }
        let tag = node.tag_name().name();
        let id_opt = Self::registrar_id(node, ids);
        let id_attr = id_opt
            .as_deref()
            .map(|id| format!(" id=\"{}\"", esc_html(id)))
            .unwrap_or_default();
        let st = Self::estilos_comunes(node, ctx_padre == "HBox", ctx_padre == "VBox");
        let style_attr = if st.is_empty() {
            String::new()
        } else {
            format!(" style=\"{}\"", esc_html(&st))
        };

        match tag {
            "BorderPane" => {
                let mut top = String::new();
                let mut left = String::new();
                let mut center = String::new();
                let mut right = String::new();
                let mut bottom = String::new();

                for slot in node.children().filter(|n| n.is_element()) {
                    let sname = slot.tag_name().name();
                    let inner: String = slot
                        .children()
                        .filter(|n| n.is_element())
                        .map(|n| Self::render_nodo(n, ids, tabs, "BorderPane"))
                        .collect();
                    match sname {
                        "top" => top = format!("<div class=\"fx-border-top\">{inner}</div>"),
                        "left" => left = format!("<div class=\"fx-border-left\">{inner}</div>"),
                        "center" => center = format!("<div class=\"fx-border-center\">{inner}</div>"),
                        "right" => right = format!("<div class=\"fx-border-right\">{inner}</div>"),
                        "bottom" => bottom = format!("<div class=\"fx-border-bottom\">{inner}</div>"),
                        _ => {}
                    }
                }
                let cls = Self::clases_atr(node, "fx-border-pane");
                format!(
                    "<div{id_attr} class=\"{}\"{style_attr}>{top}<div class=\"fx-border-middle\">{left}{center}{right}</div>{bottom}</div>",
                    esc_html(&cls)
                )
            }
            "MenuBar" => {
                let cls = Self::clases_atr(node, "fx-menu-bar");
                let menus: String = Self::hijos_directos(node)
                    .into_iter()
                    .map(|m| Self::render_nodo(m, ids, tabs, "MenuBar"))
                    .collect();
                format!("<div{id_attr} class=\"{}\"{style_attr}>{menus}</div>", esc_html(&cls))
            }
            "Menu" => {
                let text = node.attribute("text").unwrap_or("");
                let items: String = Self::hijos_directos(node)
                    .into_iter()
                    .map(|mi| Self::render_nodo(mi, ids, tabs, "Menu"))
                    .collect();
                format!(
                    "<div{id_attr} class=\"fx-menu\"><button type=\"button\" class=\"fx-menu-trigger\">{}</button><div class=\"fx-menu-dropdown\">{items}</div></div>",
                    esc_html(text)
                )
            }
            "MenuItem" => {
                let text = node.attribute("text").unwrap_or("");
                let acc = node.attribute("accelerator").unwrap_or("");
                let _ = acc;
                format!(
                    "<button type=\"button\"{id_attr} class=\"fx-menu-item\" data-text=\"{}\">{}</button>",
                    esc_html(text),
                    esc_html(text)
                )
            }
            "SeparatorMenuItem" => "<div class=\"fx-menu-sep\"></div>".to_string(),
            "TabPane" => {
                let cls = Self::clases_atr(node, "fx-tab-pane");
                let mut tab_btns = String::new();
                let mut tab_bodies = String::new();
                let mut first = true;
                for t in Self::hijos_directos(node) {
                    if t.tag_name().name() != "Tab" {
                        continue;
                    }
                    let t_id = Self::registrar_id(t, ids)
                        .unwrap_or_else(|| format!("tab_{}", tabs.len() + 1));
                    let t_title = t.attribute("text").unwrap_or("Pestaña").to_string();
                    tabs.push((t_id.clone(), t_title.clone()));
                    let active_cls = if first { " active" } else { "" };
                    tab_btns.push_str(&format!(
                        "<button type=\"button\" class=\"fx-tab-btn{active_cls}\" data-tab-target=\"{}\">{}</button>",
                        esc_html(&t_id),
                        esc_html(&t_title)
                    ));
                    let body: String = Self::hijos_directos(t)
                        .into_iter()
                        .map(|n| Self::render_nodo(n, ids, tabs, "Tab"))
                        .collect();
                    tab_bodies.push_str(&format!(
                        "<div id=\"{}\" class=\"fx-tab-panel{active_cls}\" data-tab-title=\"{}\">{body}</div>",
                        esc_html(&t_id),
                        esc_html(&t_title)
                    ));
                    first = false;
                }
                format!(
                    "<div{id_attr} class=\"{}\"{style_attr}><div class=\"fx-tab-headers\">{tab_btns}</div><div class=\"fx-tab-contents\">{tab_bodies}</div></div>",
                    esc_html(&cls)
                )
            }
            "VBox" | "AnchorPane" | "Pane" => {
                let cls = Self::clases_atr(node, "fx-vbox");
                let children: String = Self::hijos_directos(node)
                    .into_iter()
                    .map(|n| Self::render_nodo(n, ids, tabs, "VBox"))
                    .collect();
                format!(
                    "<div{id_attr} class=\"{}\"{style_attr}>{children}</div>",
                    esc_html(&cls)
                )
            }
            "HBox" => {
                let cls = Self::clases_atr(node, "fx-hbox");
                let children: String = Self::hijos_directos(node)
                    .into_iter()
                    .map(|n| Self::render_nodo(n, ids, tabs, "HBox"))
                    .collect();
                format!(
                    "<div{id_attr} class=\"{}\"{style_attr}>{children}</div>",
                    esc_html(&cls)
                )
            }
            "GridPane" => {
                let mut grid_st = st;
                let hgap = node.attribute("hgap").unwrap_or("0");
                let vgap = node.attribute("vgap").unwrap_or("0");
                grid_st.push_str(&format!("column-gap:{hgap}px;row-gap:{vgap}px;"));

                let mut col_defs = Vec::new();
                for ch in node.children().filter(|n| n.is_element() && n.tag_name().name() == "columnConstraints") {
                    for cc in ch.children().filter(|n| n.is_element() && n.tag_name().name() == "ColumnConstraints") {
                        if cc.attribute("hgrow") == Some("ALWAYS") {
                            col_defs.push("minmax(0, 1fr)".to_string());
                        } else if let Some(mw) = cc.attribute("minWidth") {
                            col_defs.push(format!("minmax({mw}px, auto)"));
                        } else {
                            col_defs.push("auto".to_string());
                        }
                    }
                }
                if !col_defs.is_empty() {
                    grid_st.push_str(&format!("grid-template-columns:{};", col_defs.join(" ")));
                }
                let cls = Self::clases_atr(node, "fx-grid");
                let children: String = Self::hijos_directos(node)
                    .into_iter()
                    .map(|n| Self::render_nodo(n, ids, tabs, "GridPane"))
                    .collect();
                format!(
                    "<div{id_attr} class=\"{}\" style=\"{}\">{children}</div>",
                    esc_html(&cls),
                    esc_html(&grid_st)
                )
            }
            "SplitPane" => {
                let mut sp_st = st;
                let pos = node
                    .attribute("dividerPositions")
                    .and_then(|v| v.split(',').next())
                    .and_then(|v| v.trim().parse::<f32>().ok())
                    .unwrap_or(0.66);
                let pct = (pos * 100.0).clamp(20.0, 85.0);
                sp_st.push_str(&format!("grid-template-columns:{pct:.1}% minmax(220px, 1fr);"));
                let cls = Self::clases_atr(node, "fx-split");
                let children: String = Self::hijos_directos(node)
                    .into_iter()
                    .map(|n| Self::render_nodo(n, ids, tabs, "SplitPane"))
                    .collect();
                format!(
                    "<div{id_attr} class=\"{}\" style=\"{}\">{children}</div>",
                    esc_html(&cls),
                    esc_html(&sp_st)
                )
            }
            "ScrollPane" => {
                let cls = Self::clases_atr(node, "fx-scroll");
                let children: String = Self::hijos_directos(node)
                    .into_iter()
                    .map(|n| Self::render_nodo(n, ids, tabs, "ScrollPane"))
                    .collect();
                format!(
                    "<div{id_attr} class=\"{}\"{style_attr}>{children}</div>",
                    esc_html(&cls)
                )
            }
            "StackPane" => {
                let cls = Self::clases_atr(node, "fx-stack");
                let children: String = Self::hijos_directos(node)
                    .into_iter()
                    .map(|n| Self::render_nodo(n, ids, tabs, "StackPane"))
                    .collect();
                format!(
                    "<div{id_attr} class=\"{}\"{style_attr}>{children}</div>",
                    esc_html(&cls)
                )
            }
            "TitledPane" => {
                let title = node.attribute("text").unwrap_or("");
                let cls = Self::clases_atr(node, "fx-titled");
                let children: String = Self::hijos_directos(node)
                    .into_iter()
                    .map(|n| Self::render_nodo(n, ids, tabs, "TitledPane"))
                    .collect();
                format!(
                    "<div{id_attr} class=\"{}\"{style_attr}><div class=\"fx-titled-header\">{}</div><div class=\"fx-titled-body\">{children}</div></div>",
                    esc_html(&cls),
                    esc_html(title)
                )
            }
            "TableView" => {
                let cls = Self::clases_atr(node, "fx-table");
                let mut ths = String::new();
                for cols_wrap in node.children().filter(|n| n.is_element() && n.tag_name().name() == "columns") {
                    for col in cols_wrap.children().filter(|n| n.is_element() && n.tag_name().name() == "TableColumn") {
                        let col_id = Self::registrar_id(col, ids).unwrap_or_default();
                        let col_txt = col.attribute("text").unwrap_or("");
                        let col_w = col
                            .attribute("prefWidth")
                            .and_then(|w| w.parse::<f32>().ok())
                            .map(|w| format!(" style=\"min-width:{w}px\""))
                            .unwrap_or_default();
                        ths.push_str(&format!(
                            "<th id=\"{}\"{col_w}>{}</th>",
                            esc_html(&col_id),
                            esc_html(col_txt)
                        ));
                    }
                }
                let wrap_st = if st.contains("flex:") {
                    " style=\"flex:1 1 0%;min-height:0;\"".to_string()
                } else if let Some(ph) = node.attribute("prefHeight") {
                    format!(" style=\"height:{ph}px;\"")
                } else {
                    String::new()
                };
                format!(
                    "<div class=\"fx-table-wrap\"{wrap_st}><table{id_attr} class=\"{}\"><thead><tr>{ths}</tr></thead><tbody></tbody></table></div>",
                    esc_html(&cls)
                )
            }
            "Label" => {
                let text = node.attribute("text").unwrap_or("");
                let mut font_st = st;
                for ch in node.children().filter(|n| n.is_element() && n.tag_name().name() == "font") {
                    for f in ch.children().filter(|n| n.is_element() && n.tag_name().name() == "Font") {
                        if let Some(sz) = f.attribute("size") {
                            font_st.push_str(&format!("font-size:{sz}px;"));
                        }
                        if let Some(nm) = f.attribute("name") {
                            if nm.contains("Bold") {
                                font_st.push_str("font-weight:700;");
                            }
                        }
                    }
                }
                let cls = Self::clases_atr(node, "fx-label");
                let f_attr = if font_st.is_empty() {
                    String::new()
                } else {
                    format!(" style=\"{}\"", esc_html(&font_st))
                };
                format!(
                    "<span{id_attr} class=\"{}\"{f_attr}>{}</span>",
                    esc_html(&cls),
                    esc_html(text)
                )
            }
            "Button" => {
                let text = node.attribute("text").unwrap_or("");
                let cls = Self::clases_atr(node, "fx-btn");
                let disabled = if node.attribute("disable") == Some("true") {
                    " disabled"
                } else {
                    ""
                };
                let title = node
                    .attribute("accessibleText")
                    .map(|t| format!(" title=\"{}\"", esc_html(t)))
                    .unwrap_or_default();
                format!(
                    "<button type=\"button\"{id_attr} class=\"{}\"{style_attr}{disabled}{title}>{}</button>",
                    esc_html(&cls),
                    esc_html(text)
                )
            }
            "TextField" => {
                let ph = node.attribute("promptText").unwrap_or("");
                let val = node.attribute("text").unwrap_or("");
                let cls = Self::clases_atr(node, "fx-input");
                let title = node
                    .attribute("accessibleHelp")
                    .or_else(|| node.attribute("accessibleText"))
                    .map(|t| format!(" title=\"{}\"", esc_html(t)))
                    .unwrap_or_default();
                format!(
                    "<input type=\"text\"{id_attr} class=\"{}\"{style_attr} placeholder=\"{}\" value=\"{}\"{title} />",
                    esc_html(&cls),
                    esc_html(ph),
                    esc_html(val)
                )
            }
            "TextArea" => {
                let ph = node.attribute("promptText").unwrap_or("");
                let val = node.attribute("text").unwrap_or("");
                let ro = if node.attribute("editable") == Some("false") {
                    " readonly"
                } else {
                    ""
                };
                let cls = Self::clases_atr(node, "fx-textarea");
                format!(
                    "<textarea{id_attr} class=\"{}\"{style_attr} placeholder=\"{}\"{ro}>{}</textarea>",
                    esc_html(&cls),
                    esc_html(ph),
                    esc_html(val)
                )
            }
            "ComboBox" => {
                let cls = Self::clases_atr(node, "fx-select");
                let ph = node.attribute("promptText").unwrap_or("Seleccionar...");
                format!(
                    "<select{id_attr} class=\"{}\"{style_attr} data-prompt=\"{}\"><option value=\"\">{}</option></select>",
                    esc_html(&cls),
                    esc_html(ph),
                    esc_html(ph)
                )
            }
            "CheckBox" => {
                let text = node.attribute("text").unwrap_or("");
                let checked = if node.attribute("selected") == Some("true") {
                    " checked"
                } else {
                    ""
                };
                let cls = Self::clases_atr(node, "fx-checkbox");
                format!(
                    "<label class=\"fx-checkbox-wrap\"{style_attr}><input type=\"checkbox\"{id_attr} class=\"{}\"{checked} /><span>{}</span></label>",
                    esc_html(&cls),
                    esc_html(text)
                )
            }
            "DatePicker" => {
                let cls = Self::clases_atr(node, "fx-input fx-date");
                format!(
                    "<input type=\"date\"{id_attr} class=\"{}\"{style_attr} />",
                    esc_html(&cls)
                )
            }
            "ImageView" => {
                let is_report_preview = id_opt.as_deref() == Some("imgVistaPreviaReporte");
                if is_report_preview {
                    format!(
                        "<div{id_attr} class=\"report-preview-host\"><div class=\"rpt-placeholder\">Seleccione un reporte y presione «Vista Previa»</div></div>"
                    )
                } else {
                    let cls = Self::clases_atr(node, "fx-image");
                    format!(
                        "<img{id_attr} class=\"{}\"{style_attr} src=\"/imagenes/default.png\" alt=\"Vista previa\" />",
                        esc_html(&cls)
                    )
                }
            }
            "Separator" => {
                let orient = if node.attribute("orientation") == Some("VERTICAL") {
                    "vertical"
                } else {
                    "horizontal"
                };
                format!("<div{id_attr} class=\"fx-separator {orient}\"></div>")
            }
            "Region" => format!("<div{id_attr} class=\"fx-region\"{style_attr}></div>"),
            _ => {
                let children: String = Self::hijos_directos(node)
                    .into_iter()
                    .map(|n| Self::render_nodo(n, ids, tabs, tag))
                    .collect();
                format!("<div{id_attr}{style_attr}>{children}</div>")
            }
        }
    }

    fn map_alignment(align: &str, tag: &str) -> String {
        match (tag, align) {
            ("HBox", "CENTER_LEFT") => "align-items:center;justify-content:flex-start;",
            ("HBox", "CENTER_RIGHT") => "align-items:center;justify-content:flex-end;",
            ("HBox", "CENTER") => "align-items:center;justify-content:center;",
            ("VBox", "CENTER") => "align-items:center;justify-content:center;",
            ("StackPane", "TOP_CENTER") => "align-items:flex-start;justify-content:center;",
            ("Label", "CENTER_RIGHT") => "text-align:right;justify-content:flex-end;",
            ("Label", "CENTER") | ("TextField", "CENTER") => "text-align:center;",
            ("TextField", "CENTER_RIGHT") => "text-align:right;",
            _ => "",
        }
        .to_string()
    }

    // Traduce reglas CSS JavaFX (-fx-*) desde estilos.css a CSS estandar de navegador.
    pub fn traducir_fx_css(raw: &str) -> String {
        let mut out = String::new();
        let sin_comentarios = eliminar_comentarios_css(raw);

        for bloque in sin_comentarios.split('}') {
            let trimmed = bloque.trim();
            if trimmed.is_empty() {
                continue;
            }
            let Some((sel_raw, body_raw)) = trimmed.split_once('{') else {
                continue;
            };
            let selector = Self::mapear_selector_css(sel_raw.trim());
            let decls = Self::traducir_declaraciones_fx(body_raw);
            if !selector.is_empty() && !decls.trim().is_empty() {
                out.push_str(&selector);
                out.push_str(" { ");
                out.push_str(&decls);
                out.push_str(" }\n");
            }
        }
        out
    }

    fn mapear_selector_css(sel: &str) -> String {
        sel.split(',')
            .map(|part| {
                let mut s = part.trim().to_string();
                s = s.replace(".root", "body");
                s = s.replace(".tab-pane .tab-header-area .tab-header-background", ".fx-tab-headers");
                s = s.replace(".tab-pane .tab:selected .tab-label", ".fx-tab-btn.active");
                s = s.replace(".tab-pane .tab:selected", ".fx-tab-btn.active");
                s = s.replace(".tab-pane .tab .tab-label", ".fx-tab-btn");
                s = s.replace(".tab-pane .tab", ".fx-tab-btn");
                s = s.replace(".table-view .column-header-background", ".fx-table thead th");
                s = s.replace(".table-view .column-header", ".fx-table thead th");
                s = s.replace(".table-view .table-row-cell:selected", ".fx-table tbody tr.selected");
                s = s.replace(".table-view .table-row-cell:odd", ".fx-table tbody tr:nth-child(odd)");
                s = s.replace(".table-view", ".fx-table-wrap");
                s = s.replace(".button", "button.fx-btn");
                s = s.replace(".text-field", ".fx-input");
                s = s.replace(".combo-box", ".fx-select");
                s = s.replace(".text-area", ".fx-textarea");
                s = s.replace(".label", ".fx-label");
                s = s.replace(".menu-bar", ".fx-menu-bar");
                s = s.replace(".menu:hover", ".fx-menu:hover");
                s = s.replace(".menu-item:focused", ".fx-menu-item:hover");
                s = s.replace(".menu-item", ".fx-menu-item");
                s
            })
            .collect::<Vec<_>>()
            .join(", ")
    }

    fn traducir_declaraciones_fx(body: &str) -> String {
        let mut res = String::new();
        for decl in body.split(';') {
            let d = decl.trim();
            if d.is_empty() {
                continue;
            }
            let Some((prop_raw, val_raw)) = d.split_once(':') else {
                continue;
            };
            let prop = prop_raw.trim().to_lowercase();
            let val = Self::resolver_funciones_fx(val_raw.trim());

            match prop.as_str() {
                "-fx-background-color" => res.push_str(&format!("background-color: {val};")),
                "-fx-text-fill" => res.push_str(&format!("color: {val};")),
                "-fx-border-color" => res.push_str(&format!("border-color: {val};border-style: solid;")),
                "-fx-border-width" => res.push_str(&format!("border-width: {};", normalizar_unidades_css(&val))),
                "-fx-border-radius" | "-fx-background-radius" => {
                    res.push_str(&format!("border-radius: {};", normalizar_unidades_css(&val)))
                }
                "-fx-padding" => res.push_str(&format!("padding: {};", normalizar_unidades_css(&val))),
                "-fx-font-size" => res.push_str(&format!("font-size: {};", normalizar_unidades_css(&val))),
                "-fx-font-weight" => res.push_str(&format!("font-weight: {val};")),
                "-fx-font-family" => res.push_str(&format!("font-family: {val};")),
                "-fx-font-style" => res.push_str(&format!("font-style: {val};")),
                "-fx-opacity" => res.push_str(&format!("opacity: {val};")),
                "-fx-cursor" => {
                    let c = if val.eq_ignore_ascii_case("hand") { "pointer" } else { &val };
                    res.push_str(&format!("cursor: {c};"));
                }
                "-fx-effect" => {
                    if let Some(sh) = traducir_dropshadow(&val) {
                        res.push_str(&format!("box-shadow: {sh};"));
                    }
                }
                other if !other.starts_with("-fx-") => {
                    res.push_str(&format!("{other}: {val};"));
                }
                _ => {}
            }
        }
        res
    }

    fn resolver_funciones_fx(val: &str) -> String {
        let mut s = val.to_string();
        while let Some(ini) = s.find("derive(") {
            if let Some(rel_fin) = s[ini..].find(')') {
                let fin = ini + rel_fin;
                let arg = &s[ini + 7..fin];
                let repl = evaluar_derive(arg).unwrap_or_else(|| "#4F46E5".to_string());
                s.replace_range(ini..=fin, &repl);
            } else {
                break;
            }
        }
        s.replace("transparent", "transparent")
    }
}

fn eliminar_comentarios_css(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    let mut rest = raw;
    while let Some(i) = rest.find("/*") {
        out.push_str(&rest[..i]);
        if let Some(j) = rest[i + 2..].find("*/") {
            rest = &rest[i + 2 + j + 2..];
        } else {
            return out;
        }
    }
    out.push_str(rest);
    out
}

fn normalizar_unidades_css(v: &str) -> String {
    v.split_whitespace()
        .map(|tok| {
            let t = tok.trim();
            if t.parse::<f32>().is_ok() {
                format!("{t}px")
            } else {
                t.to_string()
            }
        })
        .collect::<Vec<_>>()
        .join(" ")
}

fn evaluar_derive(arg: &str) -> Option<String> {
    let (col, pct_str) = arg.split_once(',')?;
    let hex = col.trim().trim_start_matches('#');
    if hex.len() != 6 {
        return None;
    }
    let r = i32::from_str_radix(&hex[0..2], 16).ok()? as f32;
    let g = i32::from_str_radix(&hex[2..4], 16).ok()? as f32;
    let b = i32::from_str_radix(&hex[4..6], 16).ok()? as f32;
    let pct = pct_str.trim().trim_end_matches('%').parse::<f32>().ok()? / 100.0;

    let adj = |c: f32| -> u8 {
        let v = if pct >= 0.0 {
            c + (255.0 - c) * pct
        } else {
            c * (1.0 + pct)
        };
        v.clamp(0.0, 255.0).round() as u8
    };
    Some(format!("#{:02X}{:02X}{:02X}", adj(r), adj(g), adj(b)))
}

fn traducir_dropshadow(val: &str) -> Option<String> {
    let ini = val.find("dropshadow(")?;
    let fin = val[ini..].rfind(')')?;
    let inner = &val[ini + 11..ini + fin];
    // dropshadow(gaussian, rgba(0,0,0,0.12), 10, 0, 0, 2)
    let mut partes = Vec::new();
    let mut cur = String::new();
    let mut depth = 0_i32;
    for ch in inner.chars() {
        match ch {
            '(' => {
                depth += 1;
                cur.push(ch);
            }
            ')' => {
                depth -= 1;
                cur.push(ch);
            }
            ',' if depth == 0 => {
                partes.push(cur.trim().to_string());
                cur.clear();
            }
            _ => cur.push(ch),
        }
    }
    if !cur.trim().is_empty() {
        partes.push(cur.trim().to_string());
    }
    if partes.len() >= 6 {
        let color = &partes[1];
        let blur = &partes[2];
        let ox = &partes[4];
        let oy = &partes[5];
        Some(format!("{ox}px {oy}px {blur}px {color}"))
    } else {
        Some("0 2px 8px rgba(15,23,42,0.10)".to_string())
    }
}

const BASE_CSS: &str = r#"
*, *::before, *::after { box-sizing: border-box; }
html, body {
  margin: 0; padding: 0; width: 100%; height: 100%; overflow: hidden;
  font-family: "Segoe UI", -apple-system, BlinkMacSystemFont, sans-serif;
  font-size: 13px; color: #0F172A; background: #F1F5F9;
}
#appRoot { width: 100%; height: 100%; display: flex; flex-direction: column; }
.fx-border-pane { display: flex; flex-direction: column; width: 100%; height: 100%; min-height: 0; }
.fx-border-top { flex: 0 0 auto; }
.fx-border-middle { display: flex; flex: 1 1 0%; min-height: 0; overflow: hidden; }
.fx-border-center { display: flex; flex: 1 1 0%; min-width: 0; min-height: 0; }
.fx-border-left, .fx-border-right { display: flex; flex: 0 0 auto; min-height: 0; }
.fx-border-bottom { flex: 0 0 auto; }
.fx-vbox { display: flex; flex-direction: column; min-height: 0; min-width: 0; }
.fx-hbox { display: flex; flex-direction: row; min-height: 0; min-width: 0; }
.fx-grid { display: grid; align-items: center; }
.fx-split { display: grid; gap: 12px; min-height: 0; }
.fx-scroll { overflow: auto; flex: 1 1 0%; min-height: 0; background: #E2E8F0; border-radius: 6px; padding: 14px; }
.fx-stack { display: flex; align-items: center; justify-content: center; position: relative; }
.fx-region { flex: 1 1 auto; }
.fx-titled { display: flex; flex-direction: column; background: #FFFFFF; border: 1px solid #CBD5E1; border-radius: 8px; overflow: hidden; min-height: 0; }
.fx-titled-header { background: #F8FAFC; padding: 8px 12px; font-weight: 600; border-bottom: 1px solid #E2E8F0; color: #1E293B; }
.fx-titled-body { flex: 1 1 0%; display: flex; flex-direction: column; padding: 8px; min-height: 0; }
.fx-titled-body > .fx-textarea { flex: 1 1 0%; width: 100%; resize: none; }

/* Menu bar */
.fx-menu-bar { display: flex; background: #1E293B; color: #F8FAFC; padding: 2px 8px; gap: 4px; border-bottom: 1px solid #0F172A; user-select: none; }
.fx-menu { position: relative; }
.fx-menu-trigger { background: transparent; border: none; color: #F1F5F9; padding: 6px 10px; border-radius: 4px; cursor: pointer; font-size: 12.5px; }
.fx-menu-trigger:hover, .fx-menu.open .fx-menu-trigger { background: #334155; }
.fx-menu-dropdown { display: none; position: absolute; top: 100%; left: 0; min-width: 210px; background: #FFFFFF; color: #0F172A; border: 1px solid #CBD5E1; border-radius: 6px; box-shadow: 0 8px 24px rgba(15,23,42,0.18); z-index: 500; padding: 4px; }
.fx-menu.open .fx-menu-dropdown { display: flex; flex-direction: column; }
.fx-menu-item { text-align: left; background: transparent; border: none; padding: 7px 10px; border-radius: 4px; cursor: pointer; font-size: 12.5px; color: #0F172A; }
.fx-menu-item:hover { background: #EEF2FF; color: #4338CA; }
.fx-menu-sep { height: 1px; background: #E2E8F0; margin: 4px 6px; }

/* Tab pane */
.fx-tab-pane { display: flex; flex-direction: column; flex: 1 1 0%; min-height: 0; width: 100%; }
.fx-tab-headers { display: flex; gap: 4px; padding: 6px 12px 0 12px; background: #E2E8F0; border-bottom: 1px solid #CBD5E1; flex: 0 0 auto; }
.fx-tab-btn { background: transparent; border: 1px solid transparent; border-bottom: none; padding: 8px 16px; border-radius: 6px 6px 0 0; cursor: pointer; font-weight: 600; color: #475569; font-size: 13px; }
.fx-tab-btn:hover { background: #F1F5F9; color: #0F172A; }
.fx-tab-btn.active { background: #F1F5F9; color: #4338CA; border-color: #CBD5E1; position: relative; top: 1px; border-bottom: 2px solid #4F46E5; }
.fx-tab-contents { flex: 1 1 0%; min-height: 0; display: flex; flex-direction: column; }
.fx-tab-panel { display: none; flex: 1 1 0%; min-height: 0; }
.fx-tab-panel.active { display: flex; flex-direction: column; }
.fx-tab-panel > .fx-border-pane, .fx-tab-panel > .fx-vbox { flex: 1 1 0%; min-height: 0; }

/* Inputs y controles */
.fx-input, .fx-select, .fx-textarea {
  border: 1px solid #CBD5E1; border-radius: 6px; padding: 6px 10px;
  background: #FFFFFF; color: #0F172A; font-family: inherit; font-size: 13px; outline: none;
}
.fx-input:focus, .fx-select:focus, .fx-textarea:focus { border-color: #6366F1; box-shadow: 0 0 0 2px rgba(99,102,241,0.18); }
.fx-textarea { resize: none; line-height: 1.45; }
.fx-checkbox-wrap { display: inline-flex; align-items: center; gap: 6px; cursor: pointer; user-select: none; }
.fx-separator.horizontal { height: 1px; width: 100%; background: #CBD5E1; flex: 0 0 auto; }
.fx-separator.vertical { width: 1px; align-self: stretch; background: #CBD5E1; margin: 2px 2px; flex: 0 0 auto; }
button.fx-btn { font-family: inherit; font-weight: 600; border-radius: 6px; padding: 6px 14px; cursor: pointer; border: 1px solid transparent; transition: background .12s, transform .05s; white-space: nowrap; }
button.fx-btn:active:not(:disabled) { transform: translateY(1px); }
button.fx-btn:disabled { opacity: 0.45; cursor: not-allowed; }
.btn-accent { background: #4F46E5; color: #FFFFFF; }
.btn-accent:hover:not(:disabled) { background: #4338CA; }
.btn-secondary { background: #FFFFFF; color: #1E293B; border-color: #CBD5E1 !important; }
.btn-secondary:hover:not(:disabled) { background: #F8FAFC; border-color: #94A3B8 !important; }
.btn-danger-outline { background: #FFFFFF; color: #DC2626; border-color: #FCA5A5 !important; }
.btn-danger-outline:hover:not(:disabled) { background: #FEF2F2; }
.btn-cobrar { background: linear-gradient(135deg, #16A34A, #15803D); color: #FFFFFF; font-size: 15px; font-weight: 800; letter-spacing: .5px; box-shadow: 0 4px 12px rgba(22,163,74,0.25); }
.btn-cobrar:hover:not(:disabled) { filter: brightness(1.06); }
.btn-chip { background: #EEF2FF; color: #4338CA; border: 1px solid #C7D2FE !important; padding: 5px 10px; border-radius: 999px; font-size: 12px; }
.btn-chip:hover:not(:disabled) { background: #E0E7FF; }

/* Tablas */
.fx-table-wrap { border: 1px solid #CBD5E1; border-radius: 8px; background: #FFFFFF; overflow: auto; }
.fx-table { width: 100%; border-collapse: collapse; font-size: 12.5px; }
.fx-table thead th { position: sticky; top: 0; background: #F8FAFC; color: #334155; font-weight: 700; text-align: left; padding: 8px 10px; border-bottom: 2px solid #E2E8F0; z-index: 2; user-select: none; }
.fx-table tbody td { padding: 7px 10px; border-bottom: 1px solid #F1F5F9; vertical-align: middle; }
.fx-table tbody tr:nth-child(even) { background: #FAFBFC; }
.fx-table tbody tr:hover { background: #F1F5F9; cursor: pointer; }
.fx-table tbody tr.selected { background: #E0E7FF !important; color: #1E1B4B; }
.fx-table td.num, .fx-table th.num { text-align: right; font-variant-numeric: tabular-nums; }
.table-empty-msg { text-align: center; padding: 28px !important; color: #64748B; font-style: italic; }
.inline-qty { width: 64px; padding: 3px 6px; text-align: center; border: 1px solid #CBD5E1; border-radius: 4px; }

/* Badges de prioridad y alertas */
.badge { display: inline-block; padding: 2px 8px; border-radius: 999px; font-weight: 700; font-size: 11px; }
.badge-urgente { background: #FEE2E2; color: #B91C1C; }
.badge-pronto { background: #FEF3C7; color: #B45309; }
.badge-estable { background: #DCFCE7; color: #15803D; }
.badge-inactivo { background: #E2E8F0; color: #475569; }

/* Tarjetas laterales POS y vista previa */
.scanner-bar { background: #FFFFFF; padding: 10px 12px; border-radius: 8px; border: 1px solid #E2E8F0; }
.quick-services-bar { background: #FFFFFF; padding: 6px 12px; border-radius: 8px; border: 1px solid #E2E8F0; flex-wrap: wrap; }
.checkout-deck { background: #FFFFFF; border-left: 1px solid #CBD5E1; padding: 14px; }
.total-display-card { background: #0F172A; color: #FFFFFF; border-radius: 8px; padding: 12px 14px; }
.total-title { font-size: 11px; letter-spacing: 1px; color: #94A3B8; font-weight: 700; }
.total-amount { font-size: 28px; font-weight: 800; color: #4ADE80; font-variant-numeric: tabular-nums; }
.change-amount { font-size: 17px; font-weight: 800; color: #059669; }
.deck-section-title { font-size: 14px; font-weight: 800; color: #1E293B; }
.deck-value { font-weight: 700; font-variant-numeric: tabular-nums; }
.product-preview-card { background: #FFFFFF; border: 1px solid #CBD5E1; border-radius: 8px; padding: 12px; }
.preview-image-box { background: #F8FAFC; border: 1px dashed #CBD5E1; border-radius: 6px; padding: 6px; min-height: 155px; }
.preview-image-box img { max-width: 180px; max-height: 145px; object-fit: contain; }
.preview-title { font-weight: 700; color: #0F172A; }
.preview-price { font-size: 20px; font-weight: 800; color: #4F46E5; }
.preview-meta, .preview-code, .preview-hint { font-size: 12px; color: #64748B; }
.status-bar { background: #1E293B; color: #CBD5E1; font-size: 12px; }
.status-key { background: #334155; color: #F8FAFC; padding: 2px 6px; border-radius: 4px; font-weight: 700; font-size: 11px; }
.status-alert { color: #FBBF24; font-weight: 700; }
.status-active-tab { color: #A5B4FC; font-weight: 600; }
.font-mono { font-family: Consolas, monospace; font-weight: 700; font-size: 14px; }

/* Vista previa reporte multi-hoja */
.report-preview-host { display: flex; flex-direction: column; align-items: center; gap: 16px; transform-origin: top center; width: 100%; }
.rpt-placeholder { padding: 48px; color: #64748B; font-style: italic; background: #fff; border-radius: 8px; }
.rpt-sheet { width: 760px; max-width: 100%; background: #FFFFFF; border-radius: 4px; box-shadow: 0 4px 14px rgba(15,23,42,0.16); padding: 22px 24px; color: #0F172A; }
.rpt-header { display: flex; justify-content: space-between; align-items: center; background: #1E293B; color: #FFFFFF; padding: 12px 16px; border-radius: 6px; margin-bottom: 12px; }
.rpt-brand { display: flex; align-items: center; gap: 12px; }
.rpt-logo { width: 42px; height: 42px; object-fit: contain; background: #fff; border-radius: 4px; padding: 2px; }
.rpt-title { font-size: 15px; font-weight: 800; }
.rpt-subtitle { font-size: 11.5px; color: #CBD5E1; margin-top: 2px; }
.rpt-meta { text-align: right; font-size: 11px; color: #E2E8F0; }
.rpt-table { width: 100%; border-collapse: collapse; font-size: 11.5px; }
.rpt-table th { background: #6366F1; color: #FFFFFF; padding: 6px 8px; text-align: left; }
.rpt-table td { padding: 5px 8px; border-bottom: 1px solid #E2E8F0; }
.rpt-table tr.alt { background: #F8FAFC; }
.rpt-table th.num, .rpt-table td.num { text-align: right; font-variant-numeric: tabular-nums; }
.rpt-empty { text-align: center; padding: 20px; color: #64748B; }
.rpt-totals { display: flex; flex-wrap: wrap; gap: 14px; background: #EEF2FF; padding: 8px 12px; border-radius: 6px; margin-top: 10px; justify-content: flex-end; }
.rpt-total-item { display: flex; gap: 6px; font-size: 12px; }
.rpt-footer { display: flex; justify-content: space-between; margin-top: 12px; padding-top: 6px; border-top: 1px solid #CBD5E1; font-size: 10.5px; color: #64748B; }

/* Modales y toasts */
.hidden { display: none !important; }
.modal-backdrop { position: fixed; inset: 0; background: rgba(15,23,42,0.52); display: flex; align-items: center; justify-content: center; z-index: 900; padding: 16px; }
.modal-dialog { background: #FFFFFF; border-radius: 10px; min-width: 440px; max-width: 780px; width: 100%; max-height: 88vh; display: flex; flex-direction: column; box-shadow: 0 20px 50px rgba(15,23,42,0.3); overflow: hidden; }
.modal-header { background: #1E293B; color: #FFFFFF; padding: 12px 16px; display: flex; justify-content: space-between; align-items: center; font-weight: 700; }
.modal-close { background: transparent; border: none; color: #CBD5E1; font-size: 16px; cursor: pointer; }
.modal-body { padding: 16px; overflow: auto; display: flex; flex-direction: column; gap: 10px; }
.modal-footer { padding: 12px 16px; border-top: 1px solid #E2E8F0; display: flex; justify-content: flex-end; gap: 8px; background: #F8FAFC; }
.form-grid { display: grid; grid-template-columns: 140px 1fr; gap: 10px; align-items: center; }
.doc-pre { background: #0F172A; color: #E2E8F0; padding: 14px; border-radius: 8px; font-family: Consolas, monospace; font-size: 12.5px; overflow: auto; max-height: 55vh; white-space: pre; margin: 0; }
.toast-container { position: fixed; bottom: 42px; right: 18px; display: flex; flex-direction: column; gap: 8px; z-index: 1000; pointer-events: none; }
.toast { background: #1E293B; color: #FFFFFF; padding: 10px 16px; border-radius: 8px; box-shadow: 0 8px 20px rgba(15,23,42,0.25); font-weight: 600; border-left: 4px solid #6366F1; }
.toast.ok { border-left-color: #22C55E; }
.toast.err { border-left-color: #EF4444; background: #7F1D1D; }
.toast.warn { border-left-color: #F59E0B; }
"#;

const CLIENT_JS: &str = r#"
(function () {
  function post(payload) {
    if (window.ipc && typeof window.ipc.postMessage === 'function') {
      window.ipc.postMessage(JSON.stringify(payload));
    }
  }

  const state = {
    selectedRows: {},
    reportPages: [],
    reportPageIndex: 0,
    reportZoom: 1.0,
    totalActual: 0
  };

  function el(id) { return document.getElementById(id); }

  function updateCambioPreview() {
    const inp = el('txtPagaCon');
    const lbl = el('lblCambio');
    const metodo = el('cmbMetodoPago');
    if (!inp || !lbl) return;
    const paga = parseFloat((inp.value || '0').replace(',', '.')) || 0;
    const esEfec = !metodo || (metodo.value || 'Efectivo').toLowerCase() === 'efectivo';
    if (!esEfec) {
      lbl.textContent = '$ 0.00';
      return;
    }
    const cambio = Math.max(0, paga - state.totalActual);
    lbl.textContent = '$ ' + cambio.toFixed(2);
  }

  function activateTab(tabId) {
    document.querySelectorAll('.fx-tab-btn').forEach(b => {
      b.classList.toggle('active', b.dataset.tabTarget === tabId);
    });
    document.querySelectorAll('.fx-tab-panel').forEach(p => {
      p.classList.toggle('active', p.id === tabId);
    });
  }

  function wireDomEvents() {
    // Menus desplegables
    document.querySelectorAll('.fx-menu-trigger').forEach(trig => {
      trig.addEventListener('click', (e) => {
        e.stopPropagation();
        const menu = trig.closest('.fx-menu');
        const wasOpen = menu.classList.contains('open');
        document.querySelectorAll('.fx-menu.open').forEach(m => m.classList.remove('open'));
        if (!wasOpen) menu.classList.add('open');
      });
    });
    document.addEventListener('click', () => {
      document.querySelectorAll('.fx-menu.open').forEach(m => m.classList.remove('open'));
    });
    document.querySelectorAll('.fx-menu-item').forEach(mi => {
      mi.addEventListener('click', () => {
        document.querySelectorAll('.fx-menu.open').forEach(m => m.classList.remove('open'));
        post({ type: 'menu', id: mi.id || '', text: mi.dataset.text || mi.textContent.trim() });
      });
    });

    // Pestañas
    document.querySelectorAll('.fx-tab-btn').forEach(btn => {
      btn.addEventListener('click', () => {
        const target = btn.dataset.tabTarget;
        activateTab(target);
        post({ type: 'tabChanged', id: target, title: btn.textContent.trim() });
      });
    });

    // Botones
    document.querySelectorAll('button[id]').forEach(btn => {
      btn.addEventListener('click', () => {
        const payload = { type: 'click', id: btn.id };
        if (btn.id === 'txtCodigoBarras' || btn.id === 'btnAgregar') {
          payload.codigo = (el('txtCodigoBarras') || {}).value || '';
          payload.cantidad = (el('txtCantidad') || {}).value || '1';
        } else if (btn.id === 'btnCobrar') {
          payload.metodoPago = (el('cmbMetodoPago') || {}).value || 'Efectivo';
          payload.pagaCon = (el('txtPagaCon') || {}).value || '';
          payload.ticket = !!(el('chkTicket') && el('chkTicket').checked);
        } else if (btn.id === 'btnConsultarIA') {
          payload.pregunta = (el('txtPreguntaIA') || {}).value || '';
        } else if (btn.id === 'btnBuscarTicketDevolucion') {
          payload.value = (el('txtFolioDevolucion') || {}).value || '';
        }
        post(payload);
      });
    });

    // Inputs y Enter
    let debounceTimer = null;
    document.querySelectorAll('input[id], select[id]').forEach(inp => {
      inp.addEventListener('change', () => {
        if (inp.id === 'txtPagaCon' || inp.id === 'cmbMetodoPago') updateCambioPreview();
        post({
          type: 'change',
          id: inp.id,
          value: inp.type === 'checkbox' ? '' : inp.value,
          checked: !!inp.checked
        });
      });
      if (inp.type === 'text') {
        inp.addEventListener('input', () => {
          if (inp.id === 'txtPagaCon') updateCambioPreview();
          if (inp.id === 'txtBuscarCatalogo') {
            clearTimeout(debounceTimer);
            debounceTimer = setTimeout(() => {
              post({ type: 'change', id: inp.id, value: inp.value, checked: false });
            }, 180);
          }
        });
        inp.addEventListener('keydown', (e) => {
          if (e.key === 'Enter') {
            e.preventDefault();
            const payload = { type: 'enter', id: inp.id, value: inp.value };
            if (inp.id === 'txtCodigoBarras' || inp.id === 'txtCantidad') {
              payload.codigo = (el('txtCodigoBarras') || {}).value || '';
              payload.cantidad = (el('txtCantidad') || {}).value || '1';
            }
            post(payload);
          }
        });
      }
    });

    // Atajos globales
    document.addEventListener('keydown', (e) => {
      const modalOpen = !el('modalBackdrop').classList.contains('hidden');
      if (e.key === 'Escape' && modalOpen) {
        window.posUI.closeModal();
        return;
      }
      if (modalOpen) return;
      if (['F1', 'F2', 'F4', 'F12', 'Delete', 'Escape'].includes(e.key)) {
        const tag = (document.activeElement && document.activeElement.tagName) || '';
        if (e.key === 'Delete' && (tag === 'INPUT' || tag === 'TEXTAREA')) return;
        e.preventDefault();
        post({ type: 'shortcut', key: e.key });
      } else if (e.ctrlKey && (e.key === 'n' || e.key === 'N')) {
        e.preventDefault();
        post({ type: 'shortcut', key: 'Ctrl+N' });
      }
    });
  }

  function renderReportPage() {
    const host = el('imgVistaPreviaReporte');
    if (!host) return;
    if (!state.reportPages.length) {
      host.innerHTML = '<div class="rpt-placeholder">Seleccione un reporte y presione «Vista Previa»</div>';
      host.style.transform = 'scale(1)';
    } else {
      const idx = Math.max(0, Math.min(state.reportPageIndex, state.reportPages.length - 1));
      host.innerHTML = state.reportPages[idx];
      host.style.transform = 'scale(' + state.reportZoom.toFixed(2) + ')';
    }
    const lbl = el('lblPaginacionReporte');
    if (lbl) {
      lbl.textContent = state.reportPages.length
        ? 'Página ' + (state.reportPageIndex + 1) + ' de ' + state.reportPages.length
        : 'Página 0 de 0';
    }
    const btnPrev = el('btnPaginaAnterior');
    const btnNext = el('btnPaginaSiguiente');
    const btnZm = el('btnZoomMenos');
    const btnZp = el('btnZoomMas');
    if (btnPrev) btnPrev.disabled = state.reportPageIndex <= 0;
    if (btnNext) btnNext.disabled = state.reportPageIndex + 1 >= state.reportPages.length;
    if (btnZm) btnZm.disabled = !state.reportPages.length || state.reportZoom <= 0.6;
    if (btnZp) btnZp.disabled = !state.reportPages.length || state.reportZoom >= 1.6;
  }

  window.posUI = {
    selectTab(tabId) {
      activateTab(tabId);
    },
    setText(id, text) {
      const node = el(id);
      if (node) node.textContent = text;
    },
    setValue(id, val) {
      const node = el(id);
      if (node) node.value = val;
    },
    setChecked(id, chk) {
      const node = el(id);
      if (node) node.checked = !!chk;
    },
    setDisabled(id, dis) {
      const node = el(id);
      if (node) node.disabled = !!dis;
    },
    setVisible(id, vis) {
      const node = el(id);
      if (node) node.style.display = vis ? '' : 'none';
    },
    setImage(id, src) {
      const node = el(id);
      if (node && node.tagName === 'IMG') {
        node.src = src + '?t=' + Date.now();
        const ph = el('lblPreviewSinImagen');
        if (ph) ph.style.display = 'none';
      }
    },
    setTotal(totalNum) {
      state.totalActual = Number(totalNum) || 0;
      updateCambioPreview();
    },
    setSelectOptions(id, items, selected) {
      const sel = el(id);
      if (!sel) return;
      sel.innerHTML = '';
      (items || []).forEach(it => {
        const opt = document.createElement('option');
        if (typeof it === 'string') {
          opt.value = it;
          opt.textContent = it;
        } else {
          opt.value = it.value;
          opt.textContent = it.label;
        }
        if (selected !== undefined && selected !== null && opt.value === selected) {
          opt.selected = true;
        }
        sel.appendChild(opt);
      });
    },
    setTableRows(id, rows, selectedKey, emptyMsg) {
      const table = el(id);
      if (!table) return;
      const tbody = table.querySelector('tbody');
      if (!tbody) return;
      tbody.innerHTML = '';
      if (!rows || !rows.length) {
        const cols = table.querySelectorAll('thead th').length || 1;
        tbody.innerHTML = '<tr><td colspan="' + cols + '" class="table-empty-msg">' + (emptyMsg || 'Sin registros') + '</td></tr>';
        return;
      }
      rows.forEach((r, idx) => {
        const tr = document.createElement('tr');
        tr.dataset.rowKey = r.key || String(idx);
        tr.dataset.rowIndex = String(idx);
        if ((selectedKey && r.key === selectedKey) || (!selectedKey && state.selectedRows[id] === r.key)) {
          tr.classList.add('selected');
        }
        (r.cells || []).forEach(c => {
          const td = document.createElement('td');
          if (c.num) td.classList.add('num');
          if (c.badge) {
            const span = document.createElement('span');
            span.className = 'badge ' + c.badge;
            span.textContent = c.text;
            td.appendChild(span);
          } else if (c.qtyInput) {
            const inp = document.createElement('input');
            inp.type = 'number';
            inp.className = 'inline-qty';
            inp.min = '0';
            inp.max = String(c.max || 9999);
            inp.value = String(c.value || 0);
            inp.title = 'Disponible máx: ' + (c.max || 0);
            inp.addEventListener('change', () => {
              let v = parseInt(inp.value || '0', 10) || 0;
              if (v < 0) v = 0;
              if (v > (c.max || 0)) v = c.max || 0;
              inp.value = String(v);
              post({ type: 'devQty', codigo: r.key, value: v });
            });
            td.classList.add('num');
            td.appendChild(inp);
          } else {
            td.textContent = c.text;
          }
          tr.appendChild(td);
        });
        tr.addEventListener('click', (e) => {
          if (e.target && e.target.tagName === 'INPUT') return;
          tbody.querySelectorAll('tr.selected').forEach(x => x.classList.remove('selected'));
          tr.classList.add('selected');
          state.selectedRows[id] = tr.dataset.rowKey;
          post({ type: 'tableSelect', id: id, rowKey: tr.dataset.rowKey, rowIndex: idx });
        });
        tr.addEventListener('dblclick', (e) => {
          if (e.target && e.target.tagName === 'INPUT') return;
          post({ type: 'tableDblClick', id: id, rowKey: tr.dataset.rowKey, rowIndex: idx });
        });
        tbody.appendChild(tr);
      });
    },
    setAiChips(sugerencias) {
      const box = el('boxRecomendacionIA');
      const cont = el('contenedorChipsIA');
      if (!box || !cont) return;
      cont.innerHTML = '';
      if (!sugerencias || !sugerencias.length) {
        box.style.display = 'none';
        return;
      }
      box.style.display = 'flex';
      sugerencias.forEach(s => {
        const b = document.createElement('button');
        b.type = 'button';
        b.className = 'fx-btn btn-chip';
        b.textContent = '+ ' + s.nombre + ' ($' + Number(s.precio).toFixed(2) + ')';
        b.title = s.razon + ' (Stock: ' + s.stock + ')';
        b.addEventListener('click', () => {
          post({ type: 'agregarChipIA', codigo: s.codigo });
        });
        cont.appendChild(b);
      });
    },
    setReportPages(pages) {
      state.reportPages = pages || [];
      state.reportPageIndex = 0;
      state.reportZoom = 1.0;
      renderReportPage();
    },
    moveReportPage(delta) {
      const next = state.reportPageIndex + delta;
      if (next >= 0 && next < state.reportPages.length) {
        state.reportPageIndex = next;
        renderReportPage();
      }
    },
    zoomReport(delta) {
      state.reportZoom = Math.max(0.6, Math.min(1.6, state.reportZoom + delta));
      renderReportPage();
    },
    focusEl(id) {
      const n = el(id);
      if (n) { n.focus(); if (n.select) n.select(); }
    },
    toast(msg, kind) {
      const c = el('toastContainer');
      if (!c) return;
      const t = document.createElement('div');
      t.className = 'toast ' + (kind || 'ok');
      t.textContent = msg;
      c.appendChild(t);
      setTimeout(() => { t.remove(); }, 3400);
    },
    closeModal() {
      el('modalBackdrop').classList.add('hidden');
      el('modalBody').innerHTML = '';
      el('modalFooter').innerHTML = '';
    },
    openModal(spec) {
      const bd = el('modalBackdrop');
      el('modalTitle').textContent = spec.title || 'Papelería POS';
      const body = el('modalBody');
      const foot = el('modalFooter');
      body.innerHTML = '';
      foot.innerHTML = '';

      if (spec.kind === 'documento') {
        const pre = document.createElement('pre');
        pre.className = 'doc-pre';
        pre.textContent = spec.texto || '';
        body.appendChild(pre);
        const btnSave = document.createElement('button');
        btnSave.className = 'fx-btn btn-accent';
        btnSave.textContent = 'Guardar .TXT';
        btnSave.onclick = () => post({ type: 'guardarTxt', titulo: spec.title, texto: spec.texto });
        const btnClose = document.createElement('button');
        btnClose.className = 'fx-btn btn-secondary';
        btnClose.textContent = 'Cerrar';
        btnClose.onclick = () => window.posUI.closeModal();
        foot.append(btnSave, btnClose);
      } else if (spec.kind === 'promptNumber') {
        const lbl = document.createElement('label');
        lbl.textContent = spec.label || 'Valor:';
        const inp = document.createElement('input');
        inp.type = 'number';
        inp.step = spec.step || '1';
        inp.className = 'fx-input';
        inp.value = String(spec.value ?? '');
        body.append(lbl, inp);
        const submit = () => {
          post({ type: spec.action, index: spec.index, value: parseFloat(inp.value || '0') });
          window.posUI.closeModal();
        };
        inp.addEventListener('keydown', (e) => { if (e.key === 'Enter') submit(); });
        const bOk = document.createElement('button');
        bOk.className = 'fx-btn btn-accent';
        bOk.textContent = 'Aplicar';
        bOk.onclick = submit;
        const bCan = document.createElement('button');
        bCan.className = 'fx-btn btn-secondary';
        bCan.textContent = 'Cancelar';
        bCan.onclick = () => window.posUI.closeModal();
        foot.append(bCan, bOk);
        setTimeout(() => { inp.focus(); inp.select(); }, 30);
      } else if (spec.kind === 'producto') {
        const g = document.createElement('div');
        g.className = 'form-grid';
        const prod = spec.producto || {};
        const cats = spec.categorias || [];
        const addRow = (labelTxt, inputEl) => {
          const l = document.createElement('label');
          l.textContent = labelTxt;
          g.append(l, inputEl);
          return inputEl;
        };
        const fCod = addRow('Código:', document.createElement('input'));
        fCod.className = 'fx-input';
        fCod.value = prod.codigo || spec.codigoSugerido || '';
        if (spec.edicion) fCod.readOnly = true;

        const fNom = addRow('Nombre:', document.createElement('input'));
        fNom.className = 'fx-input';
        fNom.value = prod.nombre || '';

        const fCat = addRow('Categoría:', document.createElement('select'));
        fCat.className = 'fx-select';
        const fSub = addRow('Subcategoría:', document.createElement('select'));
        fSub.className = 'fx-select';

        const fillSubs = (catName, wantedSub) => {
          fSub.innerHTML = '';
          const found = cats.find(c => c.nombre === catName);
          const list = (found && found.subcategorias) ? found.subcategorias : ['General'];
          list.forEach(s => {
            const o = document.createElement('option');
            o.value = s; o.textContent = s;
            if (s === wantedSub) o.selected = true;
            fSub.appendChild(o);
          });
        };
        cats.forEach(c => {
          const o = document.createElement('option');
          o.value = c.nombre; o.textContent = c.nombre;
          if (c.nombre === prod.categoria) o.selected = true;
          fCat.appendChild(o);
        });
        fillSubs(fCat.value, prod.subcategoria || '');
        fCat.addEventListener('change', () => fillSubs(fCat.value, ''));

        const fPre = addRow('Precio ($):', document.createElement('input'));
        fPre.type = 'number'; fPre.step = '0.5'; fPre.className = 'fx-input';
        fPre.value = prod.precio ?? '0';

        const fStk = addRow('Stock Actual:', document.createElement('input'));
        fStk.type = 'number'; fStk.className = 'fx-input';
        fStk.value = prod.stock ?? '10';

        const fMin = addRow('Stock Mínimo:', document.createElement('input'));
        fMin.type = 'number'; fMin.className = 'fx-input';
        fMin.value = prod.stock_minimo ?? '5';

        const fEst = addRow('Estado:', document.createElement('select'));
        fEst.className = 'fx-select';
        ['Activo', 'Inactivo'].forEach(est => {
          const o = document.createElement('option');
          o.value = est; o.textContent = est;
          if (est === (prod.estado || 'Activo')) o.selected = true;
          fEst.appendChild(o);
        });

        body.appendChild(g);
        const bSave = document.createElement('button');
        bSave.className = 'fx-btn btn-accent';
        bSave.textContent = 'Guardar Producto';
        bSave.onclick = () => {
          post({
            type: 'guardarProducto',
            producto: {
              codigo: fCod.value.trim(),
              nombre: fNom.value.trim(),
              categoria: fCat.value,
              subcategoria: fSub.value || 'General',
              precio: parseFloat(fPre.value || '0') || 0,
              stock: parseInt(fStk.value || '0', 10) || 0,
              stock_minimo: parseInt(fMin.value || '0', 10) || 0,
              estado: fEst.value,
              imagen: prod.imagen || 'default.png'
            }
          });
          window.posUI.closeModal();
        };
        const bCan = document.createElement('button');
        bCan.className = 'fx-btn btn-secondary';
        bCan.textContent = 'Cancelar';
        bCan.onclick = () => window.posUI.closeModal();
        foot.append(bCan, bSave);
      } else if (spec.kind === 'movimiento') {
        const g = document.createElement('div');
        g.className = 'form-grid';
        const l1 = document.createElement('label'); l1.textContent = 'Producto:';
        const v1 = document.createElement('strong'); v1.textContent = '[' + spec.codigo + '] ' + spec.nombre + ' (Actual: ' + spec.stockActual + ')';
        const l2 = document.createElement('label'); l2.textContent = spec.tipo === 'Ajuste' ? 'Nuevo Stock:' : 'Cantidad:';
        const iCant = document.createElement('input'); iCant.type = 'number'; iCant.className = 'fx-input';
        iCant.value = spec.tipo === 'Ajuste' ? String(spec.stockActual) : '1';
        const l3 = document.createElement('label'); l3.textContent = 'Motivo:';
        const iMot = document.createElement('input'); iMot.type = 'text'; iMot.className = 'fx-input';
        iMot.placeholder = spec.tipo + ' en almacén';
        g.append(l1, v1, l2, iCant, l3, iMot);
        body.appendChild(g);
        const bOk = document.createElement('button');
        bOk.className = 'fx-btn btn-accent';
        bOk.textContent = 'Registrar ' + spec.tipo;
        bOk.onclick = () => {
          post({
            type: 'confirmarMovimiento',
            codigo: spec.codigo,
            tipo: spec.tipo,
            cantidad: parseInt(iCant.value || '0', 10) || 0,
            motivo: iMot.value.trim()
          });
          window.posUI.closeModal();
        };
        const bCan = document.createElement('button');
        bCan.className = 'fx-btn btn-secondary';
        bCan.textContent = 'Cancelar';
        bCan.onclick = () => window.posUI.closeModal();
        foot.append(bCan, bOk);
      } else if (spec.kind === 'buscarF2') {
        const qInp = document.createElement('input');
        qInp.type = 'text'; qInp.className = 'fx-input';
        qInp.placeholder = 'Filtrar por código, nombre o categoría...';
        const listDiv = document.createElement('div');
        listDiv.className = 'fx-table-wrap';
        listDiv.style.maxHeight = '45vh';
        const tbl = document.createElement('table');
        tbl.className = 'fx-table';
        tbl.innerHTML = '<thead><tr><th>Código</th><th>Nombre</th><th>Categoría</th><th class="num">Precio</th><th class="num">Stock</th></tr></thead><tbody></tbody>';
        const tbody = tbl.querySelector('tbody');
        const render = (filtro) => {
          const fl = (filtro || '').toLowerCase();
          tbody.innerHTML = '';
          (spec.productos || []).filter(p =>
            !fl || p.codigo.toLowerCase().includes(fl) || p.nombre.toLowerCase().includes(fl) || p.categoria.toLowerCase().includes(fl)
          ).slice(0, 60).forEach(p => {
            const tr = document.createElement('tr');
            tr.innerHTML = '<td>' + p.codigo + '</td><td>' + p.nombre + '</td><td>' + p.categoria + '</td><td class="num">$' + Number(p.precio).toFixed(2) + '</td><td class="num">' + p.stock + '</td>';
            tr.ondblclick = () => {
              post({ type: 'agregarDesdeModalF2', codigo: p.codigo });
              window.posUI.closeModal();
            };
            tr.onclick = () => {
              tbody.querySelectorAll('tr').forEach(x => x.classList.remove('selected'));
              tr.classList.add('selected');
              tbl.dataset.sel = p.codigo;
            };
            tbody.appendChild(tr);
          });
        };
        qInp.oninput = () => render(qInp.value);
        render('');
        listDiv.appendChild(tbl);
        body.append(qInp, listDiv);
        const bAdd = document.createElement('button');
        bAdd.className = 'fx-btn btn-accent';
        bAdd.textContent = 'Agregar al Carrito';
        bAdd.onclick = () => {
          if (tbl.dataset.sel) {
            post({ type: 'agregarDesdeModalF2', codigo: tbl.dataset.sel });
            window.posUI.closeModal();
          }
        };
        const bClose = document.createElement('button');
        bClose.className = 'fx-btn btn-secondary';
        bClose.textContent = 'Cerrar';
        bClose.onclick = () => window.posUI.closeModal();
        foot.append(bClose, bAdd);
        setTimeout(() => qInp.focus(), 30);
      } else if (spec.kind === 'categorias') {
        const cats = spec.categorias || [];
        const wrap = document.createElement('div');
        wrap.style.display = 'grid';
        wrap.style.gridTemplateColumns = '1fr 1fr';
        wrap.style.gap = '12px';

        // Columna Categorias
        const col1 = document.createElement('div');
        col1.innerHTML = '<strong>Categorías (' + cats.length + ')</strong>';
        const selCat = document.createElement('select');
        selCat.className = 'fx-select';
        selCat.size = 7;
        selCat.style.width = '100%';
        cats.forEach(c => {
          const o = document.createElement('option');
          o.value = String(c.id);
          o.textContent = c.nombre;
          selCat.appendChild(o);
        });
        const inCatNom = document.createElement('input');
        inCatNom.className = 'fx-input'; inCatNom.placeholder = 'Nombre de categoría...';
        inCatNom.style.marginTop = '6px'; inCatNom.style.width = '100%';
        const rowCatBtn = document.createElement('div');
        rowCatBtn.style.display = 'flex'; rowCatBtn.style.gap = '6px'; rowCatBtn.style.marginTop = '6px';
        const bAddCat = document.createElement('button'); bAddCat.className = 'fx-btn btn-accent'; bAddCat.textContent = '+ Agregar';
        const bRenCat = document.createElement('button'); bRenCat.className = 'fx-btn btn-secondary'; bRenCat.textContent = 'Renombrar';
        const bDelCat = document.createElement('button'); bDelCat.className = 'fx-btn btn-danger-outline'; bDelCat.textContent = 'Eliminar';
        rowCatBtn.append(bAddCat, bRenCat, bDelCat);
        col1.append(selCat, inCatNom, rowCatBtn);

        // Columna Subcategorias
        const col2 = document.createElement('div');
        col2.innerHTML = '<strong>Subcategorías</strong>';
        const selSub = document.createElement('select');
        selSub.className = 'fx-select';
        selSub.size = 7;
        selSub.style.width = '100%';
        const fillSubList = () => {
          selSub.innerHTML = '';
          const catObj = cats.find(c => String(c.id) === selCat.value);
          if (catObj) {
            inCatNom.value = catObj.nombre;
            (catObj.subcategorias || []).forEach(s => {
              const o = document.createElement('option');
              o.value = s; o.textContent = s;
              selSub.appendChild(o);
            });
          }
        };
        if (cats.length) { selCat.selectedIndex = 0; fillSubList(); }
        selCat.onchange = fillSubList;

        const inSubNom = document.createElement('input');
        inSubNom.className = 'fx-input'; inSubNom.placeholder = 'Nombre de subcategoría...';
        inSubNom.style.marginTop = '6px'; inSubNom.style.width = '100%';
        const rowSubBtn = document.createElement('div');
        rowSubBtn.style.display = 'flex'; rowSubBtn.style.gap = '6px'; rowSubBtn.style.marginTop = '6px';
        const bAddSub = document.createElement('button'); bAddSub.className = 'fx-btn btn-accent'; bAddSub.textContent = '+ Añadir';
        const bDelSub = document.createElement('button'); bDelSub.className = 'fx-btn btn-danger-outline'; bDelSub.textContent = 'Eliminar Sub';
        rowSubBtn.append(bAddSub, bDelSub);
        col2.append(selSub, inSubNom, rowSubBtn);

        bAddCat.onclick = () => {
          post({ type: 'catAccion', accion: 'agregarCat', nombre: inCatNom.value.trim() });
          window.posUI.closeModal();
        };
        bRenCat.onclick = () => {
          post({ type: 'catAccion', accion: 'renombrarCat', id: parseInt(selCat.value || '0', 10), nombre: inCatNom.value.trim() });
          window.posUI.closeModal();
        };
        bDelCat.onclick = () => {
          post({ type: 'catAccion', accion: 'eliminarCat', id: parseInt(selCat.value || '0', 10) });
          window.posUI.closeModal();
        };
        bAddSub.onclick = () => {
          post({ type: 'catAccion', accion: 'agregarSub', idCat: parseInt(selCat.value || '0', 10), nombre: inSubNom.value.trim() });
          window.posUI.closeModal();
        };
        bDelSub.onclick = () => {
          post({ type: 'catAccion', accion: 'eliminarSub', idCat: parseInt(selCat.value || '0', 10), nombre: selSub.value || '' });
          window.posUI.closeModal();
        };

        wrap.append(col1, col2);
        body.appendChild(wrap);
        const bClose = document.createElement('button');
        bClose.className = 'fx-btn btn-secondary'; bClose.textContent = 'Cerrar';
        bClose.onclick = () => window.posUI.closeModal();
        foot.appendChild(bClose);
      } else if (spec.kind === 'ayuda') {
        const pre = document.createElement('pre');
        pre.className = 'doc-pre';
        pre.textContent = spec.texto || '';
        body.appendChild(pre);
        const bOk = document.createElement('button');
        bOk.className = 'fx-btn btn-accent'; bOk.textContent = 'Entendido';
        bOk.onclick = () => window.posUI.closeModal();
        foot.appendChild(bOk);
      }

      bd.classList.remove('hidden');
    }
  };

  document.addEventListener('DOMContentLoaded', () => {
    wireDomEvents();
    post({ type: 'ready' });
  });
})();
"#;

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn prueba_carga_xml_y_css() {
        let loader = VistaLoader::new(env!("CARGO_MANIFEST_DIR"));
        let cargada = loader.cargar().expect("Debe cargar PuntoDeVenta.xml y estilos.css");
        assert_eq!(cargada.tabs.len(), 6, "Debe haber 6 pestañas principales");
        assert!(cargada.ids_encontrados.contains(&"txtCodigoBarras".to_string()));
        assert!(cargada.ids_encontrados.contains(&"tblProductos".to_string()));
        assert!(cargada.ids_encontrados.contains(&"tblReabastecimiento".to_string()));
        assert!(cargada.ids_encontrados.contains(&"imgVistaPreviaReporte".to_string()));
        assert!(cargada.html.contains("btn-accent"));
        println!("TABS={:?}", cargada.tabs);
        println!("IDS={:?}", cargada.ids_encontrados);
    }
}
