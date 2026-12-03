package application.modelo.ia;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

// Cliente HTTP para Gemini (GEMINI_API_KEY) u OpenAI (OPENAI_API_KEY).
// Nunca lanza excepciones: ante cualquier falla devuelve Optional.empty() y el servicio usa el motor local.
public class ClienteLLMHttp implements IClienteLLM {

    private static final String MODELO_GEMINI_DEFECTO = "gemini-2.5-flash";
    private static final String MODELO_OPENAI_DEFECTO = "gpt-4o-mini";

    private enum Proveedor { GEMINI, OPENAI, NINGUNO }

    private final Proveedor proveedor;
    private final String claveApi;
    private final String modelo;
    private final HttpClient http;

    private ClienteLLMHttp(Proveedor proveedor, String claveApi, String modelo) {
        this.proveedor = proveedor;
        this.claveApi = claveApi;
        this.modelo = modelo;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    // Lee las claves de variables de entorno. Gemini tiene prioridad si hay ambas.
    public static ClienteLLMHttp desdeEntorno() {
        String gemini = leerEntorno("GEMINI_API_KEY");
        if (gemini != null) {
            String modelo = leerEntorno("GEMINI_MODEL");
            return new ClienteLLMHttp(Proveedor.GEMINI, gemini, modelo != null ? modelo : MODELO_GEMINI_DEFECTO);
        }
        String openai = leerEntorno("OPENAI_API_KEY");
        if (openai != null) {
            String modelo = leerEntorno("OPENAI_MODEL");
            return new ClienteLLMHttp(Proveedor.OPENAI, openai, modelo != null ? modelo : MODELO_OPENAI_DEFECTO);
        }
        return new ClienteLLMHttp(Proveedor.NINGUNO, null, null);
    }

    private static String leerEntorno(String nombre) {
        String valor = System.getenv(nombre);
        return (valor == null || valor.trim().isEmpty()) ? null : valor.trim();
    }

    @Override
    public boolean estaDisponible() {
        return proveedor != Proveedor.NINGUNO;
    }

    @Override
    public String getProveedor() {
        return switch (proveedor) {
            case GEMINI -> "Gemini (" + modelo + ")";
            case OPENAI -> "OpenAI (" + modelo + ")";
            case NINGUNO -> "ninguno";
        };
    }

    @Override
    public Optional<String> generar(String instruccionSistema, String mensajeUsuario) {
        if (!estaDisponible() || mensajeUsuario == null || mensajeUsuario.isBlank()) return Optional.empty();
        try {
            HttpRequest solicitud = proveedor == Proveedor.GEMINI
                ? construirSolicitudGemini(instruccionSistema, mensajeUsuario)
                : construirSolicitudOpenAI(instruccionSistema, mensajeUsuario);
            HttpResponse<String> respuesta = http.send(solicitud, HttpResponse.BodyHandlers.ofString());
            if (respuesta.statusCode() / 100 != 2) {
                System.err.println("[IA] La API respondio HTTP " + respuesta.statusCode() + "; se usa el motor local.");
                return Optional.empty();
            }
            String texto = proveedor == Proveedor.GEMINI
                ? extraerTextosGemini(respuesta.body())
                : extraerContenidoOpenAI(respuesta.body());
            return (texto == null || texto.isBlank()) ? Optional.empty() : Optional.of(texto.trim());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            System.err.println("[IA] Sin respuesta del modelo (" + e.getClass().getSimpleName() + "); se usa el motor local.");
            return Optional.empty();
        }
    }

    private HttpRequest construirSolicitudGemini(String sistema, String usuario) {
        String cuerpo = "{\"systemInstruction\":{\"parts\":[{\"text\":" + comillas(sistema) + "}]},"
            + "\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":" + comillas(usuario) + "}]}],"
            + "\"generationConfig\":{\"temperature\":0.3,\"maxOutputTokens\":1024}}";
        return HttpRequest.newBuilder()
            .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/" + modelo + ":generateContent"))
            .timeout(Duration.ofSeconds(25))
            .header("Content-Type", "application/json")
            .header("x-goog-api-key", claveApi)
            .POST(HttpRequest.BodyPublishers.ofString(cuerpo))
            .build();
    }

    private HttpRequest construirSolicitudOpenAI(String sistema, String usuario) {
        String cuerpo = "{\"model\":" + comillas(modelo) + ",\"temperature\":0.3,\"max_tokens\":1024,\"messages\":["
            + "{\"role\":\"system\",\"content\":" + comillas(sistema) + "},"
            + "{\"role\":\"user\",\"content\":" + comillas(usuario) + "}]}";
        return HttpRequest.newBuilder()
            .uri(URI.create("https://api.openai.com/v1/chat/completions"))
            .timeout(Duration.ofSeconds(25))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + claveApi)
            .POST(HttpRequest.BodyPublishers.ofString(cuerpo))
            .build();
    }

    // ---- JSON minimo (sin dependencias externas) ----

    static String comillas(String valor) {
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

    // Une todos los campos "text" de la respuesta de Gemini (candidates[].content.parts[].text)
    static String extraerTextosGemini(String json) {
        List<String> partes = extraerCadenas(json, "text");
        return String.join("", partes);
    }

    // Primer "content" con valor de texto en la respuesta de OpenAI
    static String extraerContenidoOpenAI(String json) {
        List<String> partes = extraerCadenas(json, "content");
        return partes.isEmpty() ? null : partes.get(0);
    }

    // Busca todas las apariciones de "clave": "valor" y devuelve los valores ya des-escapados
    private static List<String> extraerCadenas(String json, String clave) {
        List<String> resultado = new ArrayList<>();
        if (json == null) return resultado;
        String patron = "\"" + clave + "\"";
        int desde = 0;
        while (true) {
            int pos = json.indexOf(patron, desde);
            if (pos < 0) break;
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
            resultado.add(sb.toString());
            desde = i + 1;
        }
        return resultado;
    }
}
