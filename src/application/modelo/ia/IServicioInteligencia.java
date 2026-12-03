package application.modelo.ia;

import java.time.LocalDate;
import java.util.List;

// Funciones inteligentes del punto de venta
public interface IServicioInteligencia {

    // Prediccion de demanda y reabastecimiento sugerido para cubrir los proximos dias
    List<SugerenciaReabastecimiento> calcularReabastecimientoSugerido(int diasHorizonte);

    // Recomendacion de compra a partir de lo que ya lleva el cliente en el carrito
    List<RecomendacionProducto> recomendarProductosParaCarrito(List<String> codigosEnCarrito);

    // Diagnostico ejecutivo del negocio (LLM si esta disponible, motor local si no)
    String generarResumenEjecutivoInteligente();

    // Chat de consulta empresarial en lenguaje natural
    String responderConsultaEmpresarial(String preguntaUsuario);

    // Interpretacion en lenguaje natural del reporte seleccionado, con los mismos filtros del reporte
    // (fechas nulas = sin limite; categoria/subcategoria nulas, vacias o "Todas..." = sin filtro)
    String analizarReporte(String nombreReporte, LocalDate inicio, LocalDate fin, String categoria, String subcategoria);

    // Texto corto que indica que motor responde: LLM remoto o analisis local
    String describirModo();
}
