use std::fs::{self, File};
use std::io::BufWriter;
use std::path::Path;

use chrono::Local;
use printpdf::{
    BuiltinFont, Color, ColorBits, ColorSpace, Image, ImageTransform, ImageXObject, IndirectFontRef,
    Mm, PdfDocument, PdfLayerReference, Point, Polygon, Px,
};
use printpdf::path::{PaintMode, WindingOrder};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ParametrosReporte {
    pub clave: String,
    pub fecha_inicio: String,
    pub fecha_fin: String,
    pub categoria: String,
    pub subcategoria: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ResultadoReporte {
    pub clave: String,
    pub titulo: String,
    pub subtitulo: String,
    pub archivo_jrxml: String,
    pub columnas: Vec<String>,
    pub alineaciones_derecha: Vec<bool>,
    pub filas: Vec<Vec<String>>,
    pub resumen_totales: Vec<(String, String)>,
    pub detalles_tecnicos: String,
    pub paginas_html: Vec<String>,
}

// Utilidades compartidas de maquetacion HTML paginada y exportacion PDF para reportes.
pub struct ReporteBase;

impl ReporteBase {
    const FILAS_POR_PAGINA_HTML: usize = 24;

    pub fn construir_paginas_html(
        titulo: &str,
        subtitulo: &str,
        columnas: &[String],
        alineaciones_derecha: &[bool],
        filas: &[Vec<String>],
        resumen_totales: &[(String, String)],
    ) -> Vec<String> {
        let total_filas = filas.len();
        let chunks: Vec<&[Vec<String>]> = if filas.is_empty() {
            vec![&[]]
        } else {
            filas.chunks(Self::FILAS_POR_PAGINA_HTML).collect()
        };
        let total_paginas = chunks.len();
        let fecha_gen = Local::now().format("%d/%m/%Y %H:%M").to_string();

        chunks
            .into_iter()
            .enumerate()
            .map(|(idx_pag, slice_filas)| {
                let num_pag = idx_pag + 1;
                let es_ultima = num_pag == total_paginas;

                let mut html = String::new();
                html.push_str("<div class='rpt-sheet'>");
                html.push_str("<div class='rpt-header'>");
                html.push_str("<div class='rpt-brand'>");
                html.push_str("<img src='/reportes/logo_papeleria.png' class='rpt-logo' onerror=\"this.style.display='none'\" />");
                html.push_str("<div>");
                html.push_str(&format!("<div class='rpt-title'>{}</div>", esc_html(titulo)));
                html.push_str(&format!("<div class='rpt-subtitle'>{}</div>", esc_html(subtitulo)));
                html.push_str("</div>");
                html.push_str("</div>");
                html.push_str(&format!(
                    "<div class='rpt-meta'><div>Generado: {}</div><div>Registros: {}</div></div>",
                    esc_html(&fecha_gen),
                    total_filas
                ));
                html.push_str("</div>");

                html.push_str("<table class='rpt-table'><thead><tr>");
                for (c_idx, col) in columnas.iter().enumerate() {
                    let cls = if alineaciones_derecha.get(c_idx).copied().unwrap_or(false) {
                        " class='num'"
                    } else {
                        ""
                    };
                    html.push_str(&format!("<th{cls}>{}</th>", esc_html(col)));
                }
                html.push_str("</tr></thead><tbody>");

                if slice_filas.is_empty() {
                    html.push_str(&format!(
                        "<tr><td colspan='{}' class='rpt-empty'>No se encontraron registros para los filtros seleccionados.</td></tr>",
                        columnas.len().max(1)
                    ));
                } else {
                    for (r_idx, fila) in slice_filas.iter().enumerate() {
                        let zebra = if r_idx % 2 == 1 { " class='alt'" } else { "" };
                        html.push_str(&format!("<tr{zebra}>"));
                        for (c_idx, _) in columnas.iter().enumerate() {
                            let val = fila.get(c_idx).map(String::as_str).unwrap_or("");
                            let cls = if alineaciones_derecha.get(c_idx).copied().unwrap_or(false) {
                                " class='num'"
                            } else {
                                ""
                            };
                            html.push_str(&format!("<td{cls}>{}</td>", esc_html(val)));
                        }
                        html.push_str("</tr>");
                    }
                }
                html.push_str("</tbody></table>");

                if es_ultima && !resumen_totales.is_empty() {
                    html.push_str("<div class='rpt-totals'>");
                    for (k, v) in resumen_totales {
                        html.push_str(&format!(
                            "<div class='rpt-total-item'><span>{}</span><strong>{}</strong></div>",
                            esc_html(k),
                            esc_html(v)
                        ));
                    }
                    html.push_str("</div>");
                }

                html.push_str(&format!(
                    "<div class='rpt-footer'><span>Punto de Venta Papelería — Reporte Jasper/Rust</span><span>Página {} de {}</span></div>",
                    num_pag, total_paginas
                ));
                html.push_str("</div>");
                html
            })
            .collect()
    }

    pub fn exportar_pdf(
        resultado: &ResultadoReporte,
        destino: &Path,
        ruta_logo: Option<&Path>,
    ) -> Result<(), String> {
        let apaisado = resultado.columnas.len() >= 6;
        let (page_w, page_h) = if apaisado { (279.4_f32, 215.9_f32) } else { (215.9_f32, 279.4_f32) };
        let margen_x = 12.0_f32;
        let ancho_util = page_w - 2.0 * margen_x;
        let filas_por_pag = if apaisado { 24_usize } else { 32_usize };

        let chunks: Vec<&[Vec<String>]> = if resultado.filas.is_empty() {
            vec![&[]]
        } else {
            resultado.filas.chunks(filas_por_pag).collect()
        };
        let total_paginas = chunks.len();

        let (doc, p0, l0) = PdfDocument::new(
            &resultado.titulo,
            Mm(page_w),
            Mm(page_h),
            "Contenido",
        );

        let (font_reg, font_bold, unicode_ok) = cargar_fuentes_pdf(&doc)?;

        let logo_img = ruta_logo.and_then(cargar_imagen_pdf);
        let col_widths = calcular_anchos_columnas(&resultado.columnas, ancho_util);
        let fecha_gen = Local::now().format("%d/%m/%Y %H:%M").to_string();

        for (idx_pag, slice_filas) in chunks.iter().enumerate() {
            let (page_idx, layer_idx) = if idx_pag == 0 {
                (p0, l0)
            } else {
                doc.add_page(Mm(page_w), Mm(page_h), "Contenido")
            };
            let layer = doc.get_page(page_idx).get_layer(layer_idx);

            // Banda superior de encabezado (#1E293B)
            let header_h = 22.0_f32;
            let header_y = page_h - 10.0 - header_h;
            dibujar_rectangulo(&layer, margen_x, header_y, ancho_util, header_h, (0.118, 0.161, 0.231));

            let mut texto_x = margen_x + 5.0;
            if idx_pag == 0 {
                if let Some(ref img_obj) = logo_img {
                    let img = Image::from(img_obj.clone());
                    let scale_x = 16.0 / (Px(img_obj.width.0).into_pt(300.0).0 * 0.352778).max(1.0);
                    let scale_y = 16.0 / (Px(img_obj.height.0).into_pt(300.0).0 * 0.352778).max(1.0);
                    let sc = scale_x.min(scale_y);
                    img.add_to_layer(
                        layer.clone(),
                        ImageTransform {
                            translate_x: Some(Mm(margen_x + 3.0)),
                            translate_y: Some(Mm(header_y + 3.0)),
                            scale_x: Some(sc),
                            scale_y: Some(sc),
                            dpi: Some(300.0),
                            ..Default::default()
                        },
                    );
                    texto_x = margen_x + 22.0;
                }
            }

            layer.set_fill_color(Color::Rgb(printpdf::Rgb::new(1.0, 1.0, 1.0, None)));
            layer.use_text(
                truncar_pdf(&sanitizar_pdf(&resultado.titulo, unicode_ok), 78),
                13.0,
                Mm(texto_x),
                Mm(header_y + 13.0),
                &font_bold,
            );
            layer.use_text(
                truncar_pdf(&sanitizar_pdf(&resultado.subtitulo, unicode_ok), 96),
                8.5,
                Mm(texto_x),
                Mm(header_y + 6.0),
                &font_reg,
            );
            layer.use_text(
                sanitizar_pdf(&format!("Generado: {fecha_gen}"), unicode_ok),
                8.0,
                Mm(page_w - margen_x - 48.0),
                Mm(header_y + 13.5),
                &font_reg,
            );

            // Cabecera de tabla
            let mut y = header_y - 9.0;
            let row_h = 6.2_f32;
            dibujar_rectangulo(&layer, margen_x, y, ancho_util, 7.0, (0.388, 0.400, 0.945));
            layer.set_fill_color(Color::Rgb(printpdf::Rgb::new(1.0, 1.0, 1.0, None)));
            let mut cur_x = margen_x + 2.0;
            for (c_idx, col) in resultado.columnas.iter().enumerate() {
                let cw = col_widths[c_idx];
                let max_ch = ((cw - 2.0) / 1.85).max(4.0) as usize;
                layer.use_text(
                    truncar_pdf(&sanitizar_pdf(col, unicode_ok), max_ch),
                    8.5,
                    Mm(cur_x),
                    Mm(y + 2.2),
                    &font_bold,
                );
                cur_x += cw;
            }
            y -= row_h;

            if slice_filas.is_empty() {
                layer.set_fill_color(Color::Rgb(printpdf::Rgb::new(0.27, 0.33, 0.41, None)));
                layer.use_text(
                    sanitizar_pdf("Sin registros en el rango/filtro consultado.", unicode_ok),
                    9.5,
                    Mm(margen_x + 4.0),
                    Mm(y + 1.5),
                    &font_reg,
                );
            } else {
                for (r_idx, fila) in slice_filas.iter().enumerate() {
                    if r_idx % 2 == 1 {
                        dibujar_rectangulo(&layer, margen_x, y, ancho_util, row_h, (0.945, 0.961, 0.976));
                    }
                    layer.set_fill_color(Color::Rgb(printpdf::Rgb::new(0.118, 0.161, 0.231, None)));
                    let mut x = margen_x + 2.0;
                    for (c_idx, cw) in col_widths.iter().enumerate() {
                        let val = fila.get(c_idx).map(String::as_str).unwrap_or("");
                        let max_ch = ((cw - 2.0) / 1.75).max(4.0) as usize;
                        layer.use_text(
                            truncar_pdf(&sanitizar_pdf(val, unicode_ok), max_ch),
                            8.0,
                            Mm(x),
                            Mm(y + 1.8),
                            &font_reg,
                        );
                        x += *cw;
                    }
                    y -= row_h;
                }
            }

            if idx_pag + 1 == total_paginas && !resultado.resumen_totales.is_empty() && y > 24.0 {
                y -= 4.0;
                dibujar_rectangulo(&layer, margen_x, y - 5.0, ancho_util, 10.0, (0.93, 0.95, 0.99));
                layer.set_fill_color(Color::Rgb(printpdf::Rgb::new(0.118, 0.161, 0.231, None)));
                let resumen_txt = resultado
                    .resumen_totales
                    .iter()
                    .map(|(k, v)| format!("{k}: {v}"))
                    .collect::<Vec<_>>()
                    .join("   |   ");
                layer.use_text(
                    truncar_pdf(&sanitizar_pdf(&resumen_txt, unicode_ok), 115),
                    8.5,
                    Mm(margen_x + 3.0),
                    Mm(y - 1.5),
                    &font_bold,
                );
            }

            // Pie de pagina
            layer.set_fill_color(Color::Rgb(printpdf::Rgb::new(0.39, 0.45, 0.55, None)));
            layer.use_text(
                sanitizar_pdf(&format!("Plantilla: {}", resultado.archivo_jrxml), unicode_ok),
                7.5,
                Mm(margen_x),
                Mm(8.0),
                &font_reg,
            );
            layer.use_text(
                sanitizar_pdf(
                    &format!("Página {} de {}", idx_pag + 1, total_paginas),
                    unicode_ok,
                ),
                7.5,
                Mm(page_w - margen_x - 28.0),
                Mm(8.0),
                &font_reg,
            );
        }

        if let Some(padre) = destino.parent() {
            fs::create_dir_all(padre)
                .map_err(|e| format!("No se pudo crear carpeta destino para el PDF: {e}"))?;
        }
        let archivo = File::create(destino)
            .map_err(|e| format!("No se pudo crear el archivo PDF '{}': {e}", destino.display()))?;
        let mut writer = BufWriter::new(archivo);
        doc.save(&mut writer)
            .map_err(|e| format!("Error guardando el PDF '{}': {e}", destino.display()))?;
        Ok(())
    }
}

fn cargar_fuentes_pdf(
    doc: &printpdf::PdfDocumentReference,
) -> Result<(IndirectFontRef, IndirectFontRef, bool), String> {
    let regular_paths = [
        r"C:\Windows\Fonts\arial.ttf",
        r"C:\Windows\Fonts\segoeui.ttf",
        r"C:\Windows\Fonts\calibri.ttf",
    ];
    let bold_paths = [
        r"C:\Windows\Fonts\arialbd.ttf",
        r"C:\Windows\Fonts\segoeuib.ttf",
        r"C:\Windows\Fonts\calibrib.ttf",
    ];

    for (rp, bp) in regular_paths.iter().zip(bold_paths.iter()) {
        if let (Ok(rf), Ok(bf)) = (File::open(rp), File::open(bp)) {
            if let (Ok(fr), Ok(fb)) = (doc.add_external_font(rf), doc.add_external_font(bf)) {
                return Ok((fr, fb, true));
            }
        }
    }

    let fr = doc
        .add_builtin_font(BuiltinFont::Helvetica)
        .map_err(|e| format!("Error cargando fuente PDF base: {e}"))?;
    let fb = doc
        .add_builtin_font(BuiltinFont::HelveticaBold)
        .map_err(|e| format!("Error cargando fuente PDF bold: {e}"))?;
    Ok((fr, fb, false))
}

fn cargar_imagen_pdf(ruta: &Path) -> Option<ImageXObject> {
    let img = image::open(ruta).ok()?.to_rgb8();
    let (w, h) = img.dimensions();
    Some(ImageXObject {
        width: Px(w as usize),
        height: Px(h as usize),
        color_space: ColorSpace::Rgb,
        bits_per_component: ColorBits::Bit8,
        interpolate: true,
        image_data: img.into_raw(),
        image_filter: None,
        smask: None,
        clipping_bbox: None,
    })
}

fn dibujar_rectangulo(
    layer: &PdfLayerReference,
    x: f32,
    y: f32,
    w: f32,
    h: f32,
    rgb: (f32, f32, f32),
) {
    let pts = vec![
        (Point::new(Mm(x), Mm(y)), false),
        (Point::new(Mm(x + w), Mm(y)), false),
        (Point::new(Mm(x + w), Mm(y + h)), false),
        (Point::new(Mm(x), Mm(y + h)), false),
    ];
    let poly = Polygon {
        rings: vec![pts],
        mode: PaintMode::Fill,
        winding_order: WindingOrder::NonZero,
    };
    layer.set_fill_color(Color::Rgb(printpdf::Rgb::new(rgb.0, rgb.1, rgb.2, None)));
    layer.add_polygon(poly);
}

fn calcular_anchos_columnas(columnas: &[String], ancho_total: f32) -> Vec<f32> {
    if columnas.is_empty() {
        return vec![ancho_total];
    }
    let pesos: Vec<f32> = columnas
        .iter()
        .map(|c| {
            let l = c.to_lowercase();
            if l.contains("descrip") || l.contains("nombre") || l.contains("indicador") || l.contains("producto") || l.contains("motivo") {
                2.5
            } else if l.contains("categor") || l.contains("fecha") {
                1.35
            } else if l.contains("#") || l.contains("stock") || l.contains("mín") || l.contains("cant") {
                0.85
            } else {
                1.0
            }
        })
        .collect();
    let suma: f32 = pesos.iter().sum::<f32>().max(1.0);
    pesos.into_iter().map(|p| ancho_total * (p / suma)).collect()
}

fn truncar_pdf(s: &str, max_chars: usize) -> String {
    let count = s.chars().count();
    if count <= max_chars || max_chars <= 2 {
        s.to_string()
    } else {
        let mut res: String = s.chars().take(max_chars - 1).collect();
        res.push('…');
        res
    }
}

fn sanitizar_pdf(s: &str, unicode_ok: bool) -> String {
    if unicode_ok {
        s.to_string()
    } else {
        s.replace('á', "a")
            .replace('é', "e")
            .replace('í', "i")
            .replace('ó', "o")
            .replace('ú', "u")
            .replace('Á', "A")
            .replace('É', "E")
            .replace('Í', "I")
            .replace('Ó', "O")
            .replace('Ú', "U")
            .replace('ñ', "n")
            .replace('Ñ', "N")
            .replace('…', "...")
    }
}

pub fn esc_html(s: &str) -> String {
    s.replace('&', "&amp;")
        .replace('<', "&lt;")
        .replace('>', "&gt;")
        .replace('"', "&quot;")
        .replace('\'', "&#39;")
}
