package application.modelo.ia;

import java.util.Optional;

// Cliente opcional de un modelo de lenguaje externo
public interface IClienteLLM {

    // true si hay una clave de API configurada
    boolean estaDisponible();

    String getProveedor();

    // Devuelve la respuesta generada, o vacio si no hay clave, no hay red o la API fallo
    Optional<String> generar(String instruccionSistema, String mensajeUsuario);
}
