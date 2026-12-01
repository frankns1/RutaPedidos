<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!DOCTYPE html>
<html lang="es">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover"/>
    <meta name="theme-color" content="#102c3c"/>
    <title>RutaPedidos — Ventas en ruta</title>
    <meta name="description" content="Gestión de pedidos, clientes, inventario y vendedores para equipos comerciales."/>
    <link rel="preconnect" href="https://fonts.googleapis.com"/>
    <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin/>
    <link href="https://fonts.googleapis.com/css2?family=DM+Sans:wght@400;500;600;700&family=Manrope:wght@400;500;600;700;800&display=swap" rel="stylesheet"/>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/assets/css/styles.css"/>
    <script>window.RUTA_CONTEXT = "<%= request.getContextPath() %>";</script>
</head>
<body>
<div id="authScreen" class="auth-screen">
    <div class="auth-decor auth-decor-one"></div>
    <div class="auth-decor auth-decor-two"></div>
    <div class="auth-intro">
        <div class="brand brand-light"><div class="brand-mark"><i data-lucide="route"></i></div><span>RutaPedidos<span class="brand-dot">.</span></span></div>
        <div class="auth-copy">
            <span class="eyebrow eyebrow-light">TU NEGOCIO EN MOVIMIENTO</span>
            <h1>Tu ruta.<br/><em>Tu negocio.</em><br/>Todo bajo control.</h1>
            <p>Pedidos, productos y clientes sincronizados para que tu equipo pueda enfocarse en vender.</p>
            <div class="auth-feature"><i data-lucide="check-circle-2"></i> Acceso web, adaptable para equipos móviles</div>
            <div class="auth-feature"><i data-lucide="check-circle-2"></i> Inventario y reportes actualizados</div>
            <div class="auth-feature"><i data-lucide="check-circle-2"></i> Acceso protegido con Firebase</div>
        </div>
        <p class="auth-foot">RutaPedidos · Sonsonate, El Salvador</p>
    </div>
    <div class="auth-panel">
        <div class="auth-card">
            <div class="auth-mobile-brand"><div class="brand-mark"><i data-lucide="route"></i></div>RutaPedidos.</div>
            <div class="auth-tabs">
                <button type="button" class="auth-tab active" data-authtab="login">Iniciar sesión</button>
                <button type="button" class="auth-tab" data-authtab="register">Crear cuenta</button>
            </div>
            <div id="loginPanel">
                <span class="eyebrow">BIENVENIDO DE NUEVO</span>
                <h2>Qué gusto verte.</h2>
                <p class="muted">Ingresa a tu espacio de trabajo.</p>
                <form id="loginForm" class="form-stack">
                    <label>Correo electrónico o usuario<input type="text" name="identity" autocomplete="username" placeholder="tu@correo.com" required/></label>
                    <label>Contraseña<input type="password" name="password" autocomplete="current-password" placeholder="Tu contraseña" required/></label>
                    <button type="submit" class="btn btn-primary btn-full">Entrar a RutaPedidos <i data-lucide="arrow-right"></i></button>
                </form>
                <button type="button" class="text-link" id="forgotBtn">¿Olvidaste tu contraseña?</button>
            </div>
            <div id="registerPanel" hidden>
                <span class="eyebrow">REGISTRO DE VENDEDORES</span>
                <h2>Comienza tu ruta.</h2>
                <p class="muted">Tu cuenta estará activa al terminar el registro.</p>
                <form id="registerForm" class="form-stack">
                    <label>Nombre completo<input name="fullName" minlength="3" maxlength="160" autocomplete="name" placeholder="Juan Pérez" required/></label>
                    <label>Nombre de usuario<input name="username" minlength="3" maxlength="80" placeholder="juan.perez" pattern="[a-zA-Z0-9._-]{3,80}" required/></label>
                    <label>Correo electrónico<input type="email" name="email" maxlength="320" autocomplete="email" placeholder="juan@correo.com" required/></label>
                    <label>Contraseña (mínimo 8 caracteres)<input type="password" name="password" minlength="8" autocomplete="new-password" required/></label>
                    <button type="submit" class="btn btn-primary btn-full">Crear mi cuenta <i data-lucide="arrow-right"></i></button>
                </form>
            </div>
            <div id="resetPanel" hidden>
                <button type="button" class="back-link" id="resetBack"><i data-lucide="arrow-left"></i> Volver</button>
                <span class="eyebrow">RECUPERACIÓN SEGURA</span>
                <h2>Recupera tu acceso.</h2>
                <p class="muted">Necesitas Internet. Firebase enviará a tu correo un enlace para elegir una nueva contraseña.</p>
                <form id="resetForm" class="form-stack">
                    <label>Correo electrónico<input type="email" name="email" placeholder="tu@correo.com" autocomplete="email" required/></label>
                    <button type="submit" class="btn btn-primary btn-full">Enviar enlace de recuperación</button>
                </form>
            </div>
            <p class="auth-help">Tus credenciales se protegen con Firebase Authentication.</p>
        </div>
    </div>
</div>

<div id="workspace" class="workspace" hidden>
    <div class="sidebar-overlay" id="sidebarOverlay"></div>
    <aside class="sidebar" id="sidebar">
        <div class="brand sidebar-brand"><div class="brand-mark"><i data-lucide="route"></i></div><span>RutaPedidos<span class="brand-dot">.</span></span></div>
        <div class="sidebar-section-label">ESPACIO DE TRABAJO</div>
        <nav class="nav-list" id="navList">
            <button data-page="dashboard" class="nav-item active"><i data-lucide="layout-dashboard"></i> Resumen</button>
            <button data-page="orders" class="nav-item"><i data-lucide="clipboard-list"></i> Pedidos</button>
            <button data-page="neworder" class="nav-item"><i data-lucide="shopping-basket"></i> Nuevo pedido</button>
            <button data-page="customers" class="nav-item"><i data-lucide="users-round"></i> Clientes</button>
            <button data-page="products" class="nav-item"><i data-lucide="package"></i> Productos</button>
            <button data-page="inventory" class="nav-item"><i data-lucide="warehouse"></i> Inventario</button>
            <button data-page="reports" class="nav-item"><i data-lucide="chart-no-axes-combined"></i> Reportes</button>
            <button data-page="map" class="nav-item"><i data-lucide="map-pin"></i> Rutas y mapa</button>
        </nav>
        <div class="sidebar-section-label sidebar-admin-label">ADMINISTRACIÓN</div>
        <nav class="nav-list">
            <button data-page="users" class="nav-item manager-only"><i data-lucide="user-cog"></i> Usuarios y roles</button>
            <button data-page="audit" class="nav-item manager-only"><i data-lucide="shield-check"></i> Auditoría</button>
            <button data-page="about" class="nav-item"><i data-lucide="info"></i> Acerca de</button>
        </nav>
        <div class="sidebar-bottom">
            <div class="sync-status"><span class="status-dot"></span> Datos centralizados · SQL Server</div>
            <div class="sidebar-profile">
                <div class="avatar" id="sidebarAvatar">RP</div>
                <div class="profile-text"><strong id="sidebarName">Usuario</strong><span id="sidebarRole">VENDEDOR</span></div>
                <button class="icon-button" id="logoutBtn" title="Cerrar sesión"><i data-lucide="log-out"></i></button>
            </div>
        </div>
    </aside>
    <div class="main-column">
        <header class="topbar">
            <button id="sidebarToggle" class="icon-button sidebar-toggle" aria-label="Abrir menú"><i data-lucide="menu"></i></button>
            <div class="topbar-breadcrumb"><span>RutaPedidos</span><i data-lucide="chevron-right"></i><strong id="topbarPage">Resumen</strong></div>
            <div class="topbar-actions"><span class="topbar-connected"><span class="status-dot"></span> Conectado</span><div class="avatar avatar-small" id="topAvatar">RP</div></div>
        </header>
        <main id="view" class="content" tabindex="-1">
            <div class="empty-state"><span class="spinner"></span><p>Cargando información…</p></div>
        </main>
        <footer class="footer">RutaPedidos · Ventas inteligentes en ruta <span>© 2026 · José Miguel Roman Cruz</span></footer>
    </div>
</div>
<div id="modalBackdrop" class="modal-backdrop" hidden><section class="modal" id="modal"></section></div>
<div class="toast-stack" id="toasts" role="status" aria-live="polite"></div>
<script src="https://unpkg.com/lucide@0.468.0/dist/umd/lucide.min.js" defer></script>
<script type="module" src="<%= request.getContextPath() %>/assets/js/app.js"></script>
</body>
</html>
