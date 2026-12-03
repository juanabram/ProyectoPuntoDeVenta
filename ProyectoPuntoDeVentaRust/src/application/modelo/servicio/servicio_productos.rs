use std::collections::HashMap;
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};

use image::imageops::FilterType;
use image::ImageFormat;

use crate::application::modelo::categoria::Categoria;
use crate::application::modelo::datos::repositorio_datos::{normalizar_texto, RepositorioDatos};
use crate::application::modelo::producto::Producto;
use crate::application::modelo::subcategoria::Subcategoria;

// Gestion del catalogo de productos, categorias, subcategorias e imagenes de vista previa.
pub struct ServicioProductos {
    repo: Arc<RepositorioDatos>,
    raiz_proyecto: PathBuf,
    cache_rutas: Mutex<HashMap<String, PathBuf>>,
}

impl ServicioProductos {
    pub fn new(repo: Arc<RepositorioDatos>, raiz_proyecto: impl Into<PathBuf>) -> Self {
        Self {
            repo,
            raiz_proyecto: raiz_proyecto.into(),
            cache_rutas: Mutex::new(HashMap::new()),
        }
    }

    pub fn listar_categorias(&self) -> Result<Vec<Categoria>, String> {
        self.repo.listar_categorias()
    }

    pub fn listar_subcategorias(&self, id_categoria: Option<i32>) -> Result<Vec<Subcategoria>, String> {
        self.repo.listar_subcategorias(id_categoria)
    }

    pub fn agregar_categoria(&self, nombre: &str, descripcion: &str) -> Result<Categoria, String> {
        self.repo.agregar_categoria(nombre, descripcion)
    }

    pub fn actualizar_categoria(&self, id: i32, nombre: &str, desc: &str) -> Result<(), String> {
        self.repo.actualizar_categoria(id, nombre, desc)
    }

    pub fn eliminar_categoria(&self, id: i32) -> Result<(), String> {
        self.repo.eliminar_categoria(id)
    }

    pub fn agregar_subcategoria(&self, id_categoria: i32, nombre: &str) -> Result<(), String> {
        self.repo.agregar_subcategoria(id_categoria, nombre)
    }

    pub fn actualizar_subcategoria(&self, id_sub: i32, nombre: &str) -> Result<(), String> {
        self.repo.actualizar_subcategoria(id_sub, nombre)
    }

    pub fn eliminar_subcategoria(&self, id_sub: i32) -> Result<(), String> {
        self.repo.eliminar_subcategoria(id_sub)
    }

    pub fn listar_todos(&self) -> Result<Vec<Producto>, String> {
        self.repo.listar_todos_productos()
    }

    pub fn listar_activos(&self) -> Result<Vec<Producto>, String> {
        self.repo.listar_productos_activos()
    }

    pub fn buscar_por_codigo(&self, codigo: &str) -> Result<Option<Producto>, String> {
        self.repo.buscar_producto_por_codigo(codigo)
    }

    pub fn buscar(
        &self,
        filtro: &str,
        categoria: Option<&str>,
        subcategoria: Option<&str>,
        solo_activos: bool,
    ) -> Result<Vec<Producto>, String> {
        self.repo
            .buscar_productos(filtro, categoria, subcategoria, solo_activos)
    }

    pub fn siguiente_codigo(&self, es_servicio: bool) -> Result<String, String> {
        self.repo.siguiente_codigo_disponible(es_servicio)
    }

    pub fn guardar_producto(&self, mut prod: Producto) -> Result<Producto, String> {
        prod.codigo = prod.codigo.trim().to_uppercase();
        prod.nombre = prod.nombre.trim().to_string();
        prod.categoria = prod.categoria.trim().to_string();
        prod.subcategoria = prod.subcategoria.trim().to_string();

        if prod.codigo.is_empty() {
            return Err("El código del producto es obligatorio.".to_string());
        }
        if prod.nombre.is_empty() {
            return Err("El nombre del producto es obligatorio.".to_string());
        }
        if prod.categoria.is_empty() {
            return Err("Seleccione una categoría válida.".to_string());
        }
        if prod.precio < 0.0 || !prod.precio.is_finite() {
            return Err("El precio debe ser un número mayor o igual a cero.".to_string());
        }
        if prod.stock < 0 || prod.stock_minimo < 0 {
            return Err("El stock y el mínimo no pueden ser negativos.".to_string());
        }

        if prod.imagen.trim().is_empty() || prod.imagen.trim() == "default.png" {
            prod.imagen = Self::sugerir_ruta_imagen_relativa(&prod.categoria, &prod.subcategoria);
        }

        self.repo.guardar_producto(&prod)?;
        if let Ok(mut cache) = self.cache_rutas.lock() {
            cache.clear();
        }
        Ok(prod)
    }

    pub fn dar_baja_logica(&self, codigo: &str) -> Result<String, String> {
        let mut prod = self
            .repo
            .buscar_producto_por_codigo(codigo)?
            .ok_or_else(|| format!("No existe el producto '{codigo}'."))?;
        let nuevo_estado = if prod.estado.eq_ignore_ascii_case("Inactivo") {
            "Activo".to_string()
        } else {
            "Inactivo".to_string()
        };
        prod.estado = nuevo_estado.clone();
        self.repo.guardar_producto(&prod)?;
        Ok(nuevo_estado)
    }

    pub fn resolver_ruta_imagen(&self, prod: &Producto) -> Option<PathBuf> {
        let clave = format!(
            "{}|{}|{}",
            prod.imagen.trim(),
            prod.categoria.trim(),
            prod.subcategoria.trim()
        );
        if let Ok(cache) = self.cache_rutas.lock() {
            if let Some(p) = cache.get(&clave) {
                if p.is_file() {
                    return Some(p.clone());
                }
            }
        }

        let mut candidatos: Vec<PathBuf> = Vec::new();
        let rel = prod.imagen.trim().replace('\\', "/");
        if !rel.is_empty() {
            let p_rel = PathBuf::from(&rel);
            if p_rel.is_absolute() {
                candidatos.push(p_rel);
            } else {
                candidatos.push(self.raiz_proyecto.join("imagenes").join(&rel));
                candidatos.push(self.raiz_proyecto.join(&rel));
                candidatos.push(
                    self.raiz_proyecto
                        .join("src")
                        .join("application")
                        .join("vista")
                        .join("imagenes")
                        .join(&rel),
                );
            }
        }

        let cat_slug = slugificar(&prod.categoria);
        let sub_slug = slugificar(&prod.subcategoria);
        if !cat_slug.is_empty() && !sub_slug.is_empty() {
            for ext in ["jpg", "jpeg", "png", "webp"] {
                candidatos.push(
                    self.raiz_proyecto
                        .join("imagenes")
                        .join(&cat_slug)
                        .join(format!("{sub_slug}.{ext}")),
                );
            }
        }
        candidatos.push(self.raiz_proyecto.join("imagenes").join("default.png"));
        candidatos.push(
            self.raiz_proyecto
                .join("src")
                .join("application")
                .join("vista")
                .join("imagenes")
                .join("default.png"),
        );

        let encontrado = candidatos.into_iter().find(|p| p.is_file());
        if let (Some(ref path), Ok(mut cache)) = (&encontrado, self.cache_rutas.lock()) {
            cache.insert(clave, path.clone());
        }
        encontrado
    }

    pub fn url_imagen_web(&self, prod: &Producto) -> String {
        if let Some(path) = self.resolver_ruta_imagen(prod) {
            if let Ok(rel) = path.strip_prefix(&self.raiz_proyecto) {
                let norm = rel.to_string_lossy().replace('\\', "/");
                if norm.starts_with("imagenes/") {
                    return format!("/{norm}");
                }
                if norm.starts_with("src/application/vista/imagenes/") {
                    return format!("/vista-imagenes/{}", norm.trim_start_matches("src/application/vista/imagenes/"));
                }
            }
        }
        "/imagenes/default.png".to_string()
    }

    pub fn importar_imagen_producto(&self, codigo: &str, archivo_origen: &Path) -> Result<String, String> {
        let img = image::open(archivo_origen)
            .map_err(|e| format!("No se pudo leer la imagen seleccionada: {e}"))?;
        let redimensionada = img.resize(400, 400, FilterType::Lanczos3);

        let codigo_seguro: String = codigo
            .trim()
            .chars()
            .map(|c| if c.is_ascii_alphanumeric() || c == '-' || c == '_' { c } else { '_' })
            .collect();
        let rel = format!("personalizadas/{}.png", codigo_seguro);
        let destino = self.raiz_proyecto.join("imagenes").join(&rel);
        if let Some(padre) = destino.parent() {
            fs::create_dir_all(padre)
                .map_err(|e| format!("Error creando carpeta de imágenes: {e}"))?;
        }
        redimensionada
            .save_with_format(&destino, ImageFormat::Png)
            .map_err(|e| format!("Error guardando imagen optimizada: {e}"))?;

        if let Some(mut prod) = self.repo.buscar_producto_por_codigo(codigo)? {
            prod.imagen = rel.clone();
            self.repo.guardar_producto(&prod)?;
        }
        if let Ok(mut cache) = self.cache_rutas.lock() {
            cache.clear();
        }
        Ok(rel)
    }

    pub fn listar_imagenes_galeria(&self) -> Vec<String> {
        let mut rutas = Vec::new();
        let base = self.raiz_proyecto.join("imagenes");
        recolectar_imagenes(&base, &base, &mut rutas);
        rutas.sort();
        rutas
    }

    fn sugerir_ruta_imagen_relativa(categoria: &str, subcategoria: &str) -> String {
        let c = slugificar(categoria);
        let s = slugificar(subcategoria);
        if !c.is_empty() && !s.is_empty() {
            format!("{c}/{s}.jpg")
        } else {
            "default.png".to_string()
        }
    }
}

fn slugificar(s: &str) -> String {
    normalizar_texto(s)
        .chars()
        .map(|c| if c.is_ascii_alphanumeric() { c } else { '_' })
        .collect::<String>()
        .split('_')
        .filter(|seg| !seg.is_empty())
        .collect::<Vec<_>>()
        .join("_")
}

fn recolectar_imagenes(base: &Path, dir: &Path, out: &mut Vec<String>) {
    let Ok(entries) = fs::read_dir(dir) else {
        return;
    };
    for entry in entries.flatten() {
        let p = entry.path();
        if p.is_dir() {
            recolectar_imagenes(base, &p, out);
        } else if let Some(ext) = p.extension().and_then(|e| e.to_str()) {
            let ext_l = ext.to_lowercase();
            if matches!(ext_l.as_str(), "jpg" | "jpeg" | "png" | "webp") {
                if let Ok(rel) = p.strip_prefix(base) {
                    out.push(rel.to_string_lossy().replace('\\', "/"));
                }
            }
        }
    }
}
