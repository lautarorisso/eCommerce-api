// Mostrador: a small storefront that walks through the eCommerce API.
// No framework: the page is static and every interaction is a fetch to the same origin.

const PAGE_SIZE = 10;
const STATUS_TEXT = {
  PENDING: 'Esperando el pago',
  PAID: 'Pagado',
  SHIPPED: 'Despachado',
  DELIVERED: 'Entregado',
  CANCELLED: 'Cancelado',
};
const PAYMENT_TEXT = {
  approved: 'Pago aprobado',
  rejected: 'Pago rechazado',
  in_process: 'Pago en revisión',
  pending: 'Pago pendiente',
  cancelled: 'Pago cancelado',
  refunded: 'Pago devuelto',
};

const state = {
  session: null, // { token, userId, email, role, cartId }
  cart: null,
  categories: [],
  page: 0,
  totalPages: 0,
  view: 'catalog',
  filters: { search: '', categoryId: null, minPrice: '', maxPrice: '', inStock: false, sort: '' },
  log: [],
};

const $ = (selector, root = document) => root.querySelector(selector);
const money = new Intl.NumberFormat('es-AR', { style: 'currency', currency: 'ARS', minimumFractionDigits: 0, maximumFractionDigits: 2 });
const formatMoney = (value) => money.format(Number(value ?? 0));
const escapeHtml = (value) =>
  String(value ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);

// Session -----------------------------------------------------------------

const storage = {
  read() {
    try {
      return JSON.parse(sessionStorage.getItem('mostrador.session') || 'null');
    } catch {
      return null;
    }
  },
  write(value) {
    try {
      if (value) sessionStorage.setItem('mostrador.session', JSON.stringify(value));
      else sessionStorage.removeItem('mostrador.session');
    } catch {
      /* storage unavailable: the session lives only in memory */
    }
  },
};

class ApiError extends Error {
  constructor(status, detail) {
    super(detail);
    this.status = status;
  }
}

// API ---------------------------------------------------------------------

async function api(method, path, { query, body, auth = true, retry = true } = {}) {
  const url = new URL(path, location.origin);
  for (const [key, value] of Object.entries(query ?? {})) {
    if (value !== undefined && value !== null && value !== '') url.searchParams.set(key, value);
  }
  const headers = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (auth && state.session) headers.Authorization = `Bearer ${state.session.token}`;

  const started = performance.now();
  let response;
  try {
    response = await fetch(url, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  } catch {
    logRequest(method, url.pathname + url.search, 0, performance.now() - started);
    throw new ApiError(0, 'No se pudo conectar con la API. Revisá que el servidor esté levantado.');
  }
  logRequest(method, url.pathname + url.search, response.status, performance.now() - started);

  const text = await response.text();
  const data = text ? safeJson(text) : null;
  if (response.ok) return data;

  // The demo accounts survive the 6-hour reset, but a token can expire: log in again once.
  if (response.status === 401 && auth && state.session && retry) {
    await demoLogin(state.session.role === 'ADMIN' ? 'ADMIN' : 'CUSTOMER', { quiet: true });
    return api(method, path, { query, body, auth, retry: false });
  }
  throw new ApiError(response.status, data?.detail || `La API respondió ${response.status}.`);
}

function safeJson(text) {
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

function logRequest(method, path, status, ms) {
  state.log.unshift({ method, path, status, ms: Math.round(ms) });
  state.log.length = Math.min(state.log.length, 25);
  const tone = (code) => (code >= 200 && code < 300 ? 'code-ok' : code >= 400 && code < 500 ? 'code-warn' : 'code-err');
  const last = state.log[0];
  $('#log-last').textContent = `${last.method} ${last.path}  ${last.status || 'sin respuesta'}  ${last.ms} ms`;
  $('#log-list').innerHTML = state.log
    .map(
      (entry) => `<li><span>${entry.method}</span><span class="${tone(entry.status)}">${entry.status || '---'}</span>` +
        `<span>${escapeHtml(entry.path)}</span><span class="ms">${entry.ms} ms</span></li>`,
    )
    .join('');
}

// Notices -------------------------------------------------------------------

let noticeTimer;
function notify(message, tone = 'info', sticky = false) {
  const box = $('#notice');
  box.textContent = message;
  box.dataset.tone = tone;
  box.hidden = false;
  clearTimeout(noticeTimer);
  if (!sticky) noticeTimer = setTimeout(() => (box.hidden = true), 6000);
}

function fail(error) {
  notify(error instanceof ApiError ? error.message : 'Algo salió mal. Probá de nuevo.', 'error');
}

// Login ---------------------------------------------------------------------

async function demoLogin(role, { quiet = false } = {}) {
  const auth = await api('POST', '/api/auth/demo-login', { body: { role }, auth: false });
  const session = { token: auth.token, userId: auth.userId, email: auth.email, role: auth.role, cartId: null };
  state.session = session;
  const cart = await api('GET', `/api/carts/user/${session.userId}`);
  session.cartId = cart.id;
  state.cart = cart;
  storage.write(session);
  renderSession();
  renderCart();
  if (!quiet) {
    notify(role === 'ADMIN'
      ? 'Entraste como administrador de prueba. El panel de administración ya está disponible.'
      : 'Entraste como cliente de prueba.', 'ok');
  }
}

async function ensureCustomer() {
  if (!state.session) await demoLogin('CUSTOMER', { quiet: true });
}

function renderSession() {
  const role = state.session?.role;
  document.querySelectorAll('.seg[data-role]').forEach((button) => {
    const active = (button.dataset.role === 'ADMIN' && role === 'ADMIN') || (button.dataset.role === 'CUSTOMER' && role === 'USER');
    button.setAttribute('aria-pressed', String(active));
  });
  const adminTab = $('.view-tab[data-view="admin"]');
  adminTab.hidden = role !== 'ADMIN';
  $('.view-tab[data-view="orders"]').textContent = role === 'ADMIN' ? 'Todos los pedidos' : 'Mis pedidos';
  if (role !== 'ADMIN' && state.view === 'admin') showView('catalog');
}

// Catalog -------------------------------------------------------------------

async function loadCategories() {
  try {
    state.categories = await api('GET', '/api/categories', { auth: false });
  } catch {
    state.categories = [];
  }
  const items = [{ id: null, name: 'Todas' }, ...state.categories];
  $('#categories').innerHTML = items
    .map((c) => `<li><button type="button" data-category="${c.id ?? ''}" aria-pressed="${state.filters.categoryId === c.id}">${escapeHtml(c.name)}</button></li>`)
    .join('');
  $('#new-product-category').innerHTML = state.categories
    .map((c) => `<option value="${c.id}">${escapeHtml(c.name)}</option>`)
    .join('');
}

async function loadProducts() {
  const f = state.filters;
  try {
    const page = await api('GET', '/api/products', {
      auth: false,
      query: {
        search: f.search,
        categoryId: f.categoryId,
        minPrice: f.minPrice,
        maxPrice: f.maxPrice,
        inStock: f.inStock ? 'true' : '',
        sort: f.sort,
        page: state.page,
        size: PAGE_SIZE,
      },
    });
    state.totalPages = page.totalPages;
    renderProducts(page);
  } catch (error) {
    $('#products').innerHTML = `<li class="empty">${escapeHtml(error.message)}</li>`;
  }
}

function renderProducts(page) {
  const list = $('#products');
  const total = page.totalElements;
  $('#result-count').textContent = total === 1 ? '1 producto' : `${total} productos`;
  if (!page.content.length) {
    list.innerHTML = '<li class="empty">Ningún producto coincide con estos filtros. Probá con otra búsqueda o limpiá el rango de precio.</li>';
  } else {
    // Keep the existing rows so the ledger bars animate from their old values.
    const previous = new Map([...list.querySelectorAll('.product')].map((row) => [row.dataset.id, row]));
    list.innerHTML = '';
    for (const product of page.content) {
      const row = previous.get(String(product.id)) ?? createProductRow(product);
      updateProductRow(row, product);
      list.append(row);
    }
  }
  $('#page-info').textContent = page.totalPages ? `Página ${page.number + 1} de ${page.totalPages}` : '';
  $('#prev').disabled = page.first ?? page.number === 0;
  $('#next').disabled = page.last ?? page.number + 1 >= page.totalPages;
}

function createProductRow(product) {
  const row = document.createElement('li');
  row.className = 'product';
  row.dataset.id = product.id;
  row.innerHTML = `
    <div class="info">
      <img class="thumb" alt="" loading="lazy" />
      <div><h3><a></a></h3><p></p></div>
    </div>
    <div class="price"></div>
    <div class="ledger">
      <div class="ledger-bar" aria-hidden="true"><i class="avail"></i><i class="resv"></i><i class="sold"></i></div>
      <span class="ledger-text"></span>
    </div>
    <form class="buy">
      <label><span class="sr-only">Cantidad</span><input type="number" name="quantity" min="1" value="1" /></label>
      <button type="submit" class="secondary">Agregar</button>
    </form>`;
  return row;
}

function updateProductRow(row, product) {
  const available = product.stock ?? 0;
  const reserved = product.reservedStock ?? 0;
  const sold = product.soldStock ?? 0;
  const link = $('h3 a', row);
  link.textContent = product.name;
  link.href = `#producto/${product.id}`;
  const thumb = $('img', row);
  thumb.hidden = !product.imageUrl;
  if (product.imageUrl) thumb.src = product.imageUrl;
  $('p', row).textContent = [product.categoryName, product.description].filter(Boolean).join('. ');
  $('.price', row).textContent = formatMoney(product.unitPrice);
  const [a, r, s] = row.querySelectorAll('.ledger-bar i');
  // flex-grow animates; a 0.0001 floor keeps the transition smooth from zero.
  a.style.flexGrow = Math.max(available, 0.0001);
  r.style.flexGrow = Math.max(reserved, 0.0001);
  s.style.flexGrow = Math.max(sold, 0.0001);
  $('.ledger-text', row).innerHTML =
    `<span><strong>${available}</strong> disponibles</span><span>${reserved} reservadas, ${sold} vendidas</span>`;
  const input = $('input', row);
  input.max = Math.max(available, 1);
  $('button', row).disabled = available === 0;
  $('button', row).textContent = available === 0 ? 'Sin stock' : 'Agregar';
  row.dataset.name = product.name;
}

// Cart ----------------------------------------------------------------------

async function addToCart(productId, quantity, name) {
  try {
    await ensureCustomer();
    if (state.session.role === 'ADMIN') {
      notify('El carrito es del cliente. Entrá como cliente para comprar.', 'warn');
      return;
    }
    state.cart = await api('POST', `/api/carts/${state.session.cartId}/items`, { query: { productId, quantity } });
    renderCart();
    notify(`Agregaste ${quantity} × ${name} al carrito.`, 'ok');
  } catch (error) {
    fail(error);
  }
}

async function changeQuantity(productId, quantity) {
  try {
    state.cart = quantity <= 0
      ? await api('DELETE', `/api/carts/${state.session.cartId}/items/${productId}`)
      : await api('PATCH', `/api/carts/${state.session.cartId}/items/${productId}`, { query: { quantity } });
    renderCart();
  } catch (error) {
    fail(error);
  }
}

function renderCart() {
  const body = $('#cart-body');
  const items = state.cart?.items ?? [];

  if (!state.session || state.session.role === 'ADMIN') {
    body.innerHTML = state.session
      ? '<p class="hint">Entraste como administrador. Para comprar, entrá como cliente.</p>'
      : '<p class="hint">Agregá un producto y entrás automáticamente como cliente de prueba. No hace falta registrarse.</p>';
    return;
  }
  if (!items.length) {
    body.innerHTML = '<p class="hint">El carrito está vacío. Agregá productos desde el catálogo.</p>';
    return;
  }
  body.innerHTML = `
    <ul class="cart-items">
      ${items.map((item) => `
        <li>
          <span>${escapeHtml(item.productName)}</span>
          <span>${formatMoney(item.subtotal)}</span>
          <span class="qty">
            <button type="button" data-qty="${item.quantity - 1}" data-product="${item.productId}" aria-label="Quitar una unidad">−</button>
            ${item.quantity}
            <button type="button" data-qty="${item.quantity + 1}" data-product="${item.productId}" aria-label="Agregar una unidad">+</button>
          </span>
          <span><button type="button" class="quiet" data-qty="0" data-product="${item.productId}">Quitar</button></span>
        </li>`).join('')}
    </ul>
    <div class="total"><span>Total</span><span>${formatMoney(state.cart.total)}</span></div>
    <form id="checkout">
      <fieldset class="methods">
        <legend>Cómo vas a pagar</legend>
        <label><input type="radio" name="method" value="CARD" checked /> <span>Tarjeta o billetera <small>reserva el stock 15 minutos</small></span></label>
        <label><input type="radio" name="method" value="TRANSFER" /> <span>Transferencia <small>reserva el stock 24 horas</small></span></label>
      </fieldset>
      <button type="submit" class="primary">Reservar stock y confirmar pedido</button>
    </form>
    <p class="hint">Al confirmar, las unidades pasan de disponibles a reservadas hasta que pagues o venza la reserva.</p>`;
}

async function checkout(method) {
  try {
    const order = await api('POST', '/api/orders', { query: { cartId: state.session.cartId, paymentMethod: method } });
    state.cart = await api('GET', `/api/carts/user/${state.session.userId}`);
    renderCart();
    await loadProducts();
    notify(`Pedido ${order.id} confirmado. El stock quedó reservado; pagalo antes de que venza la reserva.`, 'ok');
    showView('orders');
  } catch (error) {
    fail(error);
  }
}

// Orders --------------------------------------------------------------------

async function loadOrders() {
  const list = $('#orders');
  if (!state.session) {
    list.innerHTML = '<li class="empty">Todavía no hay pedidos. Agregá algo al carrito para empezar.</li>';
    return;
  }
  try {
    const page = await api('GET', '/api/orders', { query: { size: 20, sort: 'id,desc' } });
    list.innerHTML = page.content.length
      ? page.content.map((order) => orderHtml(order, state.session.role === 'ADMIN')).join('')
      : '<li class="empty">Todavía no hay pedidos. Agregá algo al carrito para empezar.</li>';
    startCountdowns();
  } catch (error) {
    list.innerHTML = `<li class="empty">${escapeHtml(error.message)}</li>`;
  }
}

function orderHtml(order, asAdmin) {
  const items = order.items.map((i) => `<li>${i.quantity} × ${escapeHtml(i.productName)}</li>`).join('');
  const payment = order.paymentStatus ? ` ${PAYMENT_TEXT[order.paymentStatus] ?? order.paymentStatus}.` : '';
  let actions = '';
  if (order.status === 'PENDING' && !asAdmin) {
    actions = `
      <button type="button" class="primary" data-pay="${order.id}">Pagar con Mercado Pago</button>
      <button type="button" class="quiet" data-cancel="${order.id}">Cancelar pedido</button>`;
  }
  if (asAdmin && order.status === 'PAID') {
    actions = `
      <form class="ship" data-ship="${order.id}">
        <label><span class="sr-only">Dirección de envío</span><input name="shippingAddress" placeholder="Dirección de envío" required /></label>
        <label><span class="sr-only">Número de seguimiento</span><input name="trackingNumber" placeholder="Número de seguimiento" required /></label>
        <button type="submit" class="primary">Despachar</button>
      </form>`;
  }
  if (asAdmin && order.status === 'SHIPPED') {
    actions = `<button type="button" class="secondary" data-deliver="${order.id}">Marcar como entregado</button>`;
  }
  const countdown = order.reservationSecondsLeft != null
    ? `<span class="countdown" data-seconds="${order.reservationSecondsLeft}">Stock reservado por <strong></strong></span>`
    : '';
  return `
    <li class="order" data-status="${order.status}">
      <header>
        <h3>Pedido ${order.id}${asAdmin ? ` <small>(cliente ${order.userId})</small>` : ''}</h3>
        <span>${formatMoney(order.totalPrice)}</span>
      </header>
      <ul>${items}</ul>
      <p class="status">${STATUS_TEXT[order.status] ?? order.status}.${payment}</p>
      <div class="actions">${actions}${countdown}</div>
    </li>`;
}

let countdownTimer;
function startCountdowns() {
  clearInterval(countdownTimer);
  const started = Date.now();
  const tick = () => {
    let anyLeft = false;
    document.querySelectorAll('.countdown[data-seconds]').forEach((el) => {
      const left = Math.max(0, Number(el.dataset.seconds) - Math.floor((Date.now() - started) / 1000));
      const h = Math.floor(left / 3600);
      const m = Math.floor((left % 3600) / 60);
      const s = String(left % 60).padStart(2, '0');
      $('strong', el).textContent = h ? `${h} h ${m} min` : `${m}:${s}`;
      if (left === 0) el.textContent = 'La reserva venció: el stock vuelve a estar disponible en menos de un minuto.';
      else anyLeft = true;
    });
    if (!anyLeft) clearInterval(countdownTimer);
  };
  tick();
  countdownTimer = setInterval(tick, 1000);
}

async function pay(orderId) {
  try {
    const checkoutInfo = await api('POST', `/api/orders/${orderId}/payment`);
    const url = checkoutInfo.sandboxCheckoutUrl || checkoutInfo.checkoutUrl;
    notify('Te llevamos al checkout de prueba de Mercado Pago. Usá una tarjeta de prueba con el titular APRO (aprobado) u OTHE (rechazado).', 'info', true);
    location.assign(url);
  } catch (error) {
    if (error.status === 503) {
      notify('Los pagos no están configurados en este servidor: falta MP_ACCESS_TOKEN. El pedido sigue reservado hasta que venza.', 'warn', true);
    } else {
      fail(error);
    }
    await loadOrders();
  }
}

async function cancel(orderId) {
  try {
    await api('PATCH', `/api/orders/${orderId}/cancel`);
    notify(`Pedido ${orderId} cancelado. Las unidades volvieron a estar disponibles.`, 'ok');
    await Promise.all([loadOrders(), loadProducts()]);
  } catch (error) {
    fail(error);
  }
}

// Admin ---------------------------------------------------------------------

async function loadAdmin() {
  try {
    const [metrics, paid, shipped] = await Promise.all([
      api('GET', '/api/admin/metrics'),
      api('GET', '/api/orders', { query: { status: 'PAID', size: 20, sort: 'id,desc' } }),
      api('GET', '/api/orders', { query: { status: 'SHIPPED', size: 20, sort: 'id,desc' } }),
    ]);
    renderMetrics(metrics);
    const orders = [...paid.content, ...shipped.content];
    $('#admin-orders').innerHTML = orders.length
      ? orders.map((order) => orderHtml(order, true)).join('')
      : '<li class="empty">No hay pedidos pagados esperando despacho. Comprá algo como cliente y aprobá el pago para verlo acá.</li>';
    startCountdowns();
  } catch (error) {
    fail(error);
  }
}

function renderMetrics(m) {
  const by = m.ordersByStatus ?? {};
  const best = m.topProducts?.[0];
  const cells = [
    ['Ingresos', formatMoney(m.revenue), `${m.paidOrders} pedidos pagados`],
    ['Ticket promedio', formatMoney(m.averageOrderValue), ''],
    ['Esperando pago', by.PENDING?.orders ?? 0, formatMoney(by.PENDING?.amount)],
    ['Para despachar', by.PAID?.orders ?? 0, ''],
    ['Cancelados', by.CANCELLED?.orders ?? 0, ''],
    ['Más vendido', best ? escapeHtml(best.name) : 'Sin ventas', best ? `${best.unitsSold} unidades` : ''],
    ['Stock disponible', m.stock?.available ?? 0, `${m.stock?.reserved ?? 0} reservadas, ${m.stock?.sold ?? 0} vendidas`],
    ['Con poco stock', m.lowStockProducts, '5 unidades o menos'],
  ];
  $('#metrics').innerHTML = cells
    .map(([label, value, note]) => `<div><dt>${label}</dt><dd>${value}${note ? `<small>${note}</small>` : ''}</dd></div>`)
    .join('');
}

async function ship(orderId, form) {
  const data = Object.fromEntries(new FormData(form));
  try {
    await api('PATCH', `/api/orders/${orderId}/ship`, { body: data });
    notify(`Pedido ${orderId} despachado.`, 'ok');
    await loadAdmin();
  } catch (error) {
    fail(error);
  }
}

async function deliver(orderId) {
  try {
    await api('PATCH', `/api/orders/${orderId}/deliver`);
    notify(`Pedido ${orderId} marcado como entregado.`, 'ok');
    await loadAdmin();
  } catch (error) {
    fail(error);
  }
}

async function createProduct(form) {
  const data = Object.fromEntries(new FormData(form));
  try {
    const product = await api('POST', '/api/products', {
      body: { ...data, unitPrice: Number(data.unitPrice), stock: Number(data.stock), categoryId: Number(data.categoryId) },
    });
    form.reset();
    notify(`Publicaste "${product.name}". Ya aparece en el catálogo; se borra en el próximo reinicio de datos.`, 'ok');
    await Promise.all([loadAdmin(), loadProducts()]);
  } catch (error) {
    fail(error);
  }
}

// Views ---------------------------------------------------------------------

function showView(view) {
  state.view = view;
  if (view !== 'product' && location.hash.startsWith('#producto/')) {
    history.replaceState(null, '', location.pathname + location.search);
  }
  document.querySelectorAll('.view-tab').forEach((tab) => {
    if (tab.dataset.view === view) tab.setAttribute('aria-current', 'page');
    else tab.removeAttribute('aria-current');
  });
  document.querySelectorAll('[data-panel]').forEach((panel) => (panel.hidden = panel.dataset.panel !== view));
  $('.filters').hidden = view !== 'catalog';
  $('.layout').dataset.view = view;
  if (view === 'orders') loadOrders();
  if (view === 'admin') loadAdmin();
}

// Product page -------------------------------------------------------------
// The product page lives in the URL (#producto/ID), so back and forward work and a reload keeps it.

function route() {
  const match = location.hash.match(/^#producto\/(\d+)$/);
  if (match) showProduct(Number(match[1]));
  else if (state.view === 'product') showView('catalog');
}

async function showProduct(id) {
  showView('product');
  $('#product').innerHTML = '<p class="empty">Cargando producto…</p>';
  try {
    const product = await api('GET', `/api/products/${id}`, { auth: false });
    if (state.view === 'product') renderProductPage(product);
  } catch (error) {
    $('#product').innerHTML = `<p class="empty">${escapeHtml(error.message)}</p>`;
  }
}

function renderProductPage(product) {
  const available = product.stock ?? 0;
  const reserved = product.reservedStock ?? 0;
  const sold = product.soldStock ?? 0;
  const picture = product.imageUrl
    ? `<img src="${escapeHtml(product.imageUrl)}" alt="${escapeHtml(product.name)}" />`
    : '';
  $('#product').innerHTML = `
    <a class="back" href="#">Volver al catálogo</a>
    <div class="detail">
      <figure class="cover">${picture}</figure>
      <div class="detail-info">
        <p class="crumb">${escapeHtml(product.categoryName ?? '')}</p>
        <h2>${escapeHtml(product.name)}</h2>
        <p class="detail-price">${formatMoney(product.unitPrice)}</p>
        <p class="detail-desc">${escapeHtml(product.description)}</p>
        <div class="ledger">
          <div class="ledger-bar" aria-hidden="true"><i class="avail" style="flex-grow:${Math.max(available, 0.0001)}"></i><i class="resv" style="flex-grow:${Math.max(reserved, 0.0001)}"></i><i class="sold" style="flex-grow:${Math.max(sold, 0.0001)}"></i></div>
          <span class="ledger-text"><span><strong>${available}</strong> disponibles</span><span>${reserved} reservadas, ${sold} vendidas</span></span>
        </div>
        <form class="buy-detail" data-id="${product.id}" data-name="${escapeHtml(product.name)}">
          <label>Cantidad <input type="number" name="quantity" min="1" max="${Math.max(available, 1)}" value="1" /></label>
          <button type="submit" class="secondary" ${available === 0 ? 'disabled' : ''}>${available === 0 ? 'Sin stock' : 'Agregar al carrito'}</button>
        </form>
      </div>
    </div>`;
}

// Theme ---------------------------------------------------------------------

function applyTheme(theme) {
  document.documentElement.dataset.theme = theme;
  const button = $('#theme');
  button.textContent = theme === 'dark' ? 'Modo claro' : 'Modo oscuro';
  button.setAttribute('aria-pressed', String(theme === 'dark'));
}

function initTheme() {
  applyTheme(document.documentElement.dataset.theme === 'dark' ? 'dark' : 'light');
  $('#theme').addEventListener('click', () => {
    const next = document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark';
    applyTheme(next);
    try {
      localStorage.setItem('mostrador.theme', next);
    } catch {
      /* storage unavailable: the choice lasts until reload */
    }
  });
}

// Events --------------------------------------------------------------------

function debounce(fn, ms) {
  let timer;
  return (...args) => {
    clearTimeout(timer);
    timer = setTimeout(() => fn(...args), ms);
  };
}

function refilter() {
  state.page = 0;
  if (state.view !== 'catalog') showView('catalog');
  loadProducts();
}

function bindEvents() {
  $('#search').addEventListener('input', debounce((e) => {
    state.filters.search = e.target.value.trim();
    refilter();
  }, 250));
  $('#min-price').addEventListener('change', (e) => { state.filters.minPrice = e.target.value; refilter(); });
  $('#max-price').addEventListener('change', (e) => { state.filters.maxPrice = e.target.value; refilter(); });
  $('#in-stock').addEventListener('change', (e) => { state.filters.inStock = e.target.checked; refilter(); });
  $('#sort').addEventListener('change', (e) => { state.filters.sort = e.target.value; refilter(); });
  $('#categories').addEventListener('click', (e) => {
    const button = e.target.closest('button[data-category]');
    if (!button) return;
    state.filters.categoryId = button.dataset.category ? Number(button.dataset.category) : null;
    document.querySelectorAll('#categories button').forEach((b) => b.setAttribute('aria-pressed', String(b === button)));
    refilter();
  });
  $('#prev').addEventListener('click', () => { state.page = Math.max(0, state.page - 1); loadProducts(); });
  $('#next').addEventListener('click', () => { state.page += 1; loadProducts(); });

  $('#products').addEventListener('submit', (e) => {
    e.preventDefault();
    const row = e.target.closest('.product');
    const quantity = Number(new FormData(e.target).get('quantity')) || 1;
    addToCart(Number(row.dataset.id), quantity, row.dataset.name);
  });

  $('#product').addEventListener('submit', (e) => {
    const form = e.target.closest('.buy-detail');
    if (!form) return;
    e.preventDefault();
    const quantity = Number(new FormData(form).get('quantity')) || 1;
    addToCart(Number(form.dataset.id), quantity, form.dataset.name);
  });
  window.addEventListener('hashchange', route);

  $('#cart-body').addEventListener('click', (e) => {
    const button = e.target.closest('button[data-qty]');
    if (button) changeQuantity(Number(button.dataset.product), Number(button.dataset.qty));
  });
  $('#cart-body').addEventListener('submit', (e) => {
    e.preventDefault();
    const button = e.target.querySelector('button[type="submit"]');
    button.disabled = true;
    checkout(new FormData(e.target).get('method')).finally(() => (button.disabled = false));
  });

  document.querySelectorAll('.seg[data-role]').forEach((button) =>
    button.addEventListener('click', () => {
      demoLogin(button.dataset.role)
        .then(() => (state.view === 'catalog' ? loadProducts() : showView(state.view)))
        .catch(fail);
    }));
  document.querySelectorAll('.view-tab').forEach((tab) => tab.addEventListener('click', () => showView(tab.dataset.view)));

  const orderActions = (e) => {
    const target = e.target.closest('button');
    if (!target) return;
    if (target.dataset.pay) { target.disabled = true; pay(Number(target.dataset.pay)); }
    if (target.dataset.cancel) cancel(Number(target.dataset.cancel));
    if (target.dataset.deliver) deliver(Number(target.dataset.deliver));
  };
  $('#orders').addEventListener('click', orderActions);
  $('#admin-orders').addEventListener('click', orderActions);
  $('#admin-orders').addEventListener('submit', (e) => {
    e.preventDefault();
    ship(Number(e.target.dataset.ship), e.target);
  });
  $('#new-product').addEventListener('submit', (e) => {
    e.preventDefault();
    createProduct(e.target);
  });
}

// Start ---------------------------------------------------------------------

async function start() {
  initTheme();
  bindEvents();
  state.session = storage.read();
  renderSession();
  await Promise.all([loadCategories(), loadProducts()]);
  route();

  if (state.session) {
    try {
      state.cart = await api('GET', `/api/carts/user/${state.session.userId}`);
    } catch {
      state.session = null;
      storage.write(null);
      renderSession();
    }
  }
  renderCart();

  // Mercado Pago sends the buyer back here with ?payment=success|failure|pending.
  const result = new URLSearchParams(location.search).get('payment');
  if (result) {
    history.replaceState(null, '', location.pathname);
    const messages = {
      success: ['Mercado Pago aprobó el pago. En cuanto llegue el aviso a la API el pedido pasa a pagado y el stock reservado queda vendido.', 'ok'],
      failure: ['Mercado Pago rechazó el pago. Al recibir el aviso, la API cancela el pedido y devuelve el stock.', 'error'],
      pending: ['El pago quedó pendiente. El stock sigue reservado hasta que se acredite o venza la reserva.', 'warn'],
    };
    const [message, tone] = messages[result] ?? messages.pending;
    notify(message, tone, true);
    if (state.session) showView('orders');
  }
}

start();
