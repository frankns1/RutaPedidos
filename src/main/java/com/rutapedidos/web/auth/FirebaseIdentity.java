package com.rutapedidos.web.auth;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.UserRecord;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.rutapedidos.web.config.AppConfig;
import java.io.FileInputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Firebase Authentication: si el servidor dispone de cuenta de servicio
 * se usa Firebase Admin SDK. Sin ella, Identity Toolkit REST comprueba
 * el ID token contra Firebase en cada peticion, sin confiar en el navegador.
 */
public final class FirebaseIdentity {
    public record Identity(String uid, String email) {}
    private static final Logger LOG = Logger.getLogger(FirebaseIdentity.class.getName());
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8)).build();
    private static final String API = "https://identitytoolkit.googleapis.com/v1/accounts:";
    private static final Optional<FirebaseAuth> ADMIN = initializeAdmin();

    private FirebaseIdentity() {}

    private static Optional<FirebaseAuth> initializeAdmin() {
        String path = System.getenv("GOOGLE_APPLICATION_CREDENTIALS");
        if (path == null || path.isBlank()) return Optional.empty();
        try (FileInputStream file = new FileInputStream(path)) {
            FirebaseOptions options = FirebaseOptions.builder()
                    .setCredentials(GoogleCredentials.fromStream(file))
                    .setProjectId(AppConfig.get("firebase.projectId")).build();
            FirebaseApp app = FirebaseApp.getApps().isEmpty() ? FirebaseApp.initializeApp(options)
                    : FirebaseApp.getInstance();
            return Optional.of(FirebaseAuth.getInstance(app));
        } catch (Exception ex) {
            LOG.log(Level.WARNING, "Firebase Admin no pudo inicializarse; se utilizara verificacion REST.", ex);
            return Optional.empty();
        }
    }

    public static Identity verify(String token) throws Exception {
        if (token == null || token.isBlank()) throw new SecurityException("Inicia sesión para continuar.");
        if (ADMIN.isPresent()) {
            var decoded = ADMIN.get().verifyIdToken(token, true);
            return new Identity(decoded.getUid(), decoded.getEmail() == null ? "" : decoded.getEmail());
        }
        JsonObject req = new JsonObject();
        req.addProperty("idToken", token);
        JsonObject response = call("lookup", req);
        if (!response.has("users") || response.getAsJsonArray("users").isEmpty())
            throw new SecurityException("Tu sesión venció. Inicia sesión de nuevo.");
        JsonObject user = response.getAsJsonArray("users").get(0).getAsJsonObject();
        if (user.has("disabled") && user.get("disabled").getAsBoolean())
            throw new SecurityException("Tu cuenta ha sido desactivada.");
        return new Identity(user.get("localId").getAsString(),
                user.has("email") ? user.get("email").getAsString() : "");
    }

    /** Crea credenciales de un vendedor desde el servidor, sin cambiar la
     * sesión Firebase del administrador que realizo la solicitud. */
    public static String createUser(String email, String password, String displayName) throws Exception {
        if (ADMIN.isPresent()) {
            UserRecord.CreateRequest req = new UserRecord.CreateRequest()
                    .setEmail(email).setPassword(password).setDisplayName(displayName);
            return ADMIN.get().createUser(req).getUid();
        }
        JsonObject body = new JsonObject();
        body.addProperty("email", email);
        body.addProperty("password", password);
        body.addProperty("returnSecureToken", true);
        return call("signUp", body).get("localId").getAsString();
    }

    private static JsonObject call(String action, JsonObject body) throws Exception {
        String key = AppConfig.get("firebase.apiKey");
        if (key.isBlank()) throw new IllegalStateException("Falta la clave publica de Firebase.");
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(API + action + "?key=" + URLEncoder.encode(key, StandardCharsets.UTF_8)))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            String message = "No fue posible validar la cuenta de Firebase.";
            try {
                JsonObject error = JsonParser.parseString(response.body()).getAsJsonObject()
                        .getAsJsonObject("error");
                String code = error.get("message").getAsString();
                if (code.contains("EMAIL_EXISTS")) message = "Este correo ya está registrado.";
                else if (code.contains("TOO_MANY_ATTEMPTS")) message = "Hay demasiados intentos. Espera unos minutos.";
                else if (code.contains("INVALID_ID_TOKEN") || code.contains("TOKEN_EXPIRED")
                        || code.contains("USER_DISABLED")) message = "Tu sesión venció o fue desactivada.";
                else if (code.contains("INVALID_API_KEY")) message = "Revisa la configuración web de Firebase.";
            } catch (Exception ignored) { /* Nunca mostrar errores internos del proveedor. */ }
            throw new SecurityException(message);
        }
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }
}
