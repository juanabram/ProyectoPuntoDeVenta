package application.modelo.ia;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;

// Cliente del servidor local de Ollama (por defecto http://localhost:11434) con Qwen 2B (qwen3.5:2b).
// Configurable con OLLAMA_HOST y OLLAMA_MODEL. Nunca lanza excepciones: si Ollama no esta
// corriendo o el modelo no esta descargado, devuelve Optional.empty() y se usa el motor local.
public class ClienteOllama implements IClienteLLM {

    public static final String MODELO_DEFECTO = "qwen3.5:2b";
    private static final String HOST_DEFECTO = "http://localhost:11434";
    private static final long VIGENCIA_PING_MS = 10_000;

    private final String host;
    private final String modelo;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    private volatile boolean ultimoPing;
    private volatile long instantePing;

    public ClienteOllama() {
        this(entorno("OLLAMA_HOST", HOST_DEFECTO), entorno("OLLAMA_MODEL", MODELO_DEFECTO));
    }

    public ClienteOllama(String host, String modelo) {
        String h = host.trim();
        if (!h.startsWith("http")) h = "http://" + h;
        this.host = h.endsWith("/") ? h.substring(0, h.length() - 1) : h;
        this.modelo = modelo.trim();
    }

    private static String entorno(String nombre, String defecto) {
        String v = System.getenv(nombre);
        return (v == null || v.trim().isEmpty()) ? defecto : v.trim();
    }

    // Disponible si el servidor de Ollama responde (resultado en cache unos segundos para no frenar la interfaz)
    @Override
    public boolean estaDisponible() {
        long ahora = System.currentTimeMillis();
        if (ahora - instantePing < VIGENCIA_PING_MS) return ultimoPing;
        boolean activo;
        try {
            HttpRequest ping = HttpRequest.newBuilder().uri(URI.create(host + "/api/tags"))
                .timeout(Duration.ofSeconds(2)).GET().build();
            activo = http.send(ping, HttpResponse.BodyHandlers.discarding()).statusCode() / 100 == 2;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            activo = false;
        } catch (Exception e) {
            activo = false;
        }
        ultimoPing = activo;
        instantePing = ahora;
        return activo;
    }

    @Override
    public String getProveedor() {
        return "Ollama (" + modelo + ")";
    }

    @Override
    public Optional<String> generar(String instruccionSistema, String mensajeUsuario) {
        if (mensajeUsuario == null || mensajeUsuario.isBlank() || !estaDisponible()) return Optional.empty();
        try {
            // "think":false evita que Qwen gaste tiempo razonando antes de responder
            String cuerpo = "{\"model\":" + ClienteLLMHttp.comillas(modelo) + ",\"stream\":false,\"think\":false,"
                + "\"options\":{\"temperature\":0.3,\"num_predict\":700,\"num_ctx\":4096},\"messages\":["
                + "{\"role\":\"system\",\"content\":" + ClienteLLMHttp.comillas(instruccionSistema) + "},"
                + "{\"role\":\"user\",\"content\":" + ClienteLLMHttp.comillas(mensajeUsuario) + "}]}";
            HttpRequest solicitud = HttpRequest.newBuilder().uri(URI.create(host + "/api/chat"))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(cuerpo)).build();
            HttpResponse<String> respuesta = http.send(solicitud, HttpResponse.BodyHandlers.ofString());
            if (respuesta.statusCode() / 100 != 2) {
                System.err.println("[IA] Ollama respondio HTTP " + respuesta.statusCode()
                    + " (¿falta 'ollama pull " + modelo + "'?); se usa el motor local.");
                return Optional.empty();
            }
            String texto = ClienteLLMHttp.extraerContenidoOpenAI(respuesta.body()); // primer "content" = message.content
            return (texto == null || texto.isBlank()) ? Optional.empty() : Optional.of(texto.trim());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            System.err.println("[IA] Sin respuesta de Ollama (" + e.getClass().getSimpleName() + "); se usa el motor local.");
            return Optional.empty();
        }
    }
}
