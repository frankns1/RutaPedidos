package com.rutapedidos.web.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.rutapedidos.web.auth.FirebaseIdentity;
import com.rutapedidos.web.config.AppConfig;
import com.rutapedidos.web.db.Db;
import com.rutapedidos.web.util.J;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet("/api/*")
public class ApiServlet extends HttpServlet {
    private static final Logger LOG = Logger.getLogger(ApiServlet.class.getName());
    private static final String OWNER_UID = "ZWdOvZiXJzN2V9bqcNryqktpWKD2";
    private static final ConcurrentHashMap<String, Attempt> LOOKUPS = new ConcurrentHashMap<>();
    private record Attempt(long window, int count) {}

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse res) throws IOException { handle(req, res); }
    @Override protected void doPost(HttpServletRequest req, HttpServletResponse res) throws IOException { handle(req, res); }
    @Override protected void doPut(HttpServletRequest req, HttpServletResponse res) throws IOException { handle(req, res); }
    @Override protected void doDelete(HttpServletRequest req, HttpServletResponse res) throws IOException { handle(req, res); }

    private void handle(HttpServletRequest req, HttpServletResponse res) throws IOException {
        res.setHeader("X-Content-Type-Options", "nosniff");
        String path = req.getPathInfo() == null ? "/" : req.getPathInfo();
        String method = req.getMethod();
        try {
            if (method.equals("GET") && path.equals("/public/config")) {
                J.reply(res, 200, Map.of(
                        "apiKey", AppConfig.get("firebase.apiKey"),
                        "authDomain", AppConfig.get("firebase.authDomain"),
                        "projectId", AppConfig.get("firebase.projectId")));
                return;
            }
            if (method.equals("GET") && path.equals("/health")) {
                boolean jdbcAvailable = true;
                try { Db.loadDriver(); }
                catch (SQLException ex) { jdbcAvailable = false; }
                J.reply(res, 200, Map.of("online", true,
                        "databaseConfigured", !AppConfig.dbPassword().isBlank(),
                        "jdbcDriverAvailable", jdbcAvailable));
                return;
            }
            if (method.equals("POST") && path.equals("/public/resolve-username")) {
                resolveUsername(req, res);
                return;
            }
            FirebaseIdentity.Identity identity = FirebaseIdentity.verify(J.bearer(req));
            try (Connection c = Db.open()) {
                if (method.equals("POST") && path.equals("/auth/register")) {
                    register(c, identity, J.body(req), res);
                    return;
                }
                Account me = findAccount(c, identity);
                if (method.equals("GET") && path.equals("/me")) {
                    J.reply(res, 200, me.view());
                } else if (path.equals("/users")) {
                    if (method.equals("GET")) { requireManager(me); J.reply(res, 200, query(c,
                            "SELECT id, fullName, username, email, firebaseUid, role, active, approved, createdAt FROM dbo.users ORDER BY fullName")); }
                    else if (method.equals("POST")) { requireManager(me); createUser(c, me, J.body(req), res); }
                    else notFound(res);
                } else if (path.matches("/users/\\d+") && method.equals("PUT")) {
                    requireManager(me);
                    changeUser(c, me, id(path, 2), J.body(req), res);
                } else if (path.equals("/products")) {
                    if (method.equals("GET")) J.reply(res, 200, query(c,
                            "SELECT id,sku,name,brand,category,priceCents,stock,imageUrl,imageData,sourceUrl,active FROM dbo.products ORDER BY category,name"));
                    else if (method.equals("POST")) { requireManager(me); saveProduct(c, me, 0, J.body(req), res); }
                    else notFound(res);
                } else if (path.matches("/products/\\d+") && method.equals("PUT")) {
                    requireManager(me); saveProduct(c, me, id(path, 2), J.body(req), res);
                } else if (path.matches("/products/\\d+/stock") && method.equals("POST")) {
                    requireManager(me); changeStock(c, me, id(path, 2), J.body(req), res);
                } else if (path.equals("/customers")) {
                    if (method.equals("GET")) J.reply(res, 200, query(c,
                            "SELECT c.id,c.name,c.address,c.municipality,c.phone,c.notes,c.latitude,c.longitude,"
                            + "c.sellerId,c.ownerUid,c.referenceBusiness,c.active,c.createdAt,"
                            + "u.fullName AS sellerName FROM dbo.customers c "
                            + "LEFT JOIN dbo.users u ON u.id=c.sellerId ORDER BY c.active DESC,c.name"));
                    else if (method.equals("POST")) saveCustomer(c, me, 0, J.body(req), res);
                    else notFound(res);
                } else if (path.matches("/customers/\\d+")) {
                    if (method.equals("PUT")) saveCustomer(c, me, id(path, 2), J.body(req), res);
                    else if (method.equals("DELETE")) archiveCustomer(c, me, id(path, 2), res);
                    else notFound(res);
                } else if (path.equals("/orders")) {
                    if (method.equals("GET")) listOrders(c, me, res);
                    else if (method.equals("POST")) createOrder(c, me, J.body(req), res);
                    else notFound(res);
                } else if (path.matches("/orders/\\d+") && method.equals("GET")) {
                    getOrder(c, me, id(path, 2), res);
                } else if (path.matches("/orders/\\d+/status") && method.equals("POST")) {
                    changeOrderStatus(c, me, id(path, 2), J.body(req), res);
                } else if (path.equals("/reports") && method.equals("GET")) {
                    reports(c, me, res);
                } else if (path.equals("/audit") && method.equals("GET")) {
                    requireManager(me);
                    J.reply(res, 200, query(c,
                            "SELECT TOP (200) a.*,u.fullName AS actor FROM dbo.audit a JOIN dbo.users u ON u.id=a.userId ORDER BY a.createdAt DESC"));
                } else if (path.equals("/catalog/import-initial") && method.equals("POST")) {
                    if (!me.owner()) throw new SecurityException("Solo el propietario puede importar el catálogo.");
                    int inserted = InitialCatalog.importProducts(c);
                    audit(c, me, "CATALOGO_IMPORTADO", "Productos importados: " + inserted);
                    J.reply(res, 200, Map.of("ok", true, "inserted", inserted));
                } else {
                    notFound(res);
                }
            }
        } catch (SecurityException e) {
            J.error(res, 403, e.getMessage());
        } catch (IllegalArgumentException e) {
            J.error(res, 400, e.getMessage());
        } catch (SQLIntegrityConstraintViolationException e) {
            J.error(res, 409, "Ya existe un registro con ese identificador, usuario o código.");
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "Error de SQL Server en " + method + " " + path, e);
            if (e.getErrorCode() == 2601 || e.getErrorCode() == 2627) {
                J.error(res, 409, "Ya existe un registro con ese identificador, usuario o código.");
                return;
            }
            String msg = e.getMessage() != null && (e.getMessage().contains("JDBC de SQL Server")
                    || e.getMessage().contains("No suitable driver"))
                    ? "No se cargó el controlador JDBC de SQL Server. Reconstruye el WAR Maven."
                    : AppConfig.dbPassword().isBlank()
                    ? "Debes configurar la contraseña privada de SQL Server en Tomcat."
                    : "No se pudo guardar o consultar la información. Comprueba la conexión a Somee.";
            J.error(res, 503, msg);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Error de solicitud " + method + " " + path, e);
            J.error(res, 503, "No se pudo completar la operación. Comprueba Internet e inténtalo nuevamente.");
        }
    }

    private record Account(long id, String uid, String name, String username, String email, String role,
                           boolean active, boolean approved) {
        boolean owner() { return role.equals("PROPIETARIO") && uid.equals(OWNER_UID); }
        boolean manager() { return owner() || role.equals("ADMINISTRADOR"); }
        Map<String, Object> view() { return Map.of("id", id, "uid", uid, "fullName", name,
                "username", username, "email", email, "role", role, "active", active, "approved", approved); }
    }
    private static Account findAccount(Connection c, FirebaseIdentity.Identity identity) throws SQLException {
        List<Map<String, Object>> rows = query(c, "SELECT id,firebaseUid,fullName,username,email,role,active,approved "
                + "FROM dbo.users WHERE firebaseUid=?", identity.uid());
        if (rows.isEmpty() && identity.uid().equals(OWNER_UID)) {
            try {
                update(c, "INSERT INTO dbo.users(id,firebaseUid,fullName,username,email,role,active,approved) "
                        + "VALUES (?,?,?,?,?,'PROPIETARIO',1,1)", Db.id(c), identity.uid(),
                        "Jose Miguel Roman Cruz", "propietario", identity.email().toLowerCase(Locale.ROOT));
            } catch (SQLIntegrityConstraintViolationException ignored) { /* Otro request creo el perfil. */ }
            rows = query(c, "SELECT id,firebaseUid,fullName,username,email,role,active,approved "
                    + "FROM dbo.users WHERE firebaseUid=?", identity.uid());
        }
        if (rows.isEmpty()) throw new SecurityException("Tu cuenta todavía no está registrada en RutaPedidos.");
        Map<String, Object> row = rows.get(0);
        Account account = new Account(((Number) row.get("id")).longValue(), str(row,"firebaseUid"), str(row,"fullName"),
                str(row,"username"), str(row,"email"), str(row,"role"),
                Boolean.TRUE.equals(row.get("active")), Boolean.TRUE.equals(row.get("approved")));
        if (!account.active() || !account.approved())
            throw new SecurityException("La cuenta está desactivada.");
        return account;
    }
    private static String str(Map<String,Object> row, String key) { return String.valueOf(row.getOrDefault(key, "")); }
    private static void requireManager(Account me) {
        if (!me.manager()) throw new SecurityException("Esta opción requiere permisos administrativos.");
    }
    private static long id(String path, int segment) {
        try { return Long.parseLong(path.split("/")[segment]); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("Identificador inválido."); }
    }
    private static void notFound(HttpServletResponse res) throws IOException {
        J.error(res, 404, "La opción solicitada no existe.");
    }
    private static List<Map<String,Object>> query(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            try (ResultSet rs = ps.executeQuery()) { return J.rows(rs); }
        }
    }
    private static int update(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            return ps.executeUpdate();
        }
    }
    private static void bind(PreparedStatement ps, Object... args) throws SQLException {
        for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
    }
    private static void audit(Connection c, Account me, String action, String detail) throws SQLException {
        update(c, "INSERT INTO dbo.audit(id,userId,action,detail) VALUES (?,?,?,?)",
                Db.id(c), me.id(), action, detail);
    }
    private static void rollback(Connection c) {
        try { c.rollback(); } catch (SQLException ignored) {}
    }
    private static String name(JsonObject data) {
        return J.string(data, "fullName", 160, true);
    }
    private static String username(JsonObject data) {
        String s = J.string(data, "username", 80, true).toLowerCase(Locale.ROOT);
        if (!s.matches("[a-z0-9._-]{3,80}"))
            throw new IllegalArgumentException("El usuario debe tener 3 caracteres o más, sin espacios.");
        return s;
    }
    private static String email(JsonObject data) {
        String e = J.string(data, "email", 320, true).toLowerCase(Locale.ROOT);
        if (!J.validEmail(e)) throw new IllegalArgumentException("El correo electrónico no es válido.");
        return e;
    }
    private void resolveUsername(HttpServletRequest req, HttpServletResponse res) throws Exception {
        String ip = req.getRemoteAddr();
        long window = System.currentTimeMillis() / 60000;
        if (LOOKUPS.size() > 4000) LOOKUPS.clear();
        Attempt at = LOOKUPS.compute(ip, (key, old) ->
                old == null || old.window() != window ? new Attempt(window, 1)
                        : new Attempt(window, old.count() + 1));
        if (at.count() > 12) throw new SecurityException("Demasiados intentos. Espera un minuto.");
        String user = username(J.body(req));
        try (Connection c = Db.open()) {
            List<Map<String,Object>> rows = query(c, "SELECT email FROM dbo.users WHERE username=? AND active=1", user);
            if (rows.isEmpty()) throw new SecurityException("No se pudo identificar la cuenta.");
            J.reply(res, 200, Map.of("email", rows.get(0).get("email")));
        }
    }
    private void register(Connection c, FirebaseIdentity.Identity identity, JsonObject data,
                          HttpServletResponse res) throws Exception {
        String fullName = name(data);
        String username = username(data);
        String email = email(data);
        if (!email.equalsIgnoreCase(identity.email()))
            throw new SecurityException("El correo no coincide con la cuenta autenticada en Firebase.");
        long id = Db.id(c);
        try {
            update(c, "INSERT INTO dbo.users(id,firebaseUid,fullName,username,email,role,active,approved) "
                    + "VALUES (?,?,?,?,?,'VENDEDOR',1,1)",
                    id, identity.uid(), fullName, username, email);
            update(c, "INSERT INTO dbo.audit(id,userId,action,detail) VALUES (?,?,?,?)",
                    Db.id(c), id, "REGISTRO", "Registro de vendedor desde acceso web");
        } catch (SQLException e) {
            if (e.getErrorCode() == 2601 || e.getErrorCode() == 2627)
                throw new IllegalArgumentException("El usuario o el correo ya están registrados.");
            throw e;
        }
        J.reply(res, 201, Map.of("ok", true, "role", "VENDEDOR"));
    }
    private void createUser(Connection c, Account me, JsonObject data, HttpServletResponse res) throws Exception {
        String fullname = name(data);
        String username = username(data);
        String email = email(data);
        String password = J.string(data, "password", 128, true);
        if (password.length() < 8)
            throw new IllegalArgumentException("La contraseña debe tener al menos ocho caracteres.");
        String role = J.str(data, "role").toUpperCase(Locale.ROOT);
        if (!role.equals("VENDEDOR") && !(role.equals("ADMINISTRADOR") && me.owner()))
            throw new SecurityException("No puedes asignar ese rol.");
        if (!query(c, "SELECT id FROM dbo.users WHERE username=? OR email=?", username, email).isEmpty())
            throw new IllegalArgumentException("Ya existe un vendedor con ese usuario o correo.");
        String uid = FirebaseIdentity.createUser(email, password, fullname);
        long id = Db.id(c);
        update(c, "INSERT INTO dbo.users(id,firebaseUid,fullName,username,email,role,active,approved) "
                + "VALUES (?,?,?,?,?,?,1,1)", id, uid, fullname, username, email, role);
        audit(c, me, "USUARIO_CREADO", "Usuario: " + username + " / Rol: " + role);
        J.reply(res, 201, Map.of("ok", true, "id", id));
    }
    private void changeUser(Connection c, Account me, long id, JsonObject data, HttpServletResponse res)
            throws Exception {
        List<Map<String,Object>> users = query(c, "SELECT firebaseUid,role FROM dbo.users WHERE id=?", id);
        if (users.isEmpty()) throw new IllegalArgumentException("No se encontró el usuario.");
        Map<String,Object> target = users.get(0);
        if (OWNER_UID.equals(target.get("firebaseUid"))) throw new SecurityException("La cuenta propietaria está protegida.");
        String role = J.str(data, "role").toUpperCase(Locale.ROOT);
        if (!role.equals("VENDEDOR") && !(role.equals("ADMINISTRADOR") && me.owner()))
            throw new SecurityException("No puedes asignar ese rol.");
        if (!me.owner() && !"VENDEDOR".equals(target.get("role")))
            throw new SecurityException("Un administrador solo puede modificar vendedores.");
        boolean active = J.bool(data, "active", true);
        update(c, "UPDATE dbo.users SET role=?,active=?,approved=1 WHERE id=?", role, active, id);
        audit(c, me, "USUARIO_ACTUALIZADO", "Identificador: " + id + " / Rol: " + role);
        J.reply(res, 200, Map.of("ok", true));
    }

    private void saveProduct(Connection c, Account me, long id, JsonObject data, HttpServletResponse res) throws Exception {
        String sku = J.string(data, "sku", 80, true).toUpperCase(Locale.ROOT);
        String productName = J.string(data, "name", 220, true);
        String brand = J.string(data, "brand", 160, false);
        String category = J.string(data, "category", 160, false);
        long price = J.num(data, "priceCents", 1, 999_999_999L);
        int stock = Math.toIntExact(J.num(data, "stock", 0, 1_000_000));
        String imageUrl = J.string(data, "imageUrl", 2000, false);
        String imageData = J.string(data, "imageData", 120_000, false);
        String sourceUrl = J.string(data, "sourceUrl", 2000, false);
        boolean active = J.bool(data, "active", true);
        if (!imageUrl.isBlank() && !imageUrl.startsWith("https://") && !imageUrl.startsWith("asset:"))
            throw new IllegalArgumentException("Utiliza una URL HTTPS para las imágenes.");
        if (!imageData.isBlank() && !imageData.matches("^data:image/(jpeg|png|webp);base64,[A-Za-z0-9+/=]+$"))
            throw new IllegalArgumentException("La imagen seleccionada no es válida.");
        boolean changed = false;
        c.setAutoCommit(false);
        try {
            if (id == 0) {
                id = Db.id(c);
                update(c, "INSERT INTO dbo.products(id,sku,name,brand,category,priceCents,stock,imageUrl,imageData,sourceUrl,active)"
                        + " VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                        id, sku, productName, brand, category, price, stock, imageUrl,
                        imageData.isBlank() ? null : imageData, sourceUrl, active);
                changed = stock > 0;
                if (changed) stockMovement(c, me, id, stock, "Inventario inicial", null);
            } else {
                List<Map<String,Object>> rows = query(c,
                        "SELECT stock FROM dbo.products WITH (UPDLOCK,HOLDLOCK) WHERE id=?", id);
                if (rows.isEmpty()) throw new IllegalArgumentException("No se encontró el producto.");
                int oldStock = ((Number) rows.get(0).get("stock")).intValue();
                update(c, "UPDATE dbo.products SET sku=?,name=?,brand=?,category=?,priceCents=?,stock=?,"
                                + "imageUrl=?,imageData=?,sourceUrl=?,active=? WHERE id=?",
                        sku, productName, brand, category, price, stock, imageUrl,
                        imageData.isBlank() ? null : imageData, sourceUrl, active, id);
                if (oldStock != stock) stockMovement(c, me, id, stock - oldStock, "Ajuste manual de inventario", null);
            }
            audit(c, me, "PRODUCTO_GUARDADO", "SKU: " + sku);
            c.commit();
        } catch (Exception ex) { rollback(c); throw ex; }
        finally { c.setAutoCommit(true); }
        J.reply(res, 200, Map.of("ok", true, "id", id));
    }
    private void changeStock(Connection c, Account me, long id, JsonObject data, HttpServletResponse res) throws Exception {
        int delta = Math.toIntExact(J.num(data, "delta", -1_000_000, 1_000_000));
        if (delta == 0) throw new IllegalArgumentException("Indica una cantidad distinta de cero.");
        c.setAutoCommit(false);
        try {
            List<Map<String,Object>> rows = query(c, "SELECT stock FROM dbo.products WITH (UPDLOCK,HOLDLOCK) WHERE id=?", id);
            if (rows.isEmpty()) throw new IllegalArgumentException("Producto no encontrado.");
            long after = ((Number) rows.get(0).get("stock")).longValue() + delta;
            if (after < 0 || after > Integer.MAX_VALUE)
                throw new IllegalArgumentException("La operación dejaría existencias inválidas.");
            update(c, "UPDATE dbo.products SET stock=? WHERE id=?", after, id);
            stockMovement(c, me, id, delta, "Ajuste manual de inventario", null);
            audit(c, me, "INVENTARIO_AJUSTADO", "Producto #" + id + ": " + delta);
            c.commit();
        } catch (Exception ex) { rollback(c); throw ex; }
        finally { c.setAutoCommit(true); }
        J.reply(res, 200, Map.of("ok", true));
    }
    private void saveCustomer(Connection c, Account me, long id, JsonObject data, HttpServletResponse res) throws Exception {
        String customerName = J.string(data, "name", 180, true);
        String address = J.string(data, "address", 400, true);
        String municipality = J.string(data, "municipality", 120, true);
        String phone = J.string(data, "phone", 40, false);
        String notes = J.string(data, "notes", 1000, false);
        Double lat = coordinate(data, "latitude", -90, 90);
        Double lng = coordinate(data, "longitude", -180, 180);
        if (id == 0) {
            id = Db.id(c);
            update(c, "INSERT INTO dbo.customers(id,name,address,municipality,phone,notes,latitude,longitude,"
                            + "sellerId,ownerUid,active,referenceBusiness) VALUES(?,?,?,?,?,?,?,?,?,?,1,0)",
                    id, customerName, address, municipality, phone, notes, lat, lng, me.id(), me.uid());
        } else {
            List<Map<String,Object>> rows = query(c, "SELECT ownerUid FROM dbo.customers WHERE id=?", id);
            if (rows.isEmpty()) throw new IllegalArgumentException("Cliente no encontrado.");
            if (!me.manager() && !me.uid().equals(rows.get(0).get("ownerUid")))
                throw new SecurityException("Solo puedes editar los clientes que registraste.");
            update(c, "UPDATE dbo.customers SET name=?,address=?,municipality=?,phone=?,notes=?,"
                            + "latitude=?,longitude=? WHERE id=?",
                    customerName, address, municipality, phone, notes, lat, lng, id);
        }
        audit(c, me, "CLIENTE_GUARDADO", "Cliente #" + id + ": " + customerName);
        J.reply(res, 200, Map.of("ok", true, "id", id));
    }
    private void archiveCustomer(Connection c, Account me, long id, HttpServletResponse res) throws Exception {
        List<Map<String,Object>> rows = query(c, "SELECT ownerUid FROM dbo.customers WHERE id=?", id);
        if (rows.isEmpty()) throw new IllegalArgumentException("Cliente no encontrado.");
        if (!me.manager() && !me.uid().equals(rows.get(0).get("ownerUid")))
            throw new SecurityException("Solo puedes desactivar tus propios clientes.");
        update(c, "UPDATE dbo.customers SET active=0 WHERE id=?", id);
        audit(c, me, "CLIENTE_DESACTIVADO", "Cliente #" + id);
        J.reply(res, 200, Map.of("ok", true));
    }
    private static Double coordinate(JsonObject data, String key, double min, double max) {
        JsonElement el = data.get(key);
        if (el == null || el.isJsonNull() || el.getAsString().isBlank()) return null;
        try {
            double value = el.getAsDouble();
            if (!Double.isFinite(value) || value < min || value > max) throw new NumberFormatException();
            return value;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Coordenada " + key + " inválida.");
        }
    }
    private static void stockMovement(Connection c, Account me, long product, int delta,
                                      String description, Long order) throws SQLException {
        update(c, "INSERT INTO dbo.stock_movements(id,productId,delta,description,performedBy,orderId) "
                + "VALUES (?,?,?,?,?,?)", Db.id(c), product, delta, description, me.id(), order);
    }
    private void listOrders(Connection c, Account me, HttpServletResponse res) throws Exception {
        String sql = "SELECT TOP (250) o.id,o.customerId,o.sellerId,o.sellerUid,o.createdAt,o.totalCents,"
                + "o.status,o.note,o.lineCount,c.name AS customerName,u.fullName AS sellerName "
                + "FROM dbo.orders o JOIN dbo.customers c ON c.id=o.customerId "
                + "JOIN dbo.users u ON u.id=o.sellerId "
                + (me.manager() ? "" : "WHERE o.sellerId=? ")
                + "ORDER BY o.createdAt DESC";
        J.reply(res, 200, me.manager() ? query(c,sql) : query(c,sql,me.id()));
    }
    private void getOrder(Connection c, Account me, long id, HttpServletResponse res) throws Exception {
        List<Map<String,Object>> data = query(c,
                "SELECT o.*,c.name AS customerName,u.fullName AS sellerName FROM dbo.orders o "
                + "JOIN dbo.customers c ON c.id=o.customerId JOIN dbo.users u ON u.id=o.sellerId WHERE o.id=?",id);
        if (data.isEmpty()) throw new IllegalArgumentException("No se encontró el pedido.");
        if (!me.manager() && ((Number)data.get(0).get("sellerId")).longValue() != me.id())
            throw new SecurityException("No tienes acceso a ese pedido.");
        List<Map<String,Object>> lines = query(c,
                "SELECT l.id,l.productId,l.productNameSnapshot,l.priceCents,l.quantity,l.subtotalCents "
                + "FROM dbo.order_lines l WHERE l.orderId=? ORDER BY l.id", id);
        J.reply(res, 200, Map.of("order", data.get(0), "lines", lines));
    }
    private void createOrder(Connection c, Account me, JsonObject data, HttpServletResponse res) throws Exception {
        long customerId = J.num(data, "customerId", 1, Long.MAX_VALUE);
        String note = J.string(data, "note", 400, false);
        JsonArray requested = J.array(data, "items");
        if (requested.isEmpty() || requested.size() > 12)
            throw new IllegalArgumentException("Selecciona entre 1 y 12 productos.");
        List<OrderItem> items = new ArrayList<>();
        Set<Long> unique = new HashSet<>();
        for (JsonElement element : requested) {
            if (!element.isJsonObject()) throw new IllegalArgumentException("Producto inválido.");
            JsonObject line = element.getAsJsonObject();
            long productId = J.num(line, "productId", 1, Long.MAX_VALUE);
            int quantity = Math.toIntExact(J.num(line, "quantity", 1, 10000));
            if (!unique.add(productId)) throw new IllegalArgumentException("Un producto aparece dos veces.");
            items.add(new OrderItem(productId, quantity));
        }
        // Orden uniforme de bloqueo para reducir conflictos entre vendedores.
        items.sort((a,b) -> Long.compare(a.productId(), b.productId()));
        c.setAutoCommit(false);
        try {
            List<Map<String,Object>> customer = query(c,
                    "SELECT active FROM dbo.customers WHERE id=?", customerId);
            if (customer.isEmpty() || !Boolean.TRUE.equals(customer.get(0).get("active")))
                throw new IllegalArgumentException("El cliente no está disponible.");
            long total = 0;
            List<PricedLine> lines = new ArrayList<>();
            for (OrderItem item : items) {
                List<Map<String,Object>> products = query(c,
                        "SELECT name,priceCents,stock,active FROM dbo.products WITH (UPDLOCK,HOLDLOCK) WHERE id=?",
                        item.productId());
                if (products.isEmpty() || !Boolean.TRUE.equals(products.get(0).get("active")))
                    throw new IllegalArgumentException("Un producto seleccionado ya no está disponible.");
                Map<String,Object> product = products.get(0);
                int stock = ((Number)product.get("stock")).intValue();
                if (stock < item.quantity())
                    throw new IllegalArgumentException("Existencias insuficientes de " + str(product,"name") + ".");
                long price = ((Number)product.get("priceCents")).longValue();
                if (price < 1 || price > 999_999_999L)
                    throw new IllegalArgumentException("El producto tiene un precio inválido.");
                long subtotal = Math.multiplyExact(price, item.quantity());
                total = Math.addExact(total, subtotal);
                if (total > 999_999_999L)
                    throw new IllegalArgumentException("El pedido supera el monto máximo permitido.");
                lines.add(new PricedLine(item.productId(), item.quantity(), str(product,"name"), price, subtotal));
            }
            long orderId = Db.id(c);
            update(c, "INSERT INTO dbo.orders(id,customerId,sellerId,sellerUid,totalCents,status,note,lineCount) "
                    + "VALUES(?,?,?,?,?,'REGISTRADO',?,?)",
                    orderId, customerId, me.id(), me.uid(), total, note, lines.size());
            for (PricedLine line : lines) {
                update(c, "INSERT INTO dbo.order_lines(id,orderId,productId,sellerId,sellerUid,"
                                + "productNameSnapshot,priceCents,quantity,subtotalCents) VALUES (?,?,?,?,?,?,?,?,?)",
                        Db.id(c), orderId, line.productId(), me.id(), me.uid(), line.name(),
                        line.price(), line.quantity(), line.subtotal());
                int changed = update(c, "UPDATE dbo.products SET stock=stock-? WHERE id=? AND stock>=?",
                        line.quantity(), line.productId(), line.quantity());
                if (changed != 1) throw new IllegalArgumentException("El inventario cambió. Inténtalo de nuevo.");
                stockMovement(c, me, line.productId(), -line.quantity(), "Pedido #" + orderId, orderId);
            }
            audit(c, me, "PEDIDO_REGISTRADO", "Pedido #" + orderId + " / Total: " + total + " centavos");
            c.commit();
            J.reply(res, 201, Map.of("ok", true, "id", orderId, "totalCents", total));
        } catch (Exception ex) { rollback(c); throw ex; }
        finally { c.setAutoCommit(true); }
    }
    private void changeOrderStatus(Connection c, Account me, long id, JsonObject data, HttpServletResponse res) throws Exception {
        String status = J.str(data, "status").toUpperCase(Locale.ROOT);
        if (!status.equals("ANULADO") && !status.equals("ENTREGADO"))
            throw new IllegalArgumentException("Estado de pedido inválido.");
        c.setAutoCommit(false);
        try {
            List<Map<String,Object>> orders = query(c,
                    "SELECT status,sellerId FROM dbo.orders WITH (UPDLOCK,HOLDLOCK) WHERE id=?", id);
            if (orders.isEmpty()) throw new IllegalArgumentException("Pedido no encontrado.");
            Map<String,Object> order = orders.get(0);
            if (!me.manager() && ((Number)order.get("sellerId")).longValue() != me.id())
                throw new SecurityException("No puedes modificar este pedido.");
            if (!"REGISTRADO".equals(order.get("status")))
                throw new IllegalArgumentException("El pedido ya fue entregado o anulado.");
            if (status.equals("ANULADO")) {
                List<Map<String,Object>> lines = query(c,
                        "SELECT productId,quantity FROM dbo.order_lines WHERE orderId=?", id);
                if (lines.isEmpty()) throw new IllegalArgumentException("No se encontraron sus productos.");
                for (Map<String,Object> line : lines) {
                    long product = ((Number)line.get("productId")).longValue();
                    int qty = ((Number)line.get("quantity")).intValue();
                    int changed = update(c, "UPDATE dbo.products SET stock=stock+? "
                            + "WHERE id=? AND stock<=?", qty, product, Integer.MAX_VALUE - qty);
                    if (changed != 1) throw new IllegalArgumentException("No se pudo restablecer el inventario.");
                    stockMovement(c, me, product, qty, "Anulación de pedido #" + id, id);
                }
            }
            int changed = update(c, "UPDATE dbo.orders SET status=? WHERE id=? AND status='REGISTRADO'",
                    status,id);
            if (changed != 1) throw new IllegalArgumentException("El estado del pedido cambió.");
            audit(c, me, "PEDIDO_" + status, "Pedido #" + id);
            c.commit();
            J.reply(res, 200, Map.of("ok", true));
        } catch (Exception ex) { rollback(c); throw ex; }
        finally { c.setAutoCommit(true); }
    }
    private void reports(Connection c, Account me, HttpServletResponse res) throws Exception {
        java.time.ZoneId zone = java.time.ZoneId.of("America/El_Salvador");
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now(zone);
        long today = now.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli();
        long month = now.toLocalDate().withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli();
        String filter = "WHERE status IN ('REGISTRADO','ENTREGADO')" + (me.manager() ? "" : " AND sellerId=?");
        String totalsSql = "SELECT COUNT_BIG(*) AS cantidadPedidos,"
                + "COALESCE(SUM(totalCents),CONVERT(BIGINT,0)) AS totalCents,"
                + "COALESCE(SUM(CASE WHEN createdAt>=? THEN totalCents ELSE 0 END),CONVERT(BIGINT,0)) AS hoyCents,"
                + "COALESCE(SUM(CASE WHEN createdAt>=? THEN totalCents ELSE 0 END),CONVERT(BIGINT,0)) AS mesCents "
                + "FROM dbo.orders " + filter;
        List<Map<String,Object>> totals = me.manager()
                ? query(c,totalsSql,today,month) : query(c,totalsSql,today,month,me.id());
        String day = "CONVERT(date,DATEADD(DAY,CONVERT(int,(createdAt-21600000)/86400000),CONVERT(date,'19700101')))";
        String dailySql = "SELECT TOP(30) " + day + " AS fecha,COUNT_BIG(*) AS cantidadPedidos,"
                + "SUM(totalCents) AS totalCents FROM dbo.orders " + filter
                + " GROUP BY " + day + " ORDER BY fecha DESC";
        List<Map<String,Object>> days = me.manager() ? query(c,dailySql) : query(c,dailySql,me.id());
        String topSql = "SELECT TOP(7) l.productId,MAX(l.productNameSnapshot) AS name,"
                + "SUM(CONVERT(BIGINT,l.quantity)) AS cantidad "
                + "FROM dbo.order_lines l JOIN dbo.orders o ON o.id=l.orderId "
                + "WHERE o.status IN ('REGISTRADO','ENTREGADO')"
                + (me.manager() ? "" : " AND o.sellerId=?")
                + " GROUP BY l.productId ORDER BY cantidad DESC";
        List<Map<String,Object>> products = me.manager() ? query(c,topSql) : query(c,topSql,me.id());
        J.reply(res, 200, Map.of("totals", totals.get(0), "daily", days, "topProducts", products));
    }
    private record OrderItem(long productId, int quantity) {}
    private record PricedLine(long productId,int quantity,String name,long price,long subtotal) {}
}
