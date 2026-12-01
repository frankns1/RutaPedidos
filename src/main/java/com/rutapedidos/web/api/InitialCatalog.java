package com.rutapedidos.web.api;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Catálogo de referencias comerciales de la versión Android.
 * No contiene ventas ficticias ni clientes supuestos.
 * Solo se importa a petición explícita del propietario.
 */
public final class InitialCatalog {
    private InitialCatalog() {}
    private static final Object[][] PRODUCTS = {
        {"DIA-150N","Nachos sabor queso 150 g","Diana","Boquitas",112L,65},
        {"DIA-250C","Centavitos salsa queso 250 g","Diana","Boquitas",114L,50},
        {"DIA-040CH","Churritos 44 g","Diana","Boquitas",42L,110},
        {"LID-600A","Pan dulce Alemana 600 g","Lido","Panadería",375L,28},
        {"LID-415H","Pan para hamburguesa ajonjolí 415 g","Lido","Panadería",175L,33},
        {"BIM-720B","Pan blanco extra grande 720 g","Bimbo","Panadería",255L,38},
        {"BIM-039N","Pan dulce Nito 39 g","Bimbo","Panadería",39L,90},
        {"DUC-795V","Frijol volteado rojo 795 g","Ducal","Abarrotes",130L,44},
        {"DUC-794E","Frijoles rojos enteros 794 g","Ducal","Abarrotes",195L,42},
        {"DIA-050E","Elotitos con piquete Diana 157 g","Diana","Boquitas",135L,95},
        {"DIA-060J","Jalapeños Diana 60 g","Diana","Boquitas",65L,72},
        {"DIA-125P","Palitos Diana 125 g","Diana","Boquitas",85L,60},
        {"DIA-140T","Tortillitas para dip Diana 496 g","Diana","Boquitas",225L,55},
        {"DIA-085Z","Maní japonés Diana 80 g","Diana","Boquitas",75L,68},
        {"BIM-050G","Gansito Marinela 50 g","Marinela","Panadería",60L,120},
        {"BIM-080P","Pingüinos Marinela 80 g","Marinela","Panadería",95L,80},
        {"BIM-160D","Donas Bimbo 150 g","Bimbo","Panadería",160L,48},
        {"NAT-400T","Salsa de tomate Natura's 430 g","Natura's","Abarrotes",145L,52},
        {"NAT-200R","Salsa ranchera Natura's 200 g","Natura's","Abarrotes",95L,61},
        {"MCC-200M","Mayonesa McCormick 205 g","McCormick","Abarrotes",145L,54},
        {"RIK-100C","Café Riko 100 g","Riko","Bebidas",145L,42},
        {"SAL-1000L","Leche entera Salud 1 litro","Salud","Lácteos",165L,38},
        {"POZ-200M","Galletas María Pozuelo 200 g","Pozuelo","Galletas",105L,74},
        {"MAS-1000H","Harina de maíz Maseca 1 kg","Maseca","Abarrotes",165L,63},
        {"POZ-240C","Galletas Chiky Pozuelo 240 g","Pozuelo","Galletas",140L,70},
        {"DUC-430F","Frijoles volteados Ducal 400 g","Ducal","Abarrotes",105L,53}
    };
    public static int importProducts(Connection connection) throws SQLException {
        try (PreparedStatement count = connection.prepareStatement("SELECT COUNT(*) FROM dbo.products");
             ResultSet rs = count.executeQuery()) {
            rs.next();
            if (rs.getLong(1) != 0) throw new IllegalArgumentException(
                    "Ya hay productos. No se puede importar el catálogo para evitar duplicados.");
        }
        connection.setAutoCommit(false);
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO dbo.products(id,sku,name,brand,category,priceCents,stock,imageUrl,active) "
                + "VALUES (?,?,?,?,?,?,?,?,1)")) {
            for (int i = 0; i < PRODUCTS.length; i++) {
                Object[] p = PRODUCTS[i];
                ps.setLong(1, i+1L);
                ps.setString(2,(String)p[0]);
                ps.setString(3,(String)p[1]);
                ps.setString(4,(String)p[2]);
                ps.setString(5,(String)p[3]);
                ps.setLong(6,(Long)p[4]);
                ps.setInt(7,(Integer)p[5]);
                ps.setString(8,"asset:"+p[0]);
                ps.addBatch();
            }
            ps.executeBatch();
            connection.commit();
            return PRODUCTS.length;
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }
}
