use std::collections::HashSet;

use serde::Serialize;

// Puerta de enlace entre los controladores Rust y los elementos declarados en PuntoDeVenta.xml.
pub struct VistaControlador {
    ids_xml: HashSet<String>,
}

impl VistaControlador {
    pub fn new(ids_encontrados: Vec<String>) -> Self {
        Self {
            ids_xml: ids_encontrados.into_iter().collect(),
        }
    }

    pub fn verificar_controles_principales(&self) -> Vec<&'static str> {
        let requeridos = [
            "lblFechaHora",
            "lblSesion",
            "tabPanePrincipal",
            "tabVentas",
            "tabProductos",
            "tabInventario",
            "tabDevoluciones",
            "tabReportes",
            "tabAsistenteIA",
            "txtCodigoBarras",
            "txtCantidad",
            "tblProductos",
            "btnCobrar",
            "tblCatalogoProductos",
            "imgProductoPreview",
            "tblInventario",
            "tblDevoluciones",
            "cmbTipoReporte",
            "imgVistaPreviaReporte",
            "tblReabastecimiento",
            "lblAlertaStock",
            "lblMensajeEstado",
        ];
        requeridos
            .into_iter()
            .filter(|id| !self.ids_xml.contains(*id))
            .collect()
    }

    pub fn js_set_text(id: &str, text: &str) -> String {
        format!(
            "window.posUI.setText({}, {});",
            json(id),
            json(text)
        )
    }

    pub fn js_set_value(id: &str, val: &str) -> String {
        format!(
            "window.posUI.setValue({}, {});",
            json(id),
            json(val)
        )
    }

    pub fn js_set_checked(id: &str, checked: bool) -> String {
        format!("window.posUI.setChecked({}, {});", json(id), checked)
    }

    pub fn js_set_disabled(id: &str, disabled: bool) -> String {
        format!("window.posUI.setDisabled({}, {});", json(id), disabled)
    }

    pub fn js_set_visible(id: &str, visible: bool) -> String {
        format!("window.posUI.setVisible({}, {});", json(id), visible)
    }

    pub fn js_set_image(id: &str, url: &str) -> String {
        format!("window.posUI.setImage({}, {});", json(id), json(url))
    }

    pub fn js_set_total(total: f64) -> String {
        format!("window.posUI.setTotal({total:.2});")
    }

    pub fn js_set_select_options<T: Serialize>(
        id: &str,
        items: &[T],
        selected: Option<&str>,
    ) -> String {
        format!(
            "window.posUI.setSelectOptions({}, {}, {});",
            json(id),
            serde_json::to_string(items).unwrap_or_else(|_| "[]".to_string()),
            match selected {
                Some(s) => json(s),
                None => "null".to_string(),
            }
        )
    }

    pub fn js_set_table_rows<T: Serialize>(
        id: &str,
        rows: &[T],
        selected_key: Option<&str>,
        empty_msg: &str,
    ) -> String {
        format!(
            "window.posUI.setTableRows({}, {}, {}, {});",
            json(id),
            serde_json::to_string(rows).unwrap_or_else(|_| "[]".to_string()),
            match selected_key {
                Some(s) => json(s),
                None => "null".to_string(),
            },
            json(empty_msg)
        )
    }

    pub fn js_set_report_pages(pages: &[String]) -> String {
        format!(
            "window.posUI.setReportPages({});",
            serde_json::to_string(pages).unwrap_or_else(|_| "[]".to_string())
        )
    }

    pub fn js_set_ai_chips<T: Serialize>(sugerencias: &[T]) -> String {
        format!(
            "window.posUI.setAiChips({});",
            serde_json::to_string(sugerencias).unwrap_or_else(|_| "[]".to_string())
        )
    }

    pub fn js_select_tab(tab_id: &str) -> String {
        format!("window.posUI.selectTab({});", json(tab_id))
    }

    pub fn js_focus(id: &str) -> String {
        format!("window.posUI.focusEl({});", json(id))
    }

    pub fn js_toast(msg: &str, kind: &str) -> String {
        format!("window.posUI.toast({}, {});", json(msg), json(kind))
    }

    pub fn js_open_modal<T: Serialize>(spec: &T) -> String {
        format!(
            "window.posUI.openModal({});",
            serde_json::to_string(spec).unwrap_or_else(|_| "{}".to_string())
        )
    }
}

fn json(s: &str) -> String {
    serde_json::to_string(s).unwrap_or_else(|_| "\"\"".to_string())
}
