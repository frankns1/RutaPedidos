/*
    RUTAPEDIDOS: estructura SQL Server para Android + Web
    Base de datos recomendada en Somee: RutaPedidosDB

    IMPORTANTE:
    1. Cree primero la base de datos RutaPedidosDB en el panel de Somee.
    2. Abra la herramienta de consultas y SELECCIONE ESA BASE DE DATOS.
    3. Ejecute este script completo. NO contiene CREATE DATABASE ni USE.
    4. NO elimine las tablas existentes ni sus datos.
    5. El script NO crea usuarios ficticios, pedidos ni productos de ejemplo.
    6. NO guarde contrasenas de Firebase en SQL Server.

    Compatible con SQL Server 2016 o posterior (se recomienda 2019/2022).
    Los campos y los IDs BIGINT conservan los modelos de Android.
    Las fechas createdAt usan milisegundos Unix (UTC), igual que Kotlin.
    Los reportes agrupan por dia local de El Salvador (UTC-6).
*/

SET NOCOUNT ON;
SET XACT_ABORT ON;

BEGIN TRY
    BEGIN TRANSACTION;

    /* IDs nuevos generados en SQL. Los IDs existentes de Firestore pueden
       migrarse sin cambios indicando expresamente el valor de id. */
    IF OBJECT_ID(N'dbo.RutaPedidosIdSeq', N'SO') IS NULL
        EXEC(N'CREATE SEQUENCE dbo.RutaPedidosIdSeq AS BIGINT START WITH 8000000000000000 INCREMENT BY 1 NO CYCLE');

    IF OBJECT_ID(N'dbo.users', N'U') IS NULL
    BEGIN
        CREATE TABLE dbo.users (
            id                  BIGINT NOT NULL CONSTRAINT DF_users_id DEFAULT (NEXT VALUE FOR dbo.RutaPedidosIdSeq),
            firebaseUid         NVARCHAR(128) NOT NULL,
            fullName            NVARCHAR(160) NOT NULL,
            username            NVARCHAR(80) NOT NULL,
            email               NVARCHAR(320) NOT NULL,
            role                NVARCHAR(20) NOT NULL CONSTRAINT DF_users_role DEFAULT (N'VENDEDOR'),
            active              BIT NOT NULL CONSTRAINT DF_users_active DEFAULT (1),
            approved            BIT NOT NULL CONSTRAINT DF_users_approved DEFAULT (1),
            mustChangePassword  BIT NOT NULL CONSTRAINT DF_users_change_password DEFAULT (0),
            createdAt           BIGINT NOT NULL CONSTRAINT DF_users_created DEFAULT (DATEDIFF_BIG(MILLISECOND, '19700101', SYSUTCDATETIME())),
            CONSTRAINT PK_users PRIMARY KEY (id),
            CONSTRAINT UQ_users_firebaseUid UNIQUE (firebaseUid),
            CONSTRAINT UQ_users_username UNIQUE (username),
            CONSTRAINT UQ_users_email UNIQUE (email),
            CONSTRAINT CK_users_role CHECK (role IN (N'PROPIETARIO', N'ADMINISTRADOR', N'VENDEDOR')),
            CONSTRAINT CK_users_name CHECK (LEN(LTRIM(RTRIM(fullName))) > 0),
            CONSTRAINT CK_users_username CHECK (LEN(LTRIM(RTRIM(username))) > 0)
        );
    END;

    IF OBJECT_ID(N'dbo.customers', N'U') IS NULL
    BEGIN
        CREATE TABLE dbo.customers (
            id                  BIGINT NOT NULL CONSTRAINT DF_customers_id DEFAULT (NEXT VALUE FOR dbo.RutaPedidosIdSeq),
            name                NVARCHAR(180) NOT NULL,
            address             NVARCHAR(400) NOT NULL,
            municipality        NVARCHAR(120) NOT NULL CONSTRAINT DF_customers_municipality DEFAULT (N'Sonsonate'),
            phone               NVARCHAR(40) NOT NULL CONSTRAINT DF_customers_phone DEFAULT (N''),
            notes               NVARCHAR(1000) NOT NULL CONSTRAINT DF_customers_notes DEFAULT (N''),
            latitude            FLOAT NULL,
            longitude           FLOAT NULL,
            sellerId            BIGINT NULL,
            ownerUid            NVARCHAR(128) NOT NULL,
            active              BIT NOT NULL CONSTRAINT DF_customers_active DEFAULT (1),
            referenceBusiness   BIT NOT NULL CONSTRAINT DF_customers_reference DEFAULT (0),
            createdAt           BIGINT NOT NULL CONSTRAINT DF_customers_created DEFAULT (DATEDIFF_BIG(MILLISECOND, '19700101', SYSUTCDATETIME())),
            CONSTRAINT PK_customers PRIMARY KEY (id),
            CONSTRAINT FK_customers_seller FOREIGN KEY (sellerId) REFERENCES dbo.users(id),
            CONSTRAINT FK_customers_owner FOREIGN KEY (ownerUid) REFERENCES dbo.users(firebaseUid),
            CONSTRAINT CK_customers_name CHECK (LEN(LTRIM(RTRIM(name))) > 0),
            CONSTRAINT CK_customers_lat CHECK (latitude IS NULL OR latitude BETWEEN -90 AND 90),
            CONSTRAINT CK_customers_lon CHECK (longitude IS NULL OR longitude BETWEEN -180 AND 180)
        );
    END;

    IF OBJECT_ID(N'dbo.products', N'U') IS NULL
    BEGIN
        CREATE TABLE dbo.products (
            id                  BIGINT NOT NULL CONSTRAINT DF_products_id DEFAULT (NEXT VALUE FOR dbo.RutaPedidosIdSeq),
            sku                 NVARCHAR(80) NOT NULL,
            name                NVARCHAR(220) NOT NULL,
            brand               NVARCHAR(160) NOT NULL CONSTRAINT DF_products_brand DEFAULT (N''),
            category            NVARCHAR(160) NOT NULL CONSTRAINT DF_products_category DEFAULT (N''),
            priceCents          BIGINT NOT NULL,
            stock               INT NOT NULL CONSTRAINT DF_products_stock DEFAULT (0),
            imageUrl            NVARCHAR(2000) NOT NULL CONSTRAINT DF_products_imageUrl DEFAULT (N''),
            sourceUrl           NVARCHAR(2000) NOT NULL CONSTRAINT DF_products_sourceUrl DEFAULT (N''),
            /* Compatibilidad con imagenes de galeria almacenadas en Firestore.
               Para produccion, preferir archivo externo + imageUrl: Somee gratis
               tiene poco espacio y Base64 ocupa mas que el archivo original. */
            imageData           NVARCHAR(MAX) NULL,
            active              BIT NOT NULL CONSTRAINT DF_products_active DEFAULT (1),
            CONSTRAINT PK_products PRIMARY KEY (id),
            CONSTRAINT UQ_products_sku UNIQUE (sku),
            CONSTRAINT CK_products_price CHECK (priceCents > 0),
            CONSTRAINT CK_products_stock CHECK (stock >= 0),
            CONSTRAINT CK_products_name CHECK (LEN(LTRIM(RTRIM(name))) > 0)
        );
    END;

    IF OBJECT_ID(N'dbo.orders', N'U') IS NULL
    BEGIN
        CREATE TABLE dbo.orders (
            id                  BIGINT NOT NULL CONSTRAINT DF_orders_id DEFAULT (NEXT VALUE FOR dbo.RutaPedidosIdSeq),
            customerId          BIGINT NOT NULL,
            sellerId            BIGINT NOT NULL,
            sellerUid           NVARCHAR(128) NOT NULL,
            createdAt           BIGINT NOT NULL CONSTRAINT DF_orders_created DEFAULT (DATEDIFF_BIG(MILLISECOND, '19700101', SYSUTCDATETIME())),
            totalCents          BIGINT NOT NULL,
            status              NVARCHAR(16) NOT NULL CONSTRAINT DF_orders_status DEFAULT (N'REGISTRADO'),
            note                NVARCHAR(400) NOT NULL CONSTRAINT DF_orders_note DEFAULT (N''),
            lineCount           INT NOT NULL,
            CONSTRAINT PK_orders PRIMARY KEY (id),
            CONSTRAINT FK_orders_customer FOREIGN KEY (customerId) REFERENCES dbo.customers(id),
            CONSTRAINT FK_orders_seller FOREIGN KEY (sellerId) REFERENCES dbo.users(id),
            CONSTRAINT FK_orders_sellerUid FOREIGN KEY (sellerUid) REFERENCES dbo.users(firebaseUid),
            CONSTRAINT CK_orders_total CHECK (totalCents > 0),
            CONSTRAINT CK_orders_count CHECK (lineCount BETWEEN 1 AND 12),
            CONSTRAINT CK_orders_status CHECK (status IN (N'REGISTRADO', N'ENTREGADO', N'ANULADO'))
        );
    END;

    IF OBJECT_ID(N'dbo.order_lines', N'U') IS NULL
    BEGIN
        CREATE TABLE dbo.order_lines (
            id                  BIGINT NOT NULL CONSTRAINT DF_order_lines_id DEFAULT (NEXT VALUE FOR dbo.RutaPedidosIdSeq),
            orderId             BIGINT NOT NULL,
            productId           BIGINT NOT NULL,
            sellerId            BIGINT NOT NULL,
            sellerUid           NVARCHAR(128) NOT NULL,
            productNameSnapshot NVARCHAR(220) NOT NULL,
            priceCents          BIGINT NOT NULL,
            quantity            INT NOT NULL,
            subtotalCents       BIGINT NOT NULL,
            CONSTRAINT PK_order_lines PRIMARY KEY (id),
            CONSTRAINT UQ_order_lines_order_product UNIQUE (orderId, productId),
            CONSTRAINT FK_order_lines_order FOREIGN KEY (orderId) REFERENCES dbo.orders(id),
            CONSTRAINT FK_order_lines_product FOREIGN KEY (productId) REFERENCES dbo.products(id),
            CONSTRAINT FK_order_lines_seller FOREIGN KEY (sellerId) REFERENCES dbo.users(id),
            CONSTRAINT FK_order_lines_sellerUid FOREIGN KEY (sellerUid) REFERENCES dbo.users(firebaseUid),
            CONSTRAINT CK_order_lines_price CHECK (priceCents > 0),
            CONSTRAINT CK_order_lines_qty CHECK (quantity BETWEEN 1 AND 10000),
            CONSTRAINT CK_order_lines_subtotal CHECK (subtotalCents = priceCents * CONVERT(BIGINT, quantity))
        );
    END;

    IF OBJECT_ID(N'dbo.stock_movements', N'U') IS NULL
    BEGIN
        CREATE TABLE dbo.stock_movements (
            id                  BIGINT NOT NULL CONSTRAINT DF_stock_movements_id DEFAULT (NEXT VALUE FOR dbo.RutaPedidosIdSeq),
            productId           BIGINT NOT NULL,
            delta               INT NOT NULL,
            description         NVARCHAR(400) NOT NULL,
            performedBy         BIGINT NOT NULL,
            orderId             BIGINT NULL,
            createdAt           BIGINT NOT NULL CONSTRAINT DF_stock_movements_created DEFAULT (DATEDIFF_BIG(MILLISECOND, '19700101', SYSUTCDATETIME())),
            CONSTRAINT PK_stock_movements PRIMARY KEY (id),
            CONSTRAINT FK_stock_movements_product FOREIGN KEY (productId) REFERENCES dbo.products(id),
            CONSTRAINT FK_stock_movements_user FOREIGN KEY (performedBy) REFERENCES dbo.users(id),
            CONSTRAINT FK_stock_movements_order FOREIGN KEY (orderId) REFERENCES dbo.orders(id),
            CONSTRAINT CK_stock_movements_delta CHECK (delta <> 0)
        );
    END;

    IF OBJECT_ID(N'dbo.audit', N'U') IS NULL
    BEGIN
        CREATE TABLE dbo.audit (
            id                  BIGINT NOT NULL CONSTRAINT DF_audit_id DEFAULT (NEXT VALUE FOR dbo.RutaPedidosIdSeq),
            userId              BIGINT NOT NULL,
            action              NVARCHAR(120) NOT NULL,
            detail              NVARCHAR(2000) NOT NULL CONSTRAINT DF_audit_detail DEFAULT (N''),
            createdAt           BIGINT NOT NULL CONSTRAINT DF_audit_created DEFAULT (DATEDIFF_BIG(MILLISECOND, '19700101', SYSUTCDATETIME())),
            CONSTRAINT PK_audit PRIMARY KEY (id),
            CONSTRAINT FK_audit_user FOREIGN KEY (userId) REFERENCES dbo.users(id)
        );
    END;

    /* Indices para listados, historial y reportes. */
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.customers') AND name = N'IX_customers_seller_active')
        CREATE INDEX IX_customers_seller_active ON dbo.customers(sellerId, active);
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.products') AND name = N'IX_products_active_category')
        CREATE INDEX IX_products_active_category ON dbo.products(active, category);
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.orders') AND name = N'IX_orders_seller_date')
        CREATE INDEX IX_orders_seller_date ON dbo.orders(sellerId, createdAt DESC);
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.orders') AND name = N'IX_orders_status_date')
        CREATE INDEX IX_orders_status_date ON dbo.orders(status, createdAt DESC);
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.order_lines') AND name = N'IX_order_lines_product')
        CREATE INDEX IX_order_lines_product ON dbo.order_lines(productId);
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.stock_movements') AND name = N'IX_stock_movements_product_date')
        CREATE INDEX IX_stock_movements_product_date ON dbo.stock_movements(productId, createdAt DESC);
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.audit') AND name = N'IX_audit_createdAt')
        CREATE INDEX IX_audit_createdAt ON dbo.audit(createdAt DESC);

    /* Vistas: pedidos anulados no cuentan como ventas.
       Las fechas se convierten a UTC-6, horario de El Salvador. */
    IF OBJECT_ID(N'dbo.v_reporte_ventas_diarias', N'V') IS NULL
        EXEC(N'
            CREATE VIEW dbo.v_reporte_ventas_diarias AS
            SELECT
                CONVERT(date, DATEADD(DAY,
                    CONVERT(int, (o.createdAt - 21600000) / 86400000),
                    CONVERT(date, ''19700101''))) AS fecha,
                COUNT_BIG(*) AS cantidadPedidos,
                SUM(o.totalCents) AS totalCents
            FROM dbo.orders AS o
            WHERE o.status IN (N''REGISTRADO'', N''ENTREGADO'')
            GROUP BY CONVERT(date, DATEADD(DAY,
                CONVERT(int, (o.createdAt - 21600000) / 86400000),
                CONVERT(date, ''19700101'')))
        ');

    IF OBJECT_ID(N'dbo.v_reporte_ventas_vendedor', N'V') IS NULL
        EXEC(N'
            CREATE VIEW dbo.v_reporte_ventas_vendedor AS
            SELECT u.id AS sellerId, u.fullName AS vendedor,
                   COUNT_BIG(o.id) AS cantidadPedidos,
                   COALESCE(SUM(o.totalCents), CONVERT(BIGINT, 0)) AS totalCents
            FROM dbo.users AS u
            LEFT JOIN dbo.orders AS o ON o.sellerId = u.id
                AND o.status IN (N''REGISTRADO'', N''ENTREGADO'')
            GROUP BY u.id, u.fullName
        ');

    IF OBJECT_ID(N'dbo.v_productos_mas_vendidos', N'V') IS NULL
        EXEC(N'
            CREATE VIEW dbo.v_productos_mas_vendidos AS
            SELECT p.id AS productId, p.sku, p.name,
                   COALESCE(SUM(CONVERT(BIGINT, l.quantity)), CONVERT(BIGINT, 0)) AS unidadesVendidas,
                   COALESCE(SUM(l.subtotalCents), CONVERT(BIGINT, 0)) AS totalCents
            FROM dbo.products AS p
            LEFT JOIN dbo.order_lines AS l ON l.productId = p.id
                AND EXISTS (SELECT 1 FROM dbo.orders AS o
                            WHERE o.id = l.orderId AND o.status IN (N''REGISTRADO'', N''ENTREGADO''))
            GROUP BY p.id, p.sku, p.name
        ');

    COMMIT TRANSACTION;

    SELECT DB_NAME() AS baseDeDatos,
           N'ESTRUCTURA DE RUTAPEDIDOS CREADA CORRECTAMENTE' AS resultado;

    SELECT t.name AS tabla, SUM(CASE WHEN p.index_id IN (0, 1) THEN p.rows ELSE 0 END) AS registros
    FROM sys.tables AS t
    JOIN sys.partitions AS p ON p.object_id = t.object_id
    WHERE t.schema_id = SCHEMA_ID(N'dbo')
      AND t.name IN (N'users', N'customers', N'products', N'orders',
                     N'order_lines', N'stock_movements', N'audit')
    GROUP BY t.name
    ORDER BY t.name;
END TRY
BEGIN CATCH
    IF @@TRANCOUNT > 0 ROLLBACK TRANSACTION;
    THROW;
END CATCH;

/*
    PRÓXIMOS PASOS (NO INCLUIDOS EN ESTE SCRIPT):
    - Crear/actualizar el proyecto Java Maven en NetBeans.
    - Añadir Firebase Admin SDK y Microsoft JDBC Driver mediante Maven.
    - Verificar el token Firebase de cada peticion en Tomcat.
    - Validar roles en Java (no confiar en los datos enviados por el cliente).
    - Crear pedidos y actualizar stock en UNA transaccion SQL con bloqueos
      y comprobacion de existencias; anular solo una vez y devolver stock.
    - Migrar usuarios, clientes, productos y pedidos reales desde Firestore
      preservando los IDs; luego actualizar Android para consumir la API.
    - Guardar secretos en variables de entorno, nunca en el ZIP o Git.
*/
