package application.modelo.ia;

import java.util.List;

import application.modelo.Devolucion;
import application.modelo.Producto;
import application.modelo.Venta;

// Contrato de solo lectura que necesita el motor de IA. RepositorioDatos lo implementa;
// asi el servicio no depende de Access y se puede probar con datos de prueba.
public interface IFuenteDatosNegocio {
    List<Producto> listarTodosProductos();
    Producto buscarProductoPorCodigo(String codigo);
    List<Venta> listarVentas();
    List<Devolucion> listarDevoluciones();
}
