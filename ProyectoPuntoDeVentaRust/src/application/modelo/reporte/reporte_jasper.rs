use std::collections::{BTreeMap, HashMap, HashSet};
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::Arc;

use chrono::Local;

use super::i_reporte::IReporte;
use super::reporte_base::{ParametrosReporte, ReporteBase, ResultadoReporte};
use crate::application::modelo::datos::repositorio_datos::normalizar_texto;
use crate::application::modelo::datos::RepositorioDatos;
use crate::application::modelo::producto::Producto;

// Catalogo completo de las 13 plantillas JRXML del sistema.
pub const CATALOGO_REPORTES: &[(&str, &str)] = &[
    ("inv_general", "Inventario: Catálogo General Completo"),
    ("inv_bajo_stock", "Inventario: Productos con Bajo Stock"),
    ("inv_por_categoria", "Inventario: Existencias por Categoría"),
    ("inv_por_subcategoria", "Inventario: Existencias por Subcategoría"),
    ("vta_diarias", "Ventas: Corte Diario de Ventas"),
    ("vta_por_periodo", "Ventas: Detalle por Período"),
    ("vta_mas_vendidos", "Ventas: Productos Más Vendidos"),
    ("vta_por_categoria", "Ventas: Ingresos por Categoría"),
    ("dev_por_periodo", "Devoluciones: Historial por Período"),
    ("dev_productos_devueltos", "Devoluciones: Productos Devueltos"),
    ("exe_estadisticas_generales", "Ejecutivo: Estadísticas Generales del Negocio"),
    ("exe_ingresos_periodo", "Ejecutivo: Ingresos Diarios por Período"),
    ("exe_comparativo_mensual", "Ejecutivo: Comparativo Mensual de Ventas"),
];

struct MetaJrxml {
    archivo: String,
    query: String,
    campos: Vec<String>,
}

// Motor de reportes basado en plantillas .jrxml, consultas sobre Access ODBC y exportacion PDF.
pub struct ReporteJasper {
    repo: Arc<RepositorioDatos>,
    raiz_proyecto: PathBuf,
}

impl ReporteJasper {
    pub fn new(repo: Arc<RepositorioDatos>, raiz_proyecto: impl Into<PathBuf>) -> Self {
        Self {
            repo,
            raiz_proyecto: raiz_proyecto.into(),
        }
    }

    pub fn catalogo() -> &'static [(&'static str, &'static str)] {
        CATALOGO_REPORTES
    }

    pub fn resolver_clave(clave_o_nombre: &str) -> &'static str {
        let q = clave_o_nombre.trim();
        for (clave, nombre) in CATALOGO_REPORTES {
            if q.eq_ignore_ascii_case(clave) || q.eq_ignore_ascii_case(nombre) {
                return clave;
            }
        }
        "inv_general"
    }

    pub fn nombre_amigable(clave: &str) -> &'static str {
        for (c, nom) in CATALOGO_REPORTES {
            if c.eq_ignore_ascii_case(clave) {
                return nom;
            }
        }
        "Inventario: Catálogo General Completo"
    }

    pub fn ruta_logo(&self) -> Option<PathBuf> {
        let cand = self.raiz_proyecto.join("reportes").join("logo_papeleria.png");
        if cand.is_file() {
            Some(cand)
        } else {
            None
        }
    }

    pub fn exportar_pdf(&self, resultado: &ResultadoReporte, destino: &Path) -> Result<(), String> {
        let logo = self.ruta_logo();
        ReporteBase::exportar_pdf(resultado, destino, logo.as_deref())
    }

    fn leer_metadata_jrxml(&self, clave: &str) -> MetaJrxml {
        let archivo = format!("{clave}.jrxml");
        let ruta = self.raiz_proyecto.join("reportes").join(&archivo);
        let Ok(contenido) = fs::read_to_string(&ruta) else {
            return MetaJrxml {
                archivo,
                query: "Consulta directa RepositorioDatos".to_string(),
                campos: Vec::new(),
            };
        };

        let Ok(doc) = roxmltree::Document::parse(&contenido) else {
            return MetaJrxml {
                archivo,
                query: "Plantilla JRXML (parse parcial)".to_string(),
                campos: Vec::new(),
            };
        };

        let mut query = String::new();
        let mut campos = Vec::new();
        for node in doc.descendants() {
            if node.is_element() {
                if node.tag_name().name() == "queryString" {
                    if let Some(txt) = node.text() {
                        query = txt.split_whitespace().collect::<Vec<_>>().join(" ");
                    }
                } else if node.tag_name().name() == "field" {
                    if let Some(name) = node.attribute("name") {
                        let cls = node.attribute("class").unwrap_or("String");
                        let short_cls = cls.rsplit('.').next().unwrap_or(cls);
                        campos.push(format!("{name}:{short_cls}"));
                    }
                }
            }
        }
        MetaJrxml {
            archivo,
            query,
            campos,
        }
    }
}

impl IReporte for ReporteJasper {
    fn generar(&self, params: &ParametrosReporte) -> Result<ResultadoReporte, String> {
        let clave = Self::resolver_clave(&params.clave);
        let titulo = Self::nombre_amigable(clave).to_string();
        let meta = self.leer_metadata_jrxml(clave);

        let f_ini = normalizar_fecha_inicio(&params.fecha_inicio);
        let f_fin = normalizar_fecha_fin(&params.fecha_fin);
        let cat_filtro = params.categoria.trim();
        let sub_filtro = params.subcategoria.trim();

        let todas_cats = cat_filtro.is_empty()
            || cat_filtro.eq_ignore_ascii_case("Todas las categorías")
            || cat_filtro.eq_ignore_ascii_case("Todas");
        let todas_subs = sub_filtro.is_empty() || sub_filtro.eq_ignore_ascii_case("Todas");

        let (subtitulo, columnas, alineaciones_derecha, filas, resumen_totales) = match clave {
            "inv_general" => {
                let prods = self.repo.listar_todos_productos()?;
                let valor: f64 = prods.iter().map(|p| p.precio * f64::from(p.stock.max(0))).sum();
                let activos = prods.iter().filter(|p| p.estado == "Activo").count();
                let rows = prods
                    .iter()
                    .map(|p| {
                        vec![
                            p.codigo.clone(),
                            p.nombre.clone(),
                            p.categoria.clone(),
                            p.subcategoria.clone(),
                            format!("${:.2}", p.precio),
                            p.stock.to_string(),
                            p.stock_minimo.to_string(),
                            p.estado.clone(),
                        ]
                    })
                    .collect();
                (
                    "Todos los artículos registrados en el catálogo".to_string(),
                    s_vec(&["Código", "Nombre", "Categoría", "Subcategoría", "Precio", "Stock", "Mínimo", "Estado"]),
                    vec![false, false, false, false, true, true, true, false],
                    rows,
                    vec![
                        ("Total artículos".into(), prods.len().to_string()),
                        ("Activos".into(), activos.to_string()),
                        ("Valor inventario".into(), format!("${:.2}", valor)),
                    ],
                )
            }
            "inv_bajo_stock" => {
                let prods: Vec<Producto> = self
                    .repo
                    .listar_productos_activos()?
                    .into_iter()
                    .filter(|p| !p.codigo.starts_with("SRV-") && p.stock <= p.stock_minimo)
                    .collect();
                let mut ordenados = prods;
                ordenados.sort_by(|a, b| (b.stock_minimo - b.stock).cmp(&(a.stock_minimo - a.stock)));
                let deficit_total: i32 = ordenados.iter().map(|p| (p.stock_minimo - p.stock).max(0)).sum();
                let rows = ordenados
                    .iter()
                    .map(|p| {
                        let def = (p.stock_minimo - p.stock).max(0);
                        vec![
                            p.codigo.clone(),
                            p.nombre.clone(),
                            p.categoria.clone(),
                            p.stock.to_string(),
                            p.stock_minimo.to_string(),
                            def.to_string(),
                        ]
                    })
                    .collect();
                (
                    "Artículos activos con existencias iguales o menores al stock mínimo".to_string(),
                    s_vec(&["Código", "Producto", "Categoría", "Stock", "Mínimo", "Déficit"]),
                    vec![false, false, false, true, true, true],
                    rows,
                    vec![
                        ("Alertas críticas".into(), ordenados.len().to_string()),
                        ("Déficit acumulado".into(), format!("{deficit_total} uds")),
                    ],
                )
            }
            "inv_por_categoria" => {
                let prods = self.repo.buscar_productos("", Some(cat_filtro), None, false)?;
                let valor: f64 = prods.iter().map(|p| p.precio * f64::from(p.stock.max(0))).sum();
                let rows = prods
                    .iter()
                    .map(|p| {
                        vec![
                            p.codigo.clone(),
                            p.nombre.clone(),
                            p.categoria.clone(),
                            p.subcategoria.clone(),
                            format!("${:.2}", p.precio),
                            p.stock.to_string(),
                            p.stock_minimo.to_string(),
                            p.estado.clone(),
                        ]
                    })
                    .collect();
                (
                    format!(
                        "Categoría: {}",
                        if todas_cats { "Todas las categorías" } else { cat_filtro }
                    ),
                    s_vec(&["Código", "Nombre", "Categoría", "Subcategoría", "Precio", "Stock", "Mínimo", "Estado"]),
                    vec![false, false, false, false, true, true, true, false],
                    rows,
                    vec![
                        ("Artículos".into(), prods.len().to_string()),
                        ("Valorizado".into(), format!("${:.2}", valor)),
                    ],
                )
            }
            "inv_por_subcategoria" => {
                let prods = self.repo.buscar_productos(
                    "",
                    Some(cat_filtro),
                    Some(sub_filtro),
                    false,
                )?;
                let valor: f64 = prods.iter().map(|p| p.precio * f64::from(p.stock.max(0))).sum();
                let rows = prods
                    .iter()
                    .map(|p| {
                        vec![
                            p.codigo.clone(),
                            p.nombre.clone(),
                            p.categoria.clone(),
                            p.subcategoria.clone(),
                            format!("${:.2}", p.precio),
                            p.stock.to_string(),
                            p.stock_minimo.to_string(),
                            p.estado.clone(),
                        ]
                    })
                    .collect();
                (
                    format!(
                        "Categoría: {} | Subcategoría: {}",
                        if todas_cats { "Todas" } else { cat_filtro },
                        if todas_subs { "Todas" } else { sub_filtro }
                    ),
                    s_vec(&["Código", "Nombre", "Categoría", "Subcategoría", "Precio", "Stock", "Mínimo", "Estado"]),
                    vec![false, false, false, false, true, true, true, false],
                    rows,
                    vec![
                        ("Artículos".into(), prods.len().to_string()),
                        ("Valorizado".into(), format!("${:.2}", valor)),
                    ],
                )
            }
            "vta_diarias" => {
                let dia = Local::now().format("%Y-%m-%d").to_string();
                let dia_target = if params.fecha_inicio.trim().len() >= 10 {
                    params.fecha_inicio.trim()[..10].to_string()
                } else {
                    dia
                };
                let ventas: Vec<_> = self
                    .repo
                    .listar_ventas()?
                    .into_iter()
                    .filter(|v| v.fecha_hora.format("%Y-%m-%d").to_string() == dia_target)
                    .collect();
                let total: f64 = ventas.iter().map(|v| v.total).sum();
                let iva: f64 = ventas.iter().map(|v| v.iva).sum();
                let rows = ventas
                    .iter()
                    .map(|v| {
                        vec![
                            v.folio.clone(),
                            v.fecha_hora.format("%Y-%m-%d %H:%M").to_string(),
                            v.cajero.clone(),
                            v.metodo_pago.clone(),
                            format!("${:.2}", v.subtotal),
                            format!("${:.2}", v.descuento_total),
                            format!("${:.2}", v.iva),
                            format!("${:.2}", v.total),
                        ]
                    })
                    .collect();
                (
                    format!("Fecha de corte: {dia_target}"),
                    s_vec(&["Folio", "Fecha/Hora", "Cajero", "Método", "Subtotal", "Desc.", "IVA", "Total"]),
                    vec![false, false, false, false, true, true, true, true],
                    rows,
                    vec![
                        ("Tickets".into(), ventas.len().to_string()),
                        ("IVA acumulado".into(), format!("${:.2}", iva)),
                        ("Total del día".into(), format!("${:.2}", total)),
                    ],
                )
            }
            "vta_por_periodo" => {
                let ventas: Vec<_> = self
                    .repo
                    .listar_ventas()?
                    .into_iter()
                    .filter(|v| {
                        let s = v.fecha_hora.format("%Y-%m-%d %H:%M:%S").to_string();
                        s >= f_ini && s <= f_fin
                    })
                    .collect();
                let total: f64 = ventas.iter().map(|v| v.total).sum();
                let rows = ventas
                    .iter()
                    .map(|v| {
                        vec![
                            v.folio.clone(),
                            v.fecha_hora.format("%Y-%m-%d %H:%M").to_string(),
                            v.cajero.clone(),
                            v.metodo_pago.clone(),
                            format!("${:.2}", v.subtotal),
                            format!("${:.2}", v.descuento_total),
                            format!("${:.2}", v.iva),
                            format!("${:.2}", v.total),
                        ]
                    })
                    .collect();
                (
                    format!("Período: {} al {}", &f_ini[..10], &f_fin[..10]),
                    s_vec(&["Folio", "Fecha/Hora", "Cajero", "Método", "Subtotal", "Desc.", "IVA", "Total"]),
                    vec![false, false, false, false, true, true, true, true],
                    rows,
                    vec![
                        ("Total tickets".into(), ventas.len().to_string()),
                        ("Ingreso total".into(), format!("${:.2}", total)),
                    ],
                )
            }
            "vta_mas_vendidos" => {
                let ventas = self.repo.listar_ventas()?;
                let mut agg: HashMap<String, (String, i32, f64)> = HashMap::new();
                for v in ventas {
                    let s = v.fecha_hora.format("%Y-%m-%d %H:%M:%S").to_string();
                    if s < f_ini || s > f_fin {
                        continue;
                    }
                    for i in v.items {
                        let e = agg.entry(i.codigo).or_insert((i.descripcion, 0, 0.0));
                        e.1 += i.cantidad;
                        e.2 += i.importe;
                    }
                }
                let mut ranking: Vec<_> = agg.into_iter().collect();
                ranking.sort_by(|a, b| b.1 .1.cmp(&a.1 .1));
                let total_u: i32 = ranking.iter().map(|(_, (_, u, _))| *u).sum();
                let total_m: f64 = ranking.iter().map(|(_, (_, _, m))| *m).sum();
                let rows = ranking
                    .into_iter()
                    .map(|(cod, (desc, u, m))| vec![cod, desc, u.to_string(), format!("${:.2}", m)])
                    .collect();
                (
                    format!("Período: {} al {}", &f_ini[..10], &f_fin[..10]),
                    s_vec(&["Código", "Descripción", "Unidades Vendidas", "Ingreso Total"]),
                    vec![false, false, true, true],
                    rows,
                    vec![
                        ("Total unidades".into(), total_u.to_string()),
                        ("Monto generado".into(), format!("${:.2}", total_m)),
                    ],
                )
            }
            "vta_por_categoria" => {
                let prods = self.repo.listar_todos_productos()?;
                let cat_map: HashMap<String, String> = prods
                    .into_iter()
                    .map(|p| (p.codigo.to_uppercase(), p.categoria))
                    .collect();
                let ventas = self.repo.listar_ventas()?;
                let mut agg: BTreeMap<String, (HashSet<String>, i32, f64)> = BTreeMap::new();
                for v in ventas {
                    let s = v.fecha_hora.format("%Y-%m-%d %H:%M:%S").to_string();
                    if s < f_ini || s > f_fin {
                        continue;
                    }
                    for i in v.items {
                        let cat = cat_map
                            .get(&i.codigo.to_uppercase())
                            .cloned()
                            .unwrap_or_else(|| "Servicios de Papelería".to_string());
                        if !todas_cats && normalizar_texto(&cat) != normalizar_texto(cat_filtro) {
                            continue;
                        }
                        let e = agg.entry(cat).or_default();
                        e.0.insert(v.folio.clone());
                        e.1 += i.cantidad;
                        e.2 += i.importe;
                    }
                }
                let mut list: Vec<_> = agg.into_iter().collect();
                list.sort_by(|a, b| b.1 .2.partial_cmp(&a.1 .2).unwrap_or(std::cmp::Ordering::Equal));
                let sum_m: f64 = list.iter().map(|(_, (_, _, m))| *m).sum();
                let rows = list
                    .into_iter()
                    .map(|(c, (folios, u, m))| {
                        vec![c, folios.len().to_string(), u.to_string(), format!("${:.2}", m)]
                    })
                    .collect();
                (
                    format!("Período: {} al {}", &f_ini[..10], &f_fin[..10]),
                    s_vec(&["Categoría", "Núm. Ventas", "Unidades", "Total Vendido"]),
                    vec![false, true, true, true],
                    rows,
                    vec![("Total vendido".into(), format!("${:.2}", sum_m))],
                )
            }
            "dev_por_periodo" => {
                let devs: Vec<_> = self
                    .repo
                    .listar_devoluciones()?
                    .into_iter()
                    .filter(|d| {
                        let s = d.fecha_hora.format("%Y-%m-%d %H:%M:%S").to_string();
                        s >= f_ini && s <= f_fin
                    })
                    .collect();
                let total_r: f64 = devs.iter().map(|d| d.total_reembolso).sum();
                let rows = devs
                    .iter()
                    .map(|d| {
                        vec![
                            d.folio_devolucion.clone(),
                            d.folio_venta_original.clone(),
                            d.fecha_hora.format("%Y-%m-%d %H:%M").to_string(),
                            d.motivo.clone(),
                            if d.reintegrar_inventario { "Sí" } else { "No" }.to_string(),
                            format!("${:.2}", d.total_reembolso),
                        ]
                    })
                    .collect();
                (
                    format!("Período: {} al {}", &f_ini[..10], &f_fin[..10]),
                    s_vec(&["Folio Dev.", "Folio Venta", "Fecha/Hora", "Motivo", "Reintegra", "Reembolso"]),
                    vec![false, false, false, false, false, true],
                    rows,
                    vec![
                        ("Devoluciones".into(), devs.len().to_string()),
                        ("Total reembolsado".into(), format!("${:.2}", total_r)),
                    ],
                )
            }
            "dev_productos_devueltos" => {
                let devs = self.repo.listar_devoluciones()?;
                let mut agg: HashMap<String, (String, i32, f64)> = HashMap::new();
                for d in devs {
                    let s = d.fecha_hora.format("%Y-%m-%d %H:%M:%S").to_string();
                    if s < f_ini || s > f_fin {
                        continue;
                    }
                    for i in d.items {
                        let e = agg.entry(i.codigo).or_insert((i.descripcion, 0, 0.0));
                        e.1 += i.cant_devolver;
                        e.2 += i.subtotal_reembolso;
                    }
                }
                let mut list: Vec<_> = agg.into_iter().collect();
                list.sort_by(|a, b| b.1 .1.cmp(&a.1 .1));
                let sum_r: f64 = list.iter().map(|(_, (_, _, r))| *r).sum();
                let rows = list
                    .into_iter()
                    .map(|(c, (d, u, r))| vec![c, d, u.to_string(), format!("${:.2}", r)])
                    .collect();
                (
                    format!("Período: {} al {}", &f_ini[..10], &f_fin[..10]),
                    s_vec(&["Código", "Descripción", "Total Devuelto", "Monto Reembolsado"]),
                    vec![false, false, true, true],
                    rows,
                    vec![("Total reembolsado".into(), format!("${:.2}", sum_r))],
                )
            }
            "exe_estadisticas_generales" => {
                let prods = self.repo.listar_productos_activos()?;
                let ventas = self.repo.listar_ventas()?;
                let devs = self.repo.listar_devoluciones()?;
                let bajo = prods.iter().filter(|p| p.is_bajo_stock()).count();
                let val_inv: f64 = prods.iter().map(|p| p.precio * f64::from(p.stock.max(0))).sum();
                let tot_vta: f64 = ventas.iter().map(|v| v.total).sum();
                let prom = if ventas.is_empty() { 0.0 } else { tot_vta / ventas.len() as f64 };
                let tot_dev: f64 = devs.iter().map(|d| d.total_reembolso).sum();
                let neto = tot_vta - tot_dev;

                let rows = vec![
                    s_vec(&["Inventario", "Total de productos activos en catálogo", &prods.len().to_string()]),
                    s_vec(&["Inventario", "Productos con bajo stock (alerta crítica)", &bajo.to_string()]),
                    s_vec(&["Inventario", "Valor total del inventario ($ MXN)", &format!("${val_inv:.2}")]),
                    s_vec(&["Ventas", "Total de ventas históricas registradas", &ventas.len().to_string()]),
                    s_vec(&["Ventas", "Ticket promedio de venta ($ MXN)", &format!("${prom:.2}")]),
                    s_vec(&["Ventas", "Ingresos brutos acumulados ($ MXN)", &format!("${tot_vta:.2}")]),
                    s_vec(&["Devoluciones", "Total de devoluciones procesadas", &devs.len().to_string()]),
                    s_vec(&["Devoluciones", "Monto total reembolsado ($ MXN)", &format!("${tot_dev:.2}")]),
                    s_vec(&["Resultado Neto", "Ingreso neto (Ventas - Devoluciones) ($ MXN)", &format!("${neto:.2}")]),
                ];
                (
                    "Indicadores ejecutivos consolidados de la operación".to_string(),
                    s_vec(&["Sección", "Indicador", "Valor"]),
                    vec![false, false, true],
                    rows,
                    vec![
                        ("Valor inventario".into(), format!("${val_inv:.2}")),
                        ("Ingreso neto".into(), format!("${neto:.2}")),
                    ],
                )
            }
            "exe_ingresos_periodo" => {
                let ventas = self.repo.listar_ventas()?;
                let mut por_dia: BTreeMap<String, (usize, f64, f64, f64, f64)> = BTreeMap::new();
                for v in ventas {
                    let s = v.fecha_hora.format("%Y-%m-%d %H:%M:%S").to_string();
                    if s < f_ini || s > f_fin {
                        continue;
                    }
                    let d = v.fecha_hora.format("%Y-%m-%d").to_string();
                    let e = por_dia.entry(d).or_default();
                    e.0 += 1;
                    e.1 += v.subtotal;
                    e.2 += v.descuento_total;
                    e.3 += v.iva;
                    e.4 += v.total;
                }
                let tot_periodo: f64 = por_dia.values().map(|v| v.4).sum();
                let rows = por_dia
                    .into_iter()
                    .map(|(d, (t, s, desc, iva, tot))| {
                        vec![
                            d,
                            t.to_string(),
                            format!("${s:.2}"),
                            format!("${desc:.2}"),
                            format!("${iva:.2}"),
                            format!("${tot:.2}"),
                        ]
                    })
                    .collect();
                (
                    format!("Período: {} al {}", &f_ini[..10], &f_fin[..10]),
                    s_vec(&["Fecha", "Tickets", "Subtotal", "Descuentos", "IVA", "Total Día"]),
                    vec![false, true, true, true, true, true],
                    rows,
                    vec![("Total del período".into(), format!("${tot_periodo:.2}"))],
                )
            }
            _ => {
                // exe_comparativo_mensual
                let ventas = self.repo.listar_ventas()?;
                let mut por_mes: BTreeMap<String, (usize, f64, f64, f64)> = BTreeMap::new();
                for v in ventas {
                    let mes = v.fecha_hora.format("%Y-%m").to_string();
                    let e = por_mes.entry(mes).or_default();
                    e.0 += 1;
                    e.1 += v.subtotal;
                    e.2 += v.iva;
                    e.3 += v.total;
                }
                let tot_acum: f64 = por_mes.values().map(|v| v.3).sum();
                let mut rows: Vec<Vec<String>> = por_mes
                    .into_iter()
                    .rev()
                    .map(|(m, (t, s, iva, tot))| {
                        vec![
                            m,
                            t.to_string(),
                            format!("${s:.2}"),
                            format!("${iva:.2}"),
                            format!("${tot:.2}"),
                        ]
                    })
                    .collect();
                if rows.is_empty() {
                    rows = Vec::new();
                }
                (
                    "Consolidado mensual histórico de ventas".to_string(),
                    s_vec(&["Mes (AAAA-MM)", "Núm. Ventas", "Subtotal Mes", "IVA Mes", "Total Mes"]),
                    vec![false, true, true, true, true],
                    rows,
                    vec![("Total histórico".into(), format!("${tot_acum:.2}"))],
                )
            }
        };

        let paginas_html = ReporteBase::construir_paginas_html(
            &titulo,
            &subtitulo,
            &columnas,
            &alineaciones_derecha,
            &filas,
            &resumen_totales,
        );

        let detalles_tecnicos = format!(
            "Plantilla JRXML: {}\n\
            Motor BD: Access ODBC (PuntoDeVenta.accdb)\n\
            Parámetros:\n  - P_FECHA_INICIO = {}\n  - P_FECHA_FIN = {}\n  - P_CATEGORIA = {}\n  - P_SUBCATEGORIA = {}\n\
            Campos JRXML ({}): {}\n\
            Filas generadas: {} | Páginas: {}\n\
            SQL Template:\n{}",
            meta.archivo,
            f_ini,
            f_fin,
            if todas_cats { "Todas las categorías" } else { cat_filtro },
            if todas_subs { "Todas" } else { sub_filtro },
            meta.campos.len(),
            meta.campos.join(", "),
            filas.len(),
            paginas_html.len(),
            meta.query
        );

        Ok(ResultadoReporte {
            clave: clave.to_string(),
            titulo,
            subtitulo,
            archivo_jrxml: meta.archivo,
            columnas,
            alineaciones_derecha,
            filas,
            resumen_totales,
            detalles_tecnicos,
            paginas_html,
        })
    }
}

fn s_vec(items: &[&str]) -> Vec<String> {
    items.iter().map(|s| (*s).to_string()).collect()
}

fn normalizar_fecha_inicio(f: &str) -> String {
    let t = f.trim();
    if t.len() >= 10 {
        format!("{} 00:00:00", &t[..10])
    } else {
        format!("{} 00:00:00", Local::now().format("%Y-%m-01"))
    }
}

fn normalizar_fecha_fin(f: &str) -> String {
    let t = f.trim();
    if t.len() >= 10 {
        format!("{} 23:59:59", &t[..10])
    } else {
        format!("{} 23:59:59", Local::now().format("%Y-%m-%d"))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::application::modelo::datos::BaseDatos;

    #[test]
    fn prueba_13_reportes_y_exportacion_pdf() {
        let bd = Arc::new(BaseDatos::new().expect("Conexion ODBC"));
        let repo = Arc::new(RepositorioDatos::new(bd));
        let raiz = PathBuf::from(env!("CARGO_MANIFEST_DIR"));
        let jasper = ReporteJasper::new(repo, &raiz);

        let mut ejemplo_para_pdf = None;
        for (clave, _) in CATALOGO_REPORTES {
            let params = ParametrosReporte {
                clave: (*clave).to_string(),
                fecha_inicio: "2026-01-01".to_string(),
                fecha_fin: "2026-12-31".to_string(),
                categoria: "Todas las categorías".to_string(),
                subcategoria: "Todas".to_string(),
            };
            let res = jasper
                .generar(&params)
                .unwrap_or_else(|e| panic!("Fallo reporte {clave}: {e}"));
            assert!(!res.paginas_html.is_empty(), "Debe generar HTML para {clave}");
            if *clave == "inv_general" {
                assert_eq!(res.filas.len(), 400, "inv_general debe listar 400 productos");
                ejemplo_para_pdf = Some(res);
            }
        }

        let pdf_out = PathBuf::from(r"D:\rust\target\test_inv_general.pdf");
        let rpt = ejemplo_para_pdf.unwrap();
        jasper.exportar_pdf(&rpt, &pdf_out).expect("Exportar PDF");
        let bytes = fs::read(&pdf_out).expect("Leer PDF generado");
        assert!(bytes.starts_with(b"%PDF-"), "Archivo debe iniciar con cabecera PDF");
        assert!(bytes.len() > 2000, "PDF debe contener contenido sustancial");
        let _ = fs::remove_file(&pdf_out);
    }
}
