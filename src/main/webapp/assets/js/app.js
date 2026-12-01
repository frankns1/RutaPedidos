import {initializeApp} from 'https://www.gstatic.com/firebasejs/11.10.0/firebase-app.js';
import {getAuth,onAuthStateChanged,signInWithEmailAndPassword,
        createUserWithEmailAndPassword,sendPasswordResetEmail,signOut}
  from 'https://www.gstatic.com/firebasejs/11.10.0/firebase-auth.js';

const base = window.RUTA_CONTEXT || '';
const $ = (selector, scope=document) => scope.querySelector(selector);
const view = $('#view');
const modalBack = $('#modalBackdrop');
const modal = $('#modal');
const state = {me:null,products:[],customers:[],orders:[],reports:null,users:[],audit:[],
  page:'dashboard',cart:new Map(),query:'',registering:false,pendingImage:null};
let auth;
const esc = text => String(text ?? '').replaceAll('&','&amp;').replaceAll('<','&lt;')
  .replaceAll('>','&gt;').replaceAll('"','&quot;').replaceAll("'",'&#39;');
const money = value => Number(value||0)/100;
const usd = value => new Intl.NumberFormat('es-SV',{style:'currency',currency:'USD'}).format(money(value));
const time = value => new Intl.DateTimeFormat('es-SV',{dateStyle:'medium',timeStyle:'short',
  timeZone:'America/El_Salvador'}).format(new Date(Number(value)||Date.now()));
const active = v => v === true || v === 1;
const icon = name => '<i data-lucide="' + name + '"></i>';
const badge = (text,color='green') => '<span class="pill pill-' + color + '">' + esc(text) + '</span>';
const image = product => {
  if(product.imageData && /^data:image\/(jpeg|png|webp);base64,/.test(product.imageData)) return product.imageData;
  if(String(product.imageUrl||'').startsWith('asset:')) {
    const sku=String(product.imageUrl).substring(6).toLowerCase().replaceAll('-','_');
    return base+'/assets/catalog/'+encodeURIComponent(sku)+'.jpg';
  }
  return String(product.imageUrl||'').startsWith('https://') ? product.imageUrl : '';
};
function icons(){if(window.lucide?.createIcons) window.lucide.createIcons();}
function toast(msg,type='info'){
  const box=document.createElement('div');box.className='toast '+type;box.textContent=msg;
  $('#toasts').append(box);setTimeout(()=>box.remove(),5500);
}
function humanError(error){
  const code=error?.code||'';
  if(code.includes('auth/invalid-email'))return 'El correo electrónico no es válido.';
  if(code.includes('auth/email-already-in-use'))return 'Ese correo ya tiene una cuenta.';
  if(code.includes('auth/invalid-credential')||code.includes('auth/wrong-password')||code.includes('auth/user-not-found'))
    return 'Correo, usuario o contraseña incorrectos.';
  if(code.includes('auth/weak-password'))return 'La contraseña debe tener al menos ocho caracteres.';
  if(code.includes('auth/too-many-requests'))return 'Demasiados intentos. Espera unos minutos.';
  if(code.includes('auth/network-request-failed'))return 'Revisa la conexión a Internet.';
  return error?.message||'No se completó la operación. Vuelve a intentar.';
}
async function api(path,method='GET',payload=null){
  const headers={'Accept':'application/json'};
  if(payload!==null)headers['Content-Type']='application/json';
  if(auth?.currentUser)headers.Authorization='Bearer '+await auth.currentUser.getIdToken();
  let response;
  try{response=await fetch(base+'/api'+path,{
      method,headers,body:payload===null?null:JSON.stringify(payload),cache:'no-store'});}
  catch{throw new Error('No hay conexión con RutaPedidos. Verifica Internet y el servidor Tomcat.');}
  let body={};
  try{body=await response.json();}catch{}
  if(!response.ok)throw new Error(body.error||'La operación no pudo completarse.');
  return body;
}
function hideAuth(){
  $('#authScreen').hidden=true;$('#workspace').hidden=false;
}
function showAuth(tab='login'){
  $('#authScreen').hidden=false;$('#workspace').hidden=true;
  document.querySelectorAll('.auth-tab').forEach(el=>el.classList.toggle('active',el.dataset.authtab===tab));
  $('#loginPanel').hidden=tab!=='login';$('#registerPanel').hidden=tab!=='register';$('#resetPanel').hidden=tab!=='reset';
  icons();
}
function person(){
  const p=state.me;
  if(!p)return;
  $('#sidebarName').textContent=p.fullName;
  $('#sidebarRole').textContent=p.role;
  const initials=p.fullName.trim().split(/\s+/).slice(0,2).map(s=>s[0]||'').join('').toUpperCase();
  $('#sidebarAvatar').textContent=initials;$('#topAvatar').textContent=initials;
  document.querySelectorAll('.manager-only').forEach(el=>el.hidden=!isManager());
}
const isManager=()=>['PROPIETARIO','ADMINISTRADOR'].includes(state.me?.role);
const isOwner=()=>state.me?.role==='PROPIETARIO';
async function boot(){
  const user=auth?.currentUser;
  if(!user)return showAuth();
  try{
    state.me=await api('/me');
    person();hideAuth();await refreshAll();navigate(state.page);
  }catch(error){
    if(error.message.includes('todavía no está registrada')){
      showAuth('register');
      $('#registerForm [name=email]').value=user.email||'';
      toast('Tu cuenta sí existe en Firebase. Completa el formulario para registrar tu perfil de ventas en SQL Server.','info');
    }else{
      toast(humanError(error),'error');showAuth('login');
    }
  }
}
async function refreshAll(){
  const [products,customers,orders,reports]=await Promise.all([
    api('/products'),api('/customers'),api('/orders'),api('/reports')]);
  state.products=products;state.customers=customers;state.orders=orders;state.reports=reports;
}
function pageTitle(label,desc,buttons=''){
  return '<div class="page-heading"><div><span class="eyebrow-page">RUTAPEDIDOS / '+esc(label.toUpperCase())+
    '</span><h2>'+esc(label)+'</h2><p>'+esc(desc)+'</p></div><div class="heading-actions">'+buttons+'</div></div>';
}
function empty(label,detail){
  return '<div class="empty-state">'+icon('package-open')+'<h3>'+esc(label)+'</h3><p>'+esc(detail)+'</p></div>';
}
function dataSearch(placeholder='Buscar por nombre, código o zona…'){
  return '<div class="search-box">'+icon('search')+'<input id="searchInput" type="search" value="'+
    esc(state.query)+'" placeholder="'+esc(placeholder)+'"></div>';
}
function stat(label,value,desc,symbol){
  return '<div class="stat-card"><div class="stat-top"><span>'+esc(label)+'</span><div class="stat-icon">'+icon(symbol)+
    '</div></div><div><div class="stat-value">'+value+'</div><div class="stat-desc">'+esc(desc)+'</div></div></div>';
}
function chart(){
  const items=(state.reports?.daily||[]).slice(0,11).reverse();
  const max=Math.max(1,...items.map(d=>Number(d.totalCents||0)));
  if(!items.length)return empty('Todavía no hay ventas','Los pedidos reales aparecerán aquí.');
  return '<div class="dash-chart">'+items.map(d=>{
    const h=Math.max(4,Math.round(170*Number(d.totalCents||0)/max));
    const label=String(d.fecha||'').substring(5,10);
    return '<div class="bar-group"><div class="bar" style="height:'+h+'px" title="'+usd(d.totalCents)+
      '"></div><span class="bar-label">'+esc(label)+'</span></div>';
  }).join('')+'</div>';
}
function dashboard(){
  const r=state.reports?.totals||{};
  let html=pageTitle('Resumen general','Todo lo importante de tu operación, en un solo lugar.',
    '<button class="btn btn-primary" data-page="neworder">'+icon('plus')+' Nuevo pedido</button>');
  html+='<div class="stat-grid">'+stat('Ventas de hoy',usd(r.hoyCents),'Pedidos del día','sun')+
    stat('Ventas del mes',usd(r.mesCents),'Acumulado mensual','calendar-days')+
    stat('Ventas acumuladas',usd(r.totalCents),'Sin incluir anulaciones','trending-up')+
    stat('Pedidos válidos',String(r.cantidadPedidos||0),'Registrados y entregados','receipt-text')+'</div>';
  html+='<div class="dashboard-grid"><section class="panel"><div class="panel-title">Evolución de ventas <span class="muted">Últimos días con actividad</span></div>'+chart()+'</section>';
  html+='<section class="panel"><div class="panel-title">Tu operación</div>'+
    '<div class="kpi-row"><span>Productos en catálogo</span><strong>'+state.products.length+'</strong></div>'+
    '<div class="kpi-row"><span>Clientes registrados</span><strong>'+state.customers.filter(c=>active(c.active)).length+'</strong></div>'+
    '<div class="kpi-row"><span>Productos con existencias bajas</span><strong>'+state.products.filter(p=>active(p.active)&&p.stock<10).length+'</strong></div>'+
    '<div class="kpi-row"><span>Pedidos registrados</span><strong>'+state.orders.filter(o=>o.status==='REGISTRADO').length+'</strong></div>'+
    '<button class="btn btn-ghost btn-full mt-3" data-page="reports">Ver todos los reportes '+icon('arrow-right')+'</button></section></div>';
  return html;
}
function productCard(p){
  const photo=image(p);
  const editable=isManager();
  return '<article class="product-card"><div class="product-photo">'+
    (photo?'<img loading="lazy" alt="'+esc(p.name)+'" src="'+esc(photo)+'" onerror="this.style.display=\'none\'">':
      '<span class="product-placeholder">'+icon('package')+'</span>')+
    '</div><div class="product-body"><h3>'+esc(p.name)+'</h3><div class="product-brand">'+esc(p.brand)+' · '+esc(p.category)+'</div>'+
    '<strong class="product-price">'+usd(p.priceCents)+'</strong>'+
    '<div class="product-bottom"><span class="stock-badge '+(p.stock<10?'stock-low':'')+'">Stock: '+
    esc(p.stock)+(active(p.active)?'':' · Inactivo')+'</span>'+
    (editable?'<button class="table-action" data-action="edit-product" data-id="'+p.id+'">Editar</button>':'')+'</div></div></article>';
}
function products(){
  let buttons=isManager()?'<button class="btn btn-primary" data-action="new-product">'+icon('plus')+' Agregar producto</button>':'';
  if(isOwner()&&state.products.length===0)buttons='<button class="btn btn-outline" data-action="import-catalog">'+icon('download')+' Importar 26 productos</button>'+buttons;
  const q=state.query.toLowerCase();
  const data=state.products.filter(p=>(p.name+' '+p.brand+' '+p.sku+' '+p.category).toLowerCase().includes(q));
  return pageTitle('Productos','Catálogo comercial, precios y fotografías.',buttons)+
    '<div class="toolbar">'+dataSearch('Buscar producto, marca o código…')+
    '<span class="muted">'+data.length+' productos</span></div>'+
    (data.length?'<div class="product-grid">'+data.map(productCard).join('')+'</div>':
    '<section class="panel">'+empty('No hay productos','Agrega productos o importa el catálogo de referencia.')+'</section>');
}
function customerCanEdit(c){return isManager()||c.ownerUid===state.me?.uid;}
function customers(){
  const q=state.query.toLowerCase();
  const data=state.customers.filter(c=>(c.name+' '+c.address+' '+c.municipality+' '+c.phone).toLowerCase().includes(q));
  let html=pageTitle('Clientes','Directorio comercial compartido. Cada vendedor modifica solo sus registros.',
    '<button class="btn btn-primary" data-action="new-customer">'+icon('plus')+' Agregar cliente</button>');
  html+='<div class="panel"><div class="toolbar">'+dataSearch('Buscar cliente, dirección o municipio…')+
    '<span class="muted">'+data.length+' resultados</span></div>';
  if(!data.length)return html+empty('No hay clientes','Agrega el primero desde el botón superior.')+'</div>';
  html+='<div class="table-wrap"><table class="data-table"><thead><tr><th>ESTABLECIMIENTO</th><th>UBICACIÓN</th><th>CONTACTO</th><th>VENDEDOR</th><th>ESTADO</th><th>ACCIONES</th></tr></thead><tbody>';
  html+=data.map(c=>'<tr><td class="main-cell">'+esc(c.name)+'</td><td>'+esc(c.municipality)+
    '<div class="minor">'+esc(c.address).substring(0,65)+'</div></td><td>'+esc(c.phone||'—')+
    '</td><td>'+esc(c.sellerName||'—')+'</td><td>'+badge(active(c.active)?'Activo':'Inactivo',active(c.active)?'green':'red')+
    '</td><td><div class="row-actions">'+(customerCanEdit(c)?
    '<button class="table-action" data-action="edit-customer" data-id="'+c.id+'">Editar</button>'+
    (active(c.active)?'<button class="table-action" data-action="archive-customer" data-id="'+c.id+'">Desactivar</button>':''):
    '<span class="minor">Solo lectura</span>')+'</div></td></tr>').join('');
  return html+'</tbody></table></div></div>';
}
function statusBadge(status){
  return badge(status,status==='ANULADO'?'red':status==='ENTREGADO'?'green':'amber');
}
function orders(){
  const q=state.query.toLowerCase();
  const data=state.orders.filter(o=>(String(o.id)+' '+o.customerName+' '+o.sellerName+' '+o.status).toLowerCase().includes(q));
  let html=pageTitle('Pedidos','Pedidos comerciales reales, ordenados por fecha.',
    '<button class="btn btn-primary" data-page="neworder">'+icon('plus')+' Nuevo pedido</button>');
  html+='<section class="panel"><div class="toolbar">'+dataSearch('Buscar número, cliente o vendedor…')+
    '<span class="muted">'+data.length+' pedidos</span></div>';
  if(!data.length)return html+empty('Sin pedidos registrados','Los pedidos nuevos aparecerán aquí.')+'</section>';
  html+='<div class="table-wrap"><table class="data-table"><thead><tr><th>REFERENCIA</th><th>CLIENTE</th><th>VENDEDOR</th><th>FECHA</th><th>IMPORTE</th><th>ESTADO</th><th></th></tr></thead><tbody>';
  html+=data.map(o=>'<tr><td class="main-cell">#'+esc(o.id)+'</td><td>'+esc(o.customerName)+
    '</td><td>'+esc(o.sellerName)+'</td><td>'+time(o.createdAt)+'</td><td><strong>'+usd(o.totalCents)+
    '</strong></td><td>'+statusBadge(o.status)+'</td><td><button class="table-action" data-action="details-order" data-id="'+o.id+'">Detalles</button></td></tr>').join('');
  return html+'</tbody></table></div></section>';
}
function orderProducts(){
  return state.products.filter(p=>active(p.active)).filter(p=>(p.name+' '+p.sku+' '+p.brand).toLowerCase().includes(state.query.toLowerCase())).map(p=>{
    const qty=Number(state.cart.get(Number(p.id))||0);
    const photo=image(p);
    return '<div class="order-item">'+(photo?'<img loading="lazy" src="'+esc(photo)+'" alt="'+esc(p.name)+'">':'<span>'+icon('package')+'</span>')+
      '<div><h4>'+esc(p.name)+'</h4><p>'+usd(p.priceCents)+' · '+p.stock+' disponibles</p></div>'+
      '<div class="qty-control"><button data-action="cart-minus" data-id="'+p.id+'" aria-label="Restar">−</button><strong>'+qty+'</strong>'+
      '<button data-action="cart-plus" data-id="'+p.id+'" '+(p.stock<=qty?'disabled':'')+' aria-label="Sumar">+</button></div></div>';
  }).join('');
}
function newOrder(){
  const items=Array.from(state.cart.entries()).map(([id,quantity])=>({product:state.products.find(p=>Number(p.id)===id),quantity})).filter(i=>i.product);
  const sum=items.reduce((s,i)=>s+Number(i.product.priceCents)*i.quantity,0);
  const clients=state.customers.filter(c=>active(c.active));
  let html=pageTitle('Nuevo pedido','El inventario se descuenta únicamente cuando guardas el pedido.');
  if(!clients.length)return html+'<section class="panel">'+empty('Primero registra un cliente','Necesitas un cliente activo para crear pedidos.')+
    '<button class="btn btn-primary" data-page="customers">Ir a clientes</button></section>';
  html+='<div class="order-layout"><section class="panel"><div class="panel-title">Selecciona productos <span class="muted">Máximo 12 diferentes</span></div>'+
    '<div class="toolbar">'+dataSearch('Buscar productos…')+'</div><div class="order-list" id="orderProducts">'+orderProducts()+'</div></section>'+
    '<section class="panel"><div class="panel-title">Resumen del pedido</div><form id="orderForm" class="form-stack">'+
    '<label>Cliente<select name="customerId" id="orderCustomer" required><option value="">Selecciona un cliente</option>'+
    clients.map(c=>'<option value="'+c.id+'" '+(state.selectedCustomer===Number(c.id)?'selected':'')+'>'+esc(c.name)+' · '+esc(c.municipality)+'</option>').join('')+'</select></label>'+
    '<div class="cart-summary">'+(items.length?items.map(i=>'<div class="cart-item"><span>'+esc(i.product.name)+' × '+i.quantity+'</span><strong>'+usd(i.product.priceCents*i.quantity)+'</strong></div>').join(''):
      '<div class="notice">Aún no has agregado productos.</div>')+'</div>'+
    '<div class="cart-total"><span>Total</span><strong>'+usd(sum)+'</strong></div>'+
    '<label>Observaciones<textarea name="note" maxlength="400" placeholder="Indicaciones de entrega (opcional)"></textarea></label>'+
    '<button class="btn btn-primary btn-full" type="submit" '+(!items.length?'disabled':'')+'>'+icon('check-check')+' Registrar pedido</button></form></section></div>';
  return html;
}
function inventory(){
  const q=state.query.toLowerCase();
  const data=state.products.filter(p=>(p.name+' '+p.sku+' '+p.brand).toLowerCase().includes(q));
  let html=pageTitle('Inventario','Existencias centralizadas y movimientos de stock.');
  html+='<section class="panel"><div class="toolbar">'+dataSearch('Buscar producto o código…')+'<span class="muted">'+data.length+' artículos</span></div>';
  if(!data.length)return html+empty('No hay inventario','Registra productos para empezar.')+'</section>';
  html+='<div class="table-wrap"><table class="data-table"><thead><tr><th>PRODUCTO</th><th>SKU</th><th>PRECIO</th><th>EXISTENCIAS</th><th>ESTADO</th><th></th></tr></thead><tbody>';
  html+=data.map(p=>'<tr><td class="main-cell">'+esc(p.name)+'</td><td>'+esc(p.sku)+'</td><td>'+usd(p.priceCents)+'</td><td><strong>'+p.stock+'</strong></td><td>'+badge(p.stock<=0?'Sin existencias':p.stock<10?'Bajo':'Disponible',p.stock<=0?'red':p.stock<10?'amber':'green')+'</td><td>'+(isManager()?'<button class="table-action" data-action="stock" data-id="'+p.id+'">Ajustar</button>':'—')+'</td></tr>').join('');
  return html+'</tbody></table></div></section>';
}
function reports(){
  const r=state.reports||{};const totals=r.totals||{};
  let html=pageTitle('Reportes','Cifras reales calculadas sobre pedidos registrados y entregados. Los anulados no cuentan.');
  html+='<div class="stat-grid">'+stat('Ventas hoy',usd(totals.hoyCents),'Fecha local de El Salvador','sun')+
    stat('Ventas del mes',usd(totals.mesCents),'Mes actual','calendar-days')+
    stat('Total registrado',usd(totals.totalCents),'Acumulado válido','bar-chart-3')+
    stat('Pedidos válidos',String(totals.cantidadPedidos||0),'Sin anulados','receipt-text')+'</div>';
  html+='<div class="dashboard-grid"><section class="panel"><div class="panel-title">Ventas por día</div>'+chart()+'</section>'+
    '<section class="panel"><div class="panel-title">Productos más vendidos</div>';
  if(!(r.topProducts||[]).length)html+=empty('Sin ventas','Se mostrarán las cantidades vendidas.');
  else html+=r.topProducts.map((p,i)=>'<div class="kpi-row"><span>'+(i+1)+'. '+esc(p.name)+'</span><strong>'+p.cantidad+' ud.</strong></div>').join('');
  html+='</section></div>';
  html+='<div class="panel mt-3"><div class="panel-title">Detalle diario</div><div class="table-wrap"><table class="data-table"><thead><tr><th>FECHA</th><th>PEDIDOS</th><th>VENTAS</th></tr></thead><tbody>'+
    (r.daily||[]).map(d=>'<tr><td>'+esc(d.fecha)+'</td><td>'+d.cantidadPedidos+'</td><td>'+usd(d.totalCents)+'</td></tr>').join('')+
    '</tbody></table></div></div>';
  return html;
}
function mapPage(){
  const list=state.customers.filter(c=>active(c.active));
  let html=pageTitle('Rutas y mapa','Ubica tus clientes y abre indicaciones en tu aplicación de mapas.');
  html+='<div class="notice">Las rutas usan la dirección o las coordenadas registradas de cada cliente. Para abrir Google Maps necesitas Internet.</div>';
  html+='<section class="panel"><div class="panel-title">Directorio geográfico <span class="muted">'+list.length+' clientes activos</span></div><div class="map-list">';
  if(!list.length)html+=empty('Sin ubicaciones','Registra clientes con dirección y municipio.');
  html+=list.map(c=>{
    const query=c.latitude!=null&&c.longitude!=null?String(c.latitude)+','+String(c.longitude):[c.address,c.municipality,'El Salvador'].filter(Boolean).join(', ');
    const url='https://www.google.com/maps/search/?api=1&query='+encodeURIComponent(query);
    const route='https://www.google.com/maps/dir/?api=1&destination='+encodeURIComponent(query);
    return '<div class="map-card">'+icon('map-pin')+'<div><strong>'+esc(c.name)+'</strong><p>'+esc(c.address)+' · '+esc(c.municipality)+'</p>'+
      '<a href="'+esc(url)+'" target="_blank" rel="noopener noreferrer">Ver mapa</a> · <a href="'+esc(route)+'" target="_blank" rel="noopener noreferrer">Cómo llegar</a></div></div>';
  }).join('');
  return html+'</div></section>';
}
function users(){
  let html=pageTitle('Usuarios y roles','Administración de personal, permisos y accesos.',
    '<button class="btn btn-primary" data-action="new-user">'+icon('user-plus')+' Nuevo vendedor</button>');
  html+='<section class="panel"><div class="notice">Los vendedores pueden registrarse y acceder inmediatamente. Las contraseñas se guardan únicamente en Firebase Authentication.</div>'+
    '<div class="table-wrap"><table class="data-table"><thead><tr><th>PERSONA</th><th>USUARIO</th><th>CORREO</th><th>ROL</th><th>ESTADO</th><th></th></tr></thead><tbody>';
  html+=state.users.map(u=>'<tr><td class="main-cell">'+esc(u.fullName)+'</td><td>'+esc(u.username)+'</td><td>'+esc(u.email)+
    '</td><td>'+badge(u.role,u.role==='PROPIETARIO'?'amber':'green')+'</td><td>'+badge(active(u.active)?'Activo':'Desactivado',active(u.active)?'green':'red')+
    '</td><td>'+(u.role==='PROPIETARIO'||(!isOwner()&&u.role==='ADMINISTRADOR')?'—':
    '<button class="table-action" data-action="edit-user" data-id="'+u.id+'">Administrar</button>')+'</td></tr>').join('');
  return html+'</tbody></table></div></section>';
}
function audit(){
  let html=pageTitle('Auditoría','Historial de cambios y actividad registrada.');
  html+='<section class="panel"><div class="table-wrap"><table class="data-table"><thead><tr><th>FECHA</th><th>RESPONSABLE</th><th>ACCIÓN</th><th>DETALLE</th></tr></thead><tbody>';
  html+=state.audit.map(a=>'<tr><td>'+time(a.createdAt)+'</td><td>'+esc(a.actor)+'</td><td>'+esc(a.action)+'</td><td>'+esc(a.detail)+'</td></tr>').join('');
  return html+'</tbody></table></div></section>';
}
function about(){
  return pageTitle('Acerca de RutaPedidos','Sistema de ventas para equipos comerciales de ruta.')+
    '<div class="dashboard-grid"><section class="panel"><div class="panel-title">Gestión centralizada</div><p class="muted">RutaPedidos web utiliza Firebase Authentication para iniciar sesión y Microsoft SQL Server para almacenar usuarios, clientes, productos, inventario, pedidos, reportes y auditoría.</p>'+
    '<div class="kpi-row"><span>Interfaz</span><strong>JSP · Java · Tomcat</strong></div><div class="kpi-row"><span>Autenticación</span><strong>Firebase</strong></div><div class="kpi-row"><span>Datos comerciales web</span><strong>Somee SQL Server</strong></div>'+
    '<div class="kpi-row"><span>Fotografías</span><strong>Catálogo + cargas propias</strong></div></section>'+
    '<section class="panel"><div class="panel-title">Información comercial</div><p class="muted">El catálogo de referencia se ofrece como una importación opcional. No se crean ventas ficticias ni clientes precargados. Los importes provienen exclusivamente de los pedidos efectivos.</p><div class="notice mt-3">Los cambios en SQL Server aparecen en otros navegadores web al actualizar. Para que la versión Android actual comparta los mismos datos, hay que actualizarla también para consumir esta API central.</div></section></div>';
}
const labels={dashboard:'Resumen',orders:'Pedidos',neworder:'Nuevo pedido',products:'Productos',customers:'Clientes',inventory:'Inventario',reports:'Reportes',map:'Rutas y mapa',users:'Usuarios',audit:'Auditoría',about:'Acerca de'};
function render(){
  let body='';
  switch(state.page){
    case 'dashboard':body=dashboard();break;
    case 'orders':body=orders();break;
    case 'neworder':body=newOrder();break;
    case 'customers':body=customers();break;
    case 'products':body=products();break;
    case 'inventory':body=inventory();break;
    case 'reports':body=reports();break;
    case 'map':body=mapPage();break;
    case 'users':body=users();break;
    case 'audit':body=audit();break;
    case 'about':body=about();break;
    default:body=dashboard();
  }
  view.innerHTML=body;icons();
}
async function navigate(page){
  if(!labels[page])return;
  if((page==='users'||page==='audit')&&!isManager())return toast('No tienes permiso para esa sección.','error');
  state.page=page;state.query='';
  document.querySelectorAll('[data-page]').forEach(el=>el.classList.toggle('active',el.dataset.page===page));
  $('#topbarPage').textContent=labels[page];
  $('#sidebar').classList.remove('open');$('#sidebarOverlay').classList.remove('show');
  if(page==='users'||page==='audit'){
    try{if(page==='users')state.users=await api('/users');else state.audit=await api('/audit');}
    catch(e){toast(humanError(e),'error');}
  }
  render();
}
function closeModal(){modalBack.hidden=true;modal.innerHTML='';}
function modalForm(title,content,callback){
  modal.innerHTML='<div class="modal-head"><div><span class="eyebrow">RUTAPEDIDOS</span><h2>'+esc(title)+'</h2></div><button type="button" class="icon-button modal-close" data-action="close-modal" aria-label="Cerrar">'+icon('x')+'</button></div>'+
    '<form id="dynamicForm"><div class="form-grid">'+content+'</div><div class="modal-actions"><button type="button" class="btn btn-ghost" data-action="close-modal">Cancelar</button><button type="submit" class="btn btn-primary">Guardar cambios</button></div></form>';
  modalBack.hidden=false;icons();
  $('#dynamicForm').addEventListener('submit',async event=>{
    event.preventDefault();const button=event.submitter;button.disabled=true;
    try{
      await callback(new FormData(event.currentTarget));closeModal();await refreshAll();
      if(state.page==='users')state.users=await api('/users');
      if(state.page==='audit')state.audit=await api('/audit');
      render();toast('Cambios guardados correctamente.','success');
    }
    catch(error){toast(humanError(error),'error');}
    finally{button.disabled=false;}
  });
}
function field(label,name,value='',type='text',options=''){
  return '<label>'+esc(label)+'<input type="'+type+'" name="'+name+'" value="'+esc(value)+'" '+options+'></label>';
}
function value(form,name){return String(form.get(name)||'').trim();}
function number(form,name){return Number(form.get(name));}
function decimalToCents(value){
  const normalized=String(value).trim();
  if(!/^\d{1,7}(\.\d{1,2})?$/.test(normalized))throw new Error('Ingresa un precio válido, con máximo dos decimales.');
  return Math.round(Number(normalized)*100);
}
function productForm(p){
  if(!isManager())return;
  const content=field('Código SKU','sku',p?.sku||'','text','required maxlength="80"')+
    field('Nombre del producto','name',p?.name||'','text','required maxlength="220"')+
    field('Marca','brand',p?.brand||'','text','maxlength="160"')+
    field('Categoría','category',p?.category||'','text','maxlength="160"')+
    field('Precio en dólares','price',p?money(p.priceCents).toFixed(2):'','text','required inputmode="decimal"')+
    field('Existencias','stock',p?.stock??0,'number','required min="0" max="1000000"')+
    field('URL de imagen HTTPS (opcional)','imageUrl',p?.imageUrl||'','url','maxlength="2000"')+
    '<label>Fotografía de producto<input name="imageFile" type="file" accept="image/jpeg,image/png,image/webp"></label>'+
    '<label class="switch-row full-span"><input type="checkbox" name="active" '+(!p||active(p.active)?'checked':'')+'> Producto activo</label>';
  modalForm(p?'Editar producto':'Agregar producto',content,async form=>{
    const imageFile=form.get('imageFile');let imageData=p?.imageData||'';
    if(imageFile instanceof File&&imageFile.size>0)imageData=await smallImage(imageFile);
    const payload={sku:value(form,'sku'),name:value(form,'name'),brand:value(form,'brand'),category:value(form,'category'),
      priceCents:decimalToCents(value(form,'price')),stock:number(form,'stock'),imageUrl:value(form,'imageUrl'),
      imageData,sourceUrl:p?.sourceUrl||'',active:form.has('active')};
    await api(p?'/products/'+p.id:'/products',p?'PUT':'POST',payload);
  });
}
async function smallImage(file){
  if(file.size>5_000_000)throw new Error('La fotografía debe pesar menos de 5 MB.');
  const data=await new Promise((resolve,reject)=>{
    const reader=new FileReader();reader.onload=()=>resolve(reader.result);reader.onerror=()=>reject(new Error('No se pudo leer la imagen.'));reader.readAsDataURL(file);
  });
  const photo=await new Promise((resolve,reject)=>{const el=new Image();el.onload=()=>resolve(el);el.onerror=()=>reject(new Error('Formato de imagen no válido.'));el.src=data;});
  const ratio=Math.min(1,640/Math.max(photo.naturalWidth,photo.naturalHeight));
  const canvas=document.createElement('canvas');canvas.width=Math.max(1,Math.floor(photo.naturalWidth*ratio));
  canvas.height=Math.max(1,Math.floor(photo.naturalHeight*ratio));canvas.getContext('2d').drawImage(photo,0,0,canvas.width,canvas.height);
  let out=canvas.toDataURL('image/jpeg',.72);
  if(out.length>110000)out=canvas.toDataURL('image/jpeg',.43);
  if(out.length>110000)throw new Error('La imagen pesa demasiado. Utiliza una fotografía más pequeña.');
  return out;
}
function customerForm(c){
  const content=field('Establecimiento o cliente','name',c?.name||'','text','required maxlength="180"')+
    field('Municipio','municipality',c?.municipality||'','text','required maxlength="120"')+
    '<div class="full-span">'+field('Dirección de entrega','address',c?.address||'','text','required maxlength="400"')+'</div>'+
    field('Teléfono','phone',c?.phone||'','tel','maxlength="40"')+
    field('Observaciones','notes',c?.notes||'','text','maxlength="1000"')+
    field('Latitud (opcional)','latitude',c?.latitude??'','text','inputmode="decimal"')+
    field('Longitud (opcional)','longitude',c?.longitude??'','text','inputmode="decimal"');
  modalForm(c?'Editar cliente':'Agregar cliente',content,async form=>{
    const payload={name:value(form,'name'),municipality:value(form,'municipality'),address:value(form,'address'),
      phone:value(form,'phone'),notes:value(form,'notes'),latitude:value(form,'latitude'),longitude:value(form,'longitude')};
    await api(c?'/customers/'+c.id:'/customers',c?'PUT':'POST',payload);
  });
}
function userForm(u){
  if(u){
    const options=isOwner()?['VENDEDOR','ADMINISTRADOR']:['VENDEDOR'];
    const content='<label>Rol<select name="role">'+options.map(role=>'<option value="'+role+'" '+(role===u.role?'selected':'')+'>'+role+'</option>').join('')+'</select></label>'+
      '<label class="switch-row"><input type="checkbox" name="active" '+(active(u.active)?'checked':'')+'> Acceso habilitado</label>';
    modalForm('Permisos de '+u.fullName,content,async f=>api('/users/'+u.id,'PUT',{role:value(f,'role'),active:f.has('active')}));
  }else{
    const content=field('Nombre completo','fullName','','text','required maxlength="160"')+
      field('Nombre de usuario','username','','text','required minlength="3" maxlength="80" pattern="[a-zA-Z0-9._-]{3,80}"')+
      field('Correo electrónico','email','','email','required maxlength="320"')+
      field('Contraseña inicial (mínimo 8)','password','','password','required minlength="8" maxlength="128"')+
      '<label>Rol<select name="role"><option value="VENDEDOR">Vendedor</option>'+
      (isOwner()?'<option value="ADMINISTRADOR">Administrador</option>':'')+'</select></label>';
    modalForm('Crear usuario de ventas',content,async f=>{
      await api('/users','POST',{fullName:value(f,'fullName'),username:value(f,'username'),email:value(f,'email'),password:value(f,'password'),role:value(f,'role')});
      toast('El usuario ya puede iniciar sesión. Comparte la contraseña de forma privada y solicita que la cambie.','info');
    });
  }
}
function stockForm(p){
  const content='<div class="full-span notice">Existencias actuales: '+p.stock+'. Usa cantidades negativas para descontar y positivas para sumar.</div>'+
    field('Ajuste de unidades (+/−)','delta','','number','required step="1" min="-1000000" max="1000000"');
  modalForm('Ajustar '+p.name,content,async f=>api('/products/'+p.id+'/stock','POST',{delta:number(f,'delta')}));
}
async function orderDetails(id){
  try{
    const data=await api('/orders/'+id);
    const o=data.order,lines=data.lines||[];
    modal.innerHTML='<div class="modal-head"><div><span class="eyebrow">PEDIDO #'+o.id+'</span><h2>'+esc(o.customerName)+'</h2><p class="muted">'+time(o.createdAt)+' · '+esc(o.sellerName)+'</p></div>'+
      '<button type="button" class="icon-button modal-close" data-action="close-modal">'+icon('x')+'</button></div>'+
      '<div class="notice">Estado: <strong>'+esc(o.status)+'</strong></div><div class="table-wrap"><table class="data-table"><thead><tr><th>PRODUCTO</th><th>CANTIDAD</th><th>PRECIO</th><th>SUBTOTAL</th></tr></thead><tbody>'+
      lines.map(l=>'<tr><td>'+esc(l.productNameSnapshot)+'</td><td>'+l.quantity+'</td><td>'+usd(l.priceCents)+'</td><td>'+usd(l.subtotalCents)+'</td></tr>').join('')+
      '</tbody></table></div><div class="cart-total"><span>Total</span><strong>'+usd(o.totalCents)+'</strong></div>'+
      (o.note?'<p class="muted">Observaciones: '+esc(o.note)+'</p>':'')+
      '<div class="modal-actions"><button type="button" class="btn btn-ghost" data-action="close-modal">Cerrar</button>'+
      (o.status==='REGISTRADO'?'<button type="button" class="btn btn-danger" data-action="order-cancel" data-id="'+o.id+'">Anular pedido</button>'+
      '<button type="button" class="btn btn-primary" data-action="order-deliver" data-id="'+o.id+'">Marcar entregado</button>':'')+'</div>';
    modalBack.hidden=false;icons();
  }catch(e){toast(humanError(e),'error');}
}
async function mutate(callback){
  try{await callback();await refreshAll();render();toast('Operación completada correctamente.','success');}
  catch(e){toast(humanError(e),'error');}
}
document.addEventListener('click',async event=>{
  const tab=event.target.closest('[data-authtab]');if(tab){showAuth(tab.dataset.authtab);return;}
  const nav=event.target.closest('[data-page]');if(nav){navigate(nav.dataset.page);return;}
  const button=event.target.closest('[data-action]');if(!button)return;
  const action=button.dataset.action,id=Number(button.dataset.id);
  if(action==='close-modal'){closeModal();return;}
  if(action==='new-product'){productForm();return;}
  if(action==='edit-product'){productForm(state.products.find(p=>Number(p.id)===id));return;}
  if(action==='new-customer'){customerForm();return;}
  if(action==='edit-customer'){customerForm(state.customers.find(c=>Number(c.id)===id));return;}
  if(action==='new-user'){userForm();return;}
  if(action==='edit-user'){userForm(state.users.find(u=>Number(u.id)===id));return;}
  if(action==='stock'){stockForm(state.products.find(p=>Number(p.id)===id));return;}
  if(action==='details-order'){orderDetails(id);return;}
  if(action==='archive-customer'){
    if(confirm('¿Desactivar este cliente? No se borrarán sus pedidos.'))await mutate(()=>api('/customers/'+id,'DELETE'));
    return;
  }
  if(action==='import-catalog'){
    if(confirm('¿Importar los 26 productos del catálogo de referencia? No se crearán ventas ni clientes.'))
      await mutate(async()=>{const result=await api('/catalog/import-initial','POST',{});toast('Se importaron '+result.inserted+' productos.','success');});
    return;
  }
  if(action==='order-cancel'||action==='order-deliver'){
    const status=action==='order-cancel'?'ANULADO':'ENTREGADO';
    if(confirm(status==='ANULADO'?'¿Anular este pedido y devolver las existencias al inventario?':'¿Marcar este pedido como entregado?')){
      closeModal();await mutate(()=>api('/orders/'+id+'/status','POST',{status}));
    }return;
  }
  if(action==='cart-plus'||action==='cart-minus'){
    const product=state.products.find(p=>Number(p.id)===id);
    if(!product)return;
    const old=Number(state.cart.get(id)||0);
    const next=action==='cart-plus'?old+1:old-1;
    if(next<0||next>product.stock||next>10000)return;
    if(next===0)state.cart.delete(id);else if(!state.cart.has(id)&&state.cart.size>=12)toast('Máximo 12 productos por pedido.','error');else state.cart.set(id,next);
    const selected=$('#orderCustomer')?.value||'';state.selectedCustomer=Number(selected)||0;
    render();return;
  }
});
document.addEventListener('input',event=>{
  if(event.target.id==='searchInput'){
    const position=event.target.selectionStart;
    state.query=event.target.value;render();
    const input=$('#searchInput');if(input){input.focus();input.setSelectionRange(position,position);}
  }
});
document.addEventListener('change',event=>{
  if(event.target.id==='orderCustomer')state.selectedCustomer=Number(event.target.value);
});
document.addEventListener('submit',async event=>{
  if(event.target.id!=='orderForm')return;
  event.preventDefault();
  const form=new FormData(event.target);
  const customerId=Number(form.get('customerId'));
  if(!customerId)return toast('Selecciona un cliente.','error');
  if(!state.cart.size)return toast('Agrega al menos un producto.','error');
  const items=Array.from(state.cart.entries()).map(([productId,quantity])=>({productId,quantity}));
  const button=event.submitter;button.disabled=true;
  try{
    const result=await api('/orders','POST',{customerId,note:value(form,'note'),items});
    state.cart.clear();state.selectedCustomer=0;await refreshAll();navigate('orders');
    toast('Pedido #'+result.id+' registrado por '+usd(result.totalCents)+'.','success');
  }catch(e){toast(humanError(e),'error');}
  finally{button.disabled=false;}
});
$('#forgotBtn').addEventListener('click',()=>showAuth('reset'));
$('#resetBack').addEventListener('click',()=>showAuth('login'));
$('#logoutBtn').addEventListener('click',async()=>{
  try{await signOut(auth);state.me=null;state.cart.clear();showAuth('login');}
  catch(e){toast(humanError(e),'error');}
});
$('#sidebarToggle').addEventListener('click',()=>{
  $('#sidebar').classList.toggle('open');$('#sidebarOverlay').classList.toggle('show');
});
$('#sidebarOverlay').addEventListener('click',()=>{
  $('#sidebar').classList.remove('open');$('#sidebarOverlay').classList.remove('show');
});
modalBack.addEventListener('click',event=>{if(event.target===modalBack)closeModal();});
document.addEventListener('keydown',event=>{if(event.key==='Escape')closeModal();});
$('#loginForm').addEventListener('submit',async event=>{
  event.preventDefault();const form=new FormData(event.target),identity=value(form,'identity'),password=value(form,'password');
  const button=event.submitter;button.disabled=true;
  try{
    let email=identity;
    if(!identity.includes('@')){
      const found=await api('/public/resolve-username','POST',{username:identity});email=found.email;
    }
    await signInWithEmailAndPassword(auth,email,password);
  }catch(e){toast(humanError(e),'error');}
  finally{button.disabled=false;}
});
$('#registerForm').addEventListener('submit',async event=>{
  event.preventDefault();const form=new FormData(event.target),email=value(form,'email'),password=value(form,'password');
  const button=event.submitter;button.disabled=true;state.registering=true;
  try{
    const health=await api('/health');
    if(!health.databaseConfigured)throw new Error('Primero configura la contraseña de SQL Server en Tomcat. Tu cuenta Firebase todavía no se creará.');
    if(password.length<8)throw new Error('La contraseña debe tener al menos ocho caracteres.');
    if(!auth.currentUser||auth.currentUser.email?.toLowerCase()!==email.toLowerCase()){
      try{await createUserWithEmailAndPassword(auth,email,password);}
      catch(error){
        if(error.code==='auth/email-already-in-use')await signInWithEmailAndPassword(auth,email,password);
        else throw error;
      }
    }
    await api('/auth/register','POST',{fullName:value(form,'fullName'),username:value(form,'username'),email});
    state.registering=false;await boot();event.target.reset();toast('¡Bienvenido! Ya puedes utilizar RutaPedidos.','success');
  }catch(e){toast(humanError(e),'error');state.registering=false;}
  finally{button.disabled=false;}
});
$('#resetForm').addEventListener('submit',async event=>{
  event.preventDefault();const form=new FormData(event.target),button=event.submitter;button.disabled=true;
  try{await sendPasswordResetEmail(auth,value(form,'email'));toast('Si existe la cuenta, recibirás un enlace para restablecer la contraseña. Revisa tu correo y spam.','success');showAuth('login');}
  catch(e){toast(humanError(e),'error');}
  finally{button.disabled=false;}
});
async function start(){
  try{
    const settings=await api('/public/config');auth=getAuth(initializeApp(settings));
    onAuthStateChanged(auth,async user=>{
      if(!user){state.me=null;showAuth('login');return;}
      if(!state.registering)await boot();
    });
    showAuth('login');
  }catch(e){showAuth('login');toast('No se pudo iniciar Firebase. '+humanError(e),'error');}
}
start();
