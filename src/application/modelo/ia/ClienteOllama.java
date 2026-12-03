package application.modelo.ia;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;

// Cliente local de Ollama (por defecto http://localhost:11434 con qwen3.5:2b).
// Si Ollama no esta activo o falla, devuelve Optional.empty() para usar el motor local.
public class ClienteOllama {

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

    // Verifica si Ollama responde y cachea el resultado unos segundos para no frenar la UI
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

    public String getProveedor() {
        return "Ollama (" + modelo + ")";
    }

    public Optional<String> generar(String instruccionSistema, String mensajeUsuario) {
        if (mensajeUsuario == null || mensajeUsuario.isBlank() || !estaDisponible()) return Optional.empty();
        try {
            String cuerpo = "{\"model\":" + comillas(modelo) + ",\"stream\":false,\"think\":false,"
                + "\"options\":{\"temperature\":0.3,\"num_predict\":700,\"num_ctx\":4096},\"messages\":["
                + "{\"role\":\"system\",\"content\":" + comillas(instruccionSistema) + "},"
                + "{\"role\":\"user\",\"content\":" + comillas(mensajeUsuario) + "}]}";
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
            String texto = extraerContenido(respuesta.body());
            return (texto == null || texto.isBlank()) ? Optional.empty() : Optional.of(texto.trim());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            System.err.println("[IA] Sin respuesta de Ollama (" + e.getClass().getSimpleName() + "); se usa el motor local.");
            return Optional.empty();
        }
    }

    // Escapado minimo de cadenas JSON
    private static String comillas(String valor) {
        String v = valor == null ? "" : valor;
        StringBuilder sb = new StringBuilder(v.length() + 16).append('"');
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }

    // Extrae el primer valor de texto del campo "content" en la respuesta de Ollama
    private static String extraerContenido(String json) {
        if (json == null) return null;
        String patron = "\"content\"";
        int desde = 0;
        while (true) {
            int pos = json.indexOf(patron, desde);
            if (pos < 0) return null;
            int i = pos + patron.length();
            while (i < json.length() && Character.isWhitespace(json.charAt(i))) i++;
            if (i >= json.length() || json.charAt(i) != ':') { desde = pos + patron.length(); continue; }
            i++;
            while (i < json.length() && Character.isWhitespace(json.charAt(i))) i++;
            if (i >= json.length() || json.charAt(i) != '"') { desde = i; continue; }
            StringBuilder sb = new StringBuilder();
            i++;
            while (i < json.length() && json.charAt(i) != '"') {
                char c = json.charAt(i);
                if (c == '\\' && i + 1 < json.length()) {
                    char n = json.charAt(++i);
                    switch (n) {
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'u' -> {
                            if (i + 4 < json.length()) {
                                try {
                                    sb.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16));
                                    i += 4;
                                } catch (NumberFormatException e) {
                                    sb.append('u');
                                }
                            }
                        }
                        default -> sb.append(n);
                    }
                } else {
                    sb.append(c);
                }
                i++;
            }
            return sb.toString();
        }
    }
}
