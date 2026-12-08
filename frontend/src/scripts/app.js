// Tienda: a small storefront that walks through the eCommerce API.
// No framework: the page is static and every interaction is a fetch to the same origin.

const PAGE_SIZE = 10;
const STATUS_TEXT = {
  PENDING: 'Esperando el pago',
  PAID: 'Pagado',
  SHIPPED: 'Despachado',
  DELIVERED: 'Entregado',
  CANCELLED: 'Cancelado',
  REFUNDED: 'Reembolsado',
  RETURN_REQUESTED: 'Devolución pedida',
  RETURN_APPROVED: 'Devolución aprobada',
  RETURNED: 'Devuelto y reembolsado',
};
const RETURN_REASONS = {
  DAMAGED: 'Llegó dañado',
  WRONG_ITEM: 'No es lo que pedí',
  NOT_AS_DESCRIBED: 'No es como se describía',
  CHANGED_MIND: 'Me arrepentí',
  OTHER: 'Otro motivo',
};
const PAYMENT_TEXT = {
  approved: 'Pago aprobado',
  rejected: 'Pago rechazado',
  in_process: 'Pago en revisión',
  pending: 'Pago pendiente',
  cancelled: 'Pago cancelado',
  refunded: 'Pago devuelto',
  charged_back: 'Contracargo',
};

const state = {
  session: null, // { token, userId, email, role, cartId }
  cart: null,
  categories: [],
  page: 0,
  totalPages: 0,
  view: 'catalog',
  me: null, // GET /api/users/me
  address: '', // the customer's default shipping address (GET /api/users/me/address)
  walletUrl: null, // where the Digital Money House frontend lives (GET /api/config)
  deleted: [], // products removed by the admin in this visit, so they can be restored
  filters: { search: '', categoryId: null, minPrice: '', maxPrice: '', inStock: false, sort: '' },
  log: [],
};

const $ = (selector, root = document) => root.querySelector(selector);
const money = new Intl.NumberFormat('es-AR', { style: 'currency', currency: 'ARS', minimumFractionDigits: 0, maximumFractionDigits: 2 });
const formatMoney = (value) => money.format(Number(value ?? 0));
const escapeHtml = (value) =>
  String(value ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);

// Session -----------------------------------------------------------------

// One session per role, so switching to Admin and back keeps the same visitor, cart and orders.
const STORAGE_KEY = 'mostrador.sessions';
const roleKey = (role) => (role === 'ADMIN' ? 'ADMIN' : 'CUSTOMER');
const storage = {
  load() {
    try {
      return JSON.parse(localStorage.getItem(STORAGE_KEY) || 'null') ?? { active: null };
    } catch {
      return { active: null };
    }
  },
  save(all) {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(all));
    } catch {
      /* storage unavailable: the session lives only in memory */
    }
  },
  read() {
    const all = this.load();
    return all.active ? all[all.active] ?? null : null;
  },
  saved(role) {
    return this.load()[roleKey(role)] ?? null;
  },
  write(session) {
    const all = this.load();
    all.active = roleKey(session.role);
    all[all.active] = session;
    this.save(all);
  },
  forget(role) {
    const all = this.load();
    delete all[roleKey(role)];
    if (all.active === roleKey(role)) all.active = null;
    this.save(all);
  },
};

class ApiError extends Error {
  constructor(status, detail) {
    super(spanishError(status, detail));
    this.status = status;
    this.detail = detail;
  }
}

// The API answers in English (it is meant for developers too); the page explains the same thing in Spanish.
const KNOWN_ERRORS = [
  [/Insufficient stock for product '(.+)'|Not enough stock for product: (.+)/, (m) => `No hay stock suficiente de "${m[1] ?? m[2]}".`],
  [/Price for product '(.+)' has changed/, (m) => `El precio de "${m[1]}" cambió. Actualizá el carrito y volvé a confirmar.`],
  [/Cart is empty/, () => 'El carrito está vacío.'],
  [/reservation expired/i, () => 'La reserva venció y el stock se liberó. Creá un pedido nuevo.'],
  [/Reserved stock no longer covers '(.+)'/, (m) => `La reserva ya no cubre "${m[1]}". Creá un pedido nuevo.`],
  [/Only pending orders/, () => 'Ese pedido ya no está esperando el pago.'],
  [/Only paid orders can be shipped/, () => 'Solo se pueden despachar pedidos pagados.'],
  [/Only shipped orders can be delivered/, () => 'Solo se pueden entregar pedidos despachados.'],
  [/customer has not set one/, () => 'El cliente todavía no cargó una dirección de envío, así que no se puede despachar.'],
  [/Shipping address cannot be empty|shippingAddress/, () => 'Falta la dirección de envío.'],
  [/Only delivered orders can be returned/, () => 'Solo se pueden devolver pedidos entregados.'],
  [/return was already requested/, () => 'Ya pediste la devolución de este pedido.'],
  [/return window/, () => 'Pasaron más de 30 días desde la entrega: ya no se puede devolver.'],
  [/Only requested returns/, () => 'Esa devolución ya no está esperando respuesta.'],
  [/Only approved returns can be received/, () => 'Primero hay que aprobar la devolución.'],
  [/cannot hold more than (\d+) units/, (m) => `Un producto no puede tener más de ${Number(m[1]).toLocaleString('es-AR')} unidades.`],
  [/Cannot delete product/, () => 'No se puede borrar: el producto está en pedidos activos.'],
  [/already exists/i, () => 'Ya existe uno con ese nombre.'],
  [/Payments are not configured/, () => 'Los pagos no están configurados en este servidor: falta conectar la billetera Digital Money House.'],
  [/Payment not found in the wallet/, () => 'La billetera no encuentra ese pago.'],
  [/Payment provider error \(409\)/, () => 'La billetera rechazó la operación: el pago ya no está aprobado o la tienda no tiene saldo para devolverlo.'],
  [/Payment provider is starting/, () => 'La billetera Digital Money House está arrancando. Probá de nuevo en unos segundos.'],
  [/Payment provider/, () => 'La billetera Digital Money House no respondió. Probá de nuevo en un momento.'],
  [/Only paid, shipped or delivered orders can be refunded/, () => 'Solo se pueden reembolsar pedidos pagados, despachados o entregados.'],
  [/Demo data is being restored/, () => 'La demo se está reiniciando. Probá de nuevo en unos segundos.'],
  [/Concurrent modification/, () => 'Alguien cambió esto al mismo tiempo. Actualizá y probá de nuevo.'],
  [/Invalid or expired token|Authentication is required/, () => 'Tu sesión venció. Volvé a entrar.'],
];
const ERRORS_BY_STATUS = {
  400: 'Los datos enviados no son válidos.',
  401: 'Tu sesión venció. Volvé a entrar.',
  403: 'No tenés permiso para hacer esto.',
  404: 'No encontramos lo que buscabas.',
  409: 'No se pudo completar por el estado actual. Actualizá y probá de nuevo.',
  429: 'Demasiados intentos seguidos. Esperá un minuto y probá de nuevo.',
  502: 'Un servicio externo no respondió. Probá de nuevo en un momento.',
  503: 'El servicio no está disponible en este momento.',
};

function spanishError(status, detail) {
  if (status === 0) return detail;
  for (const [pattern, message] of KNOWN_ERRORS) {
    const match = detail && detail.match(pattern);
    if (match) return message(match);
  }
  return ERRORS_BY_STATUS[status] ?? (status >= 500 ? 'Algo salió mal en el servidor. Probá de nuevo.' : `La API respondió ${status}.`);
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

  // A token can expire, and the reset every 6 hours removes visitors: start a new demo session once.
  if (response.status === 401 && auth && state.session && retry) {
    const role = roleKey(state.session.role);
    storage.forget(role);
    await demoLogin(role, { quiet: true });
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

async function startSession(auth) {
  const session = { token: auth.token, userId: auth.userId, email: auth.email, role: auth.role, cartId: null };
  state.session = session;
  // No automatic renewal here: a stale saved session must fail so the caller can start a new one.
  const [me, cart, address] = await Promise.all([
    api('GET', '/api/users/me', { retry: false }),
    api('GET', `/api/carts/user/${session.userId}`, { retry: false }),
    session.role === 'ADMIN' ? null : api('GET', '/api/users/me/address', { retry: false }),
  ]);
  state.me = me;
  state.address = address?.shippingAddress ?? '';
  addressDraft = null;
  session.cartId = cart.id;
  state.cart = cart;
  storage.write(session);
  renderSession();
  renderCart();
}

// Redraws what depends on who is logged in.
async function afterSessionChange() {
  if (state.view === 'product' || state.view === 'order') route();
  else if (state.view === 'orders' || state.view === 'admin') showView(state.view);
  await loadProducts();
}

async function demoLogin(role, { quiet = false } = {}) {
  const auth = await api('POST', '/api/auth/demo-login', { body: { role }, auth: false });
  await startSession(auth);
  announce(role, quiet);
}

// Goes back to the session this browser already has for the role, or starts a new one.
async function switchRole(role) {
  const saved = storage.saved(role);
  if (!saved) {
    await demoLogin(role);
    return;
  }
  try {
    await startSession(saved);
    announce(role, false);
  } catch {
    storage.forget(role);
    await demoLogin(role);
  }
}

function announce(role, quiet) {
  if (!quiet) {
    notify(role === 'ADMIN'
      ? 'Entraste como administrador de prueba. El panel de administración ya está disponible.'
      : 'Entraste como cliente de prueba.', 'ok');
  }
}

async function ensureCustomer() {
  if (!state.session) await switchRole('CUSTOMER');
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
      <div class="ledger-bar" aria-hidden="true"><i class="avail"></i><i class="resv"></i></div>
      <span class="ledger-text"></span>
    </div>
    <form class="buy">
      <label><span class="sr-only">Cantidad</span><input type="number" name="quantity" min="1" value="1" /></label>
      <button type="submit" class="secondary">Agregar</button>
    </form>`;
  return row;
}

/**
 * The bar shows the units the store holds today: available (green) and reserved by unpaid orders (yellow).
 * Sold units only go in the text: they keep adding up, and in the bar they made a restocked product look short.
 * flex-grow animates; a 0.0001 floor keeps the transition smooth from zero and, with no stock, leaves the track empty.
 */
function ledgerGrow(available, reserved) {
  return [Math.max(available, 0.0001), Math.max(reserved, 0.0001)];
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
  const [a, r] = row.querySelectorAll('.ledger-bar i');
  const [availableGrow, reservedGrow] = ledgerGrow(available, reserved);
  a.style.flexGrow = availableGrow;
  r.style.flexGrow = reservedGrow;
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
      : '<p class="hint">Preparando tu carrito…</p>';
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
    <button type="button" class="quiet clear-cart" data-clear>Vaciar carrito</button>
    <form id="checkout" class="address">
      <label>
        <span class="addr-title">Dirección de envío</span>
        <input name="address" required maxlength="500" autocomplete="street-address"
          value="${escapeHtml(addressDraft ?? state.address)}" placeholder="Calle y número, ciudad, provincia (código postal)" />
      </label>
      <p class="hint">${state.address
        ? 'Es la de tu perfil. Si la cambiás acá, queda guardada para tus próximos pedidos.'
        : 'Todavía no tenés una guardada: la que pongas acá queda en tu perfil. Es una demo, usá una inventada.'}</p>
      <button type="submit" class="primary">Reservar stock y confirmar pedido</button>
    </form>
    <p class="hint">Pagás con tu billetera Digital Money House. Al confirmar, las unidades quedan reservadas 15 minutos para que hagas el pago.</p>`;
}

async function clearCart() {
  try {
    await api('DELETE', `/api/carts/${state.session.cartId}`);
    state.cart = await api('GET', `/api/carts/user/${state.session.userId}`);
    renderCart();
    notify('Vaciaste el carrito.', 'ok');
  } catch (error) {
    fail(error);
  }
}

// The address lives in the profile (server side). What the customer is typing stays in memory so re-rendering the
// cart (quantities, new products) never wipes it.
let addressDraft = null;

function keepAddressDraft(input) {
  if (input.closest('#checkout') && input.name === 'address') addressDraft = input.value;
}

async function checkout(method, form) {
  const shippingAddress = new FormData(form).get('address').trim();
  try {
    const order = await api('POST', '/api/orders', {
      query: { cartId: state.session.cartId, paymentMethod: method },
      body: { shippingAddress },
    });
    state.address = shippingAddress; // the order's address is now the profile's default
    addressDraft = null;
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
      <button type="button" class="primary" data-pay="${order.id}">Pagar con Digital Money House</button>
      <button type="button" class="quiet" data-cancel="${order.id}">Cancelar pedido</button>`;
  }
  if (asAdmin && order.status === 'PAID') {
    actions = `<button type="button" class="primary" data-ship="${order.id}">Despachar</button>`;
  }
  if (asAdmin && order.status === 'SHIPPED') {
    actions = `<button type="button" class="secondary" data-deliver="${order.id}">Marcar como entregado</button>`;
  }
  if (asAdmin && ['PAID', 'SHIPPED'].includes(order.status) && order.paymentStatus === 'approved') {
    actions += ` <button type="button" class="quiet" data-refund="${order.id}">Reembolsar</button>`;
  }
  if (!asAdmin && order.status === 'DELIVERED' && !order.returnRequestedAt && withinReturnWindow(order)) {
    actions = `<button type="button" class="secondary" data-return-open="${order.id}">Pedir devolución</button>
      <form class="return-form" data-return="${order.id}" hidden>
        <label>Motivo <select name="reason" required>
          ${Object.entries(RETURN_REASONS).map(([value, text]) => `<option value="${value}">${text}</option>`).join('')}
        </select></label>
        <label>Detalle (opcional) <input name="comment" maxlength="500" /></label>
        <button type="submit" class="primary">Enviar pedido de devolución</button>
      </form>`;
  }
  if (asAdmin && order.status === 'RETURN_REQUESTED') {
    actions = `<button type="button" class="primary" data-return-approve="${order.id}">Aprobar devolución</button>
      <button type="button" class="quiet" data-return-reject="${order.id}">Rechazar</button>`;
  }
  if (asAdmin && order.status === 'RETURN_APPROVED') {
    actions = `<button type="button" class="primary" data-return-receive="${order.id}">Recibí el paquete: reembolsar</button>`;
  }
  const countdown = order.reservationSecondsLeft != null
    ? `<span class="countdown" data-seconds="${order.reservationSecondsLeft}">Stock reservado por <strong></strong></span>`
    : '';
  return `
    <li class="order" data-status="${order.status}">
      <header>
        <h3><a href="#pedido/${order.id}">Pedido ${order.id}</a>${asAdmin ? ` <small>(cliente ${order.userId})</small>` : ''}</h3>
        <span>${formatMoney(order.totalPrice)}</span>
      </header>
      <ul>${items}</ul>
      <p class="status">${STATUS_TEXT[order.status] ?? order.status}.${payment}</p>
      ${timelineHtml(order, asAdmin)}
      ${shippingHtml(order)}
      ${returnHtml(order, asAdmin)}
      <div class="actions">${actions}${countdown}</div>
    </li>`;
}

// Order timeline ------------------------------------------------------------
// The same steps for the customer and the admin: what already happened (with its date), what is happening
// now, and what is left. Returns add their own steps after the delivery.

function timelineSteps(order, asAdmin) {
  const when = (value) => (value ? dateTime.format(new Date(value)) : '');
  const step = (label, state, date = '', detail = '') => ({ label, state, date: when(date), detail });
  const steps = [step('Pedido creado', 'done', order.createdAt)];

  if (order.status === 'CANCELLED') {
    return [...steps, step('Cancelado', 'bad', null, 'Se liberó el stock reservado.')];
  }
  const returning = Boolean(order.returnRequestedAt);
  const reachedPaid = Boolean(order.paidAt) || order.status !== 'PENDING';
  const reachedShipped = Boolean(order.shippedAt) || ['DELIVERED', 'RETURN_REQUESTED', 'RETURN_APPROVED', 'RETURNED'].includes(order.status);
  const reachedDelivered = Boolean(order.deliveredAt) || returning;

  steps.push(step(reachedPaid ? 'Pago aprobado' : 'Esperando el pago', reachedPaid ? 'done' : 'todo', order.paidAt,
    reachedPaid ? '' : 'Hay que pagar en la billetera antes de que venza la reserva.'));

  if (order.status === 'REFUNDED') {
    if (reachedShipped) steps.push(step('Despachado', 'done', order.shippedAt, order.trackingNumber ? `Seguimiento ${order.trackingNumber}` : ''));
    if (reachedDelivered) steps.push(step('Entregado', 'done', order.deliveredAt));
    return [...steps, step('Reembolsado', 'bad', null, 'El dinero volvió a la billetera del cliente.')];
  }

  steps.push(step('Despachado', reachedShipped ? 'done' : 'todo', order.shippedAt,
    order.trackingNumber ? `Seguimiento ${order.trackingNumber}` : (asAdmin ? '' : 'La tienda lo prepara y te da un código de seguimiento.')));
  steps.push(step('Entregado', reachedDelivered ? 'done' : 'todo', order.deliveredAt));

  if (returning) {
    const rejected = Boolean(order.returnRejectionReason);
    const approved = ['RETURN_APPROVED', 'RETURNED'].includes(order.status);
    steps.push(step('Devolución pedida', 'done', order.returnRequestedAt));
    if (rejected) {
      steps.push(step('Devolución rechazada', 'bad', null, order.returnRejectionReason));
    } else {
      steps.push(step('Devolución aprobada', approved ? 'done' : 'todo', null,
        approved && order.returnTrackingNumber ? `Código ${order.returnTrackingNumber}` : ''));
      steps.push(step('Devuelto y reembolsado', order.status === 'RETURNED' ? 'done' : 'todo', order.returnedAt,
        order.status === 'RETURN_APPROVED' ? 'Esperando el paquete.' : ''));
    }
  }

  // The first step that has not happened yet is the one in progress.
  const next = steps.find((item) => item.state === 'todo');
  if (next) next.state = 'current';
  return steps;
}

function timelineHtml(order, asAdmin) {
  const items = timelineSteps(order, asAdmin).map((item) => `
      <li class="tl-step" data-state="${item.state}"${item.state === 'current' ? ' aria-current="step"' : ''}>
        <span class="tl-dot" aria-hidden="true"></span>
        <span class="tl-text">
          <strong>${escapeHtml(item.label)}</strong>
          ${item.date ? `<time>${escapeHtml(item.date)}</time>` : ''}
          ${item.detail ? `<small>${escapeHtml(item.detail)}</small>` : ''}
        </span>
      </li>`).join('');
  return `<ol class="timeline" aria-label="Seguimiento del pedido ${order.id}">${items}</ol>`;
}

function withinReturnWindow(order) {
  const delivered = order.deliveredAt ?? order.shippedAt;
  return !delivered || Date.now() - new Date(delivered).getTime() <= 30 * 24 * 3600 * 1000;
}

function shippingHtml(order) {
  if (!order.shippingAddress) return '';
  const parts = [`Envío a ${escapeHtml(order.shippingAddress)}`];
  if (order.trackingNumber) parts.push(`seguimiento <strong>${escapeHtml(order.trackingNumber)}</strong>`);
  return `<p class="shipping">${parts.join(' · ')}</p>`;
}

function returnHtml(order, asAdmin) {
  if (!order.returnRequestedAt) return '';
  const reason = RETURN_REASONS[order.returnReason] ?? order.returnReason;
  const comment = order.returnComment ? `: “${escapeHtml(order.returnComment)}”` : '';
  const lines = {
    RETURN_REQUESTED: asAdmin
      ? `El cliente pidió devolverlo. Motivo: ${reason}${comment}.`
      : `Pediste la devolución (${reason}). La tienda la está revisando.`,
    RETURN_APPROVED: asAdmin
      ? `Esperando el paquete con el código <strong>${escapeHtml(order.returnTrackingNumber)}</strong>.`
      : `Despachá el paquete con el código <strong>${escapeHtml(order.returnTrackingNumber)}</strong>. Cuando llegue, te devolvemos el dinero a tu billetera.`,
    RETURNED: `Devuelto el ${order.returnedAt ? dateTime.format(new Date(order.returnedAt)) : ''}: el dinero volvió a la billetera${asAdmin ? ' del cliente' : ''} y las unidades al stock.`,
  };
  if (lines[order.status]) return `<p class="return-note">${lines[order.status]}</p>`;
  if (order.returnRejectionReason) {
    return `<p class="return-note">La tienda rechazó la devolución: ${escapeHtml(order.returnRejectionReason)}.</p>`;
  }
  return '';
}

// Refreshes the order list or the order page, whichever is on screen.
function refreshOrders() {
  const match = location.hash.match(/^#pedido\/(\d+)$/);
  if (state.view === 'order' && match) return showOrder(Number(match[1]));
  if (state.view === 'admin') return loadAdmin();
  return loadOrders();
}

const METHOD_TEXT = { CARD: 'Billetera Digital Money House', TRANSFER: 'Billetera Digital Money House' };
const dateTime = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium', timeStyle: 'short' });

async function showOrder(id) {
  showView('order');
  const box = $('#order');
  if (!state.session) {
    box.innerHTML = '<a class="back" href="#">Volver a pedidos</a><p class="empty">Entrá con una cuenta para ver tus pedidos.</p>';
    return;
  }
  box.innerHTML = '<p class="empty">Cargando pedido…</p>';
  try {
    const order = await api('GET', `/api/orders/${id}`);
    if (state.view !== 'order') return;
    const asAdmin = state.session.role === 'ADMIN';
    const rows = order.items.map((i) => `
      <tr>
        <td><a href="#producto/${i.productId}">${escapeHtml(i.productName)}</a></td>
        <td class="num">${i.quantity}</td>
        <td class="num unit">${formatMoney(i.unitPrice)}</td>
        <td class="num">${formatMoney(i.subtotal)}</td>
      </tr>`).join('');
    box.innerHTML = `
      <a class="back" href="#">Volver a pedidos</a>
      <div class="order-page">
        <h2>Pedido ${order.id}</h2>
        <dl class="order-facts">
          <div><dt>Estado</dt><dd>${STATUS_TEXT[order.status] ?? order.status}</dd></div>
          <div><dt>Pago</dt><dd>${order.paymentStatus ? (PAYMENT_TEXT[order.paymentStatus] ?? order.paymentStatus) : 'Sin intentos de pago'}</dd></div>
          <div><dt>Medio</dt><dd>${METHOD_TEXT[order.paymentMethod] ?? 'Sin elegir'}</dd></div>
          <div><dt>Creado</dt><dd>${order.createdAt ? dateTime.format(new Date(order.createdAt)) : ''}</dd></div>
          ${asAdmin ? `<div><dt>Cliente</dt><dd>${order.userId}</dd></div>` : ''}
        </dl>
        <div class="table-scroll">
        <table class="order-items">
          <thead><tr><th>Producto</th><th class="num">Cantidad</th><th class="num unit">Precio</th><th class="num">Subtotal</th></tr></thead>
          <tbody>${rows}</tbody>
          <tfoot><tr><td colspan="2">Total</td><td class="unit"></td><td class="num">${formatMoney(order.totalPrice)}</td></tr></tfoot>
        </table>
        </div>
        <ol class="orders">${orderHtml(order, asAdmin)}</ol>
      </div>`;
    startCountdowns();
  } catch (error) {
    box.innerHTML = `<a class="back" href="#">Volver a pedidos</a><p class="empty">${escapeHtml(error.message)}</p>`;
  }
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
    notify('Te llevamos a Digital Money House para que confirmes el pago con tu billetera.', 'info', true);
    location.assign(checkoutInfo.checkoutUrl);
  } catch (error) {
    if (error.status === 503) {
      notify('Los pagos no están configurados en este servidor: falta conectar la billetera Digital Money House. El pedido sigue reservado hasta que venza.', 'warn', true);
    } else {
      fail(error);
    }
    await refreshOrders();
  }
}

async function cancel(orderId) {
  try {
    await api('PATCH', `/api/orders/${orderId}/cancel`);
    notify(`Pedido ${orderId} cancelado. Las unidades volvieron a estar disponibles.`, 'ok');
    await Promise.all([refreshOrders(), loadProducts()]);
  } catch (error) {
    fail(error);
  }
}

// Admin ---------------------------------------------------------------------

async function loadAdmin() {
  try {
    const [metrics, paid, shipped, requested, approved] = await Promise.all([
      api('GET', '/api/admin/metrics'),
      api('GET', '/api/orders', { query: { status: 'PAID', size: 20, sort: 'id,desc' } }),
      api('GET', '/api/orders', { query: { status: 'SHIPPED', size: 20, sort: 'id,desc' } }),
      api('GET', '/api/orders', { query: { status: 'RETURN_REQUESTED', size: 20, sort: 'id,desc' } }),
      api('GET', '/api/orders', { query: { status: 'RETURN_APPROVED', size: 20, sort: 'id,desc' } }),
    ]);
    const returns = [...requested.content, ...approved.content];
    $('#admin-returns').innerHTML = returns.length
      ? returns.map((order) => orderHtml(order, true)).join('')
      : '<li class="empty">No hay devoluciones pendientes. Cuando un cliente pida devolver un pedido entregado, aparece acá.</li>';
    renderMetrics(metrics);
    loadAdminProducts();
    loadWallet();
    const orders = [...paid.content, ...shipped.content];
    $('#admin-orders').innerHTML = orders.length
      ? orders.map((order) => orderHtml(order, true)).join('')
      : '<li class="empty">No hay pedidos pagados esperando despacho. Comprá algo como cliente y aprobá el pago para verlo acá.</li>';
    startCountdowns();
  } catch (error) {
    fail(error);
  }
}

async function loadWallet() {
  const box = $('#wallet');
  try {
    const wallet = await api('GET', '/api/admin/wallet/sales');
    const rows = wallet.sales.slice(0, 10).map((sale) => `
      <tr>
        <td><a href="#pedido/${escapeHtml(sale.externalReference)}">Pedido ${escapeHtml(sale.externalReference)}</a></td>
        <td>${sale.status === 'refunded' ? 'Reembolsado' : 'Cobrado'}</td>
        <td>${sale.paidAt ? dateTime.format(new Date(sale.paidAt)) : ''}</td>
        <td class="num">${formatMoney(sale.amount)}</td>
      </tr>`).join('');
    box.innerHTML = `
      <p class="wallet-balance"><span>Saldo en <strong>${escapeHtml(wallet.alias)}</strong></span> <strong>${formatMoney(wallet.balance)}</strong></p>
      ${rows ? `<div class="table-scroll"><table class="order-items">
        <thead><tr><th>Venta</th><th>Estado</th><th>Fecha</th><th class="num">Importe</th></tr></thead>
        <tbody>${rows}</tbody></table></div>` : '<p class="empty">Todavía no hay ventas cobradas con la billetera.</p>'}`;
  } catch (error) {
    box.innerHTML = `<p class="empty">${escapeHtml(error.message)}</p>`;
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

async function loadAdminProducts() {
  try {
    const page = await api('GET', '/api/products', { auth: false, query: { size: 100, sort: 'name,asc' } });
    $('#admin-products').innerHTML = page.content.map((p) => `
      <li>
        <form class="admin-product" data-id="${p.id}" data-name="${escapeHtml(p.name)}" data-price="${p.unitPrice}">
          <label><span class="sr-only">Nombre</span><input name="name" value="${escapeHtml(p.name)}" required maxlength="100" /></label>
          <label><span class="sr-only">Precio (ARS)</span><input name="unitPrice" type="number" min="0.01" step="0.01" value="${p.unitPrice}" required /></label>
          <button type="submit" class="secondary">Guardar</button>
          <span class="stock-now"><strong>${p.stock}</strong> disp.</span>
          <label><span class="sr-only">Unidades a reponer</span><input name="restock" type="number" min="1" step="1" placeholder="+ unid." /></label>
          <button type="button" class="secondary" data-restock>Reponer</button>
          <button type="button" class="quiet" data-delete>Borrar</button>
        </form>
      </li>`).join('');
    renderDeleted();
  } catch (error) {
    $('#admin-products').innerHTML = `<li class="empty">${escapeHtml(error.message)}</li>`;
  }
}

function renderDeleted() {
  $('#admin-deleted').innerHTML = state.deleted.length
    ? `<h3>Borrados en esta visita</h3>
       <ul class="deleted">${state.deleted.map((p) => `
         <li><span>${escapeHtml(p.name)}</span> <button type="button" class="secondary" data-restore="${p.id}">Restaurar</button></li>`).join('')}
       </ul>`
    : '';
}

async function adminProductAction(form, action) {
  const id = Number(form.dataset.id);
  const name = form.dataset.name;
  try {
    if (action === 'save') {
      const data = Object.fromEntries(new FormData(form));
      const body = {};
      if (data.name.trim() !== name) body.name = data.name.trim();
      if (Number(data.unitPrice) !== Number(form.dataset.price)) body.unitPrice = Number(data.unitPrice);
      if (!Object.keys(body).length) {
        notify('No hay cambios para guardar.', 'info');
        return;
      }
      await api('PATCH', `/api/products/${id}`, { body });
      notify(`Guardaste los cambios de "${body.name ?? name}".`, 'ok');
    }
    if (action === 'restock') {
      const quantity = Number(new FormData(form).get('restock'));
      if (!quantity || quantity < 1) {
        notify('Indicá cuántas unidades querés reponer.', 'warn');
        return;
      }
      await api('PATCH', `/api/products/${id}/restock`, { query: { quantity } });
      notify(`Repusiste ${quantity} unidades de "${name}".`, 'ok');
    }
    if (action === 'delete') {
      await api('DELETE', `/api/products/${id}`);
      state.deleted.push({ id, name });
      notify(`Sacaste "${name}" del catálogo. Podés restaurarlo desde esta misma sección.`, 'ok');
    }
    await Promise.all([loadAdminProducts(), loadProducts()]);
  } catch (error) {
    fail(error);
  }
}

async function restoreProduct(id) {
  try {
    const product = await api('PATCH', `/api/products/${id}/restore`);
    state.deleted = state.deleted.filter((p) => p.id !== id);
    notify(`"${product?.name ?? 'El producto'}" volvió al catálogo.`, 'ok');
    await Promise.all([loadAdminProducts(), loadProducts()]);
  } catch (error) {
    fail(error);
  }
}

async function ship(orderId, button) {
  button.disabled = true;
  try {
    // The address is the customer's (order or profile) and the tracking number is generated: nothing to type.
    const order = await api('PATCH', `/api/orders/${orderId}/ship`);
    notify(`Pedido ${orderId} despachado. Seguimiento ${order.trackingNumber}.`, 'ok');
    await refreshOrders();
  } catch (error) {
    fail(error);
  } finally {
    // After a successful refresh the button is gone; after a failure it must work again.
    button.disabled = false;
  }
}

async function requestReturn(orderId, form) {
  const data = Object.fromEntries(new FormData(form));
  try {
    await api('POST', `/api/orders/${orderId}/return`, { body: { reason: data.reason, comment: data.comment || null } });
    notify('Pediste la devolución. Te avisamos acá cuando la tienda responda.', 'ok');
    await refreshOrders();
  } catch (error) {
    fail(error);
  }
}

async function answerReturn(orderId, action) {
  let body;
  if (action === 'reject') {
    const reason = prompt('¿Por qué rechazás la devolución? El cliente va a ver este motivo.');
    if (!reason || !reason.trim()) return;
    body = { reason: reason.trim() };
  }
  if (action === 'receive' && !confirm(`¿Recibiste el paquete del pedido ${orderId}? Se devuelve el dinero a la billetera del cliente y las unidades al stock.`)) return;
  try {
    const order = await api('PATCH', `/api/admin/orders/${orderId}/return/${action}`, { body });
    const messages = {
      approve: `Devolución aprobada. Código para el cliente: ${order.returnTrackingNumber}.`,
      reject: 'Rechazaste la devolución.',
      receive: `Pedido ${orderId} devuelto: el dinero volvió a la billetera del cliente y las unidades al stock.`,
    };
    notify(messages[action], 'ok');
    // A received return puts units back on sale: refresh the catalog too, as cancel() does.
    await (action === 'receive' ? Promise.all([refreshOrders(), loadProducts()]) : refreshOrders());
  } catch (error) {
    fail(error);
  }
}

async function refund(orderId) {
  if (!confirm(`¿Devolver el total del pedido ${orderId} a la billetera del cliente?`)) return;
  try {
    await api('POST', `/api/admin/orders/${orderId}/refund`);
    notify(`Pedido ${orderId} reembolsado. El dinero volvió a la billetera del cliente.`, 'ok');
    await refreshOrders();
  } catch (error) {
    fail(error);
  }
}

async function deliver(orderId) {
  try {
    await api('PATCH', `/api/orders/${orderId}/deliver`);
    notify(`Pedido ${orderId} marcado como entregado.`, 'ok');
    await refreshOrders();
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
  if (view !== 'product' && view !== 'order' && /^#(producto|pedido)\/|^#perfil$/.test(location.hash)) {
    history.replaceState(null, '', location.pathname + location.search);
  }
  if (view === 'profile' && location.hash !== '#perfil') history.replaceState(null, '', '#perfil');
  document.querySelectorAll('.view-tab').forEach((tab) => {
    if (tab.dataset.view === view) tab.setAttribute('aria-current', 'page');
    else tab.removeAttribute('aria-current');
  });
  document.querySelectorAll('[data-panel]').forEach((panel) => (panel.hidden = panel.dataset.panel !== view));
  $('.filters').hidden = view !== 'catalog';
  $('.layout').dataset.view = view;
  if (view === 'orders') loadOrders();
  if (view === 'admin') loadAdmin();
  if (view === 'profile') loadProfile();
  rememberPlace();
}

// Moving between the store and the wallet happens in the same tab. Each app remembers where the visitor was, so
// coming back lands on that page and not on the catalog.
const PLACE_KEY = 'mostrador.place';

function rememberPlace() {
  try {
    localStorage.setItem(PLACE_KEY, JSON.stringify({ view: state.view, hash: location.hash }));
  } catch {
    /* not remembered: coming back lands on the catalog */
  }
}

/** Reopens the saved page when the wallet sends the visitor back with ?resume=1. Returns whether it did. */
function resumePlace() {
  const params = new URLSearchParams(location.search);
  if (!params.has('resume')) return false;
  params.delete('resume');
  const query = params.toString();
  history.replaceState(null, '', location.pathname + (query ? `?${query}` : '') + location.hash);
  if (params.has('order')) return false; // coming back from a payment: that page comes first
  let place = null;
  try {
    place = JSON.parse(localStorage.getItem(PLACE_KEY));
  } catch {
    /* nothing saved */
  }
  if (!place) return false;
  if (/^#(producto|pedido)\/\d+$|^#perfil$/.test(place.hash ?? '')) {
    location.hash = place.hash; // hashchange draws the product, the order or the profile
    return true;
  }
  if (place.view === 'orders' || (place.view === 'admin' && state.session?.role === 'ADMIN')) {
    showView(place.view);
    return true;
  }
  return false;
}

// Profile -------------------------------------------------------------------
// GET /api/users/me always answers with the caller's own account, so this page can only ever show
// the visitor's own data. Nobody, not even the demo admin, can open someone else's profile here.

async function saveAddress(form) {
  const address = new FormData(form).get('address').trim();
  try {
    const saved = await api('PUT', '/api/users/me/address', { body: { shippingAddress: address } });
    state.address = saved.shippingAddress;
    addressDraft = null;
    renderCart();
    notify('Guardamos tu dirección de envío.', 'ok');
  } catch (error) {
    fail(error);
  }
}

async function loadProfile() {
  const box = $('#profile');
  if (!state.session) {
    box.innerHTML = '<p class="empty">Preparando tu sesión…</p>';
    return;
  }
  box.innerHTML = '<p class="empty">Cargando tu perfil…</p>';
  try {
    const me = await api('GET', '/api/users/me');
    state.me = me;
    const admin = me.role === 'ADMIN';
    const orders = admin ? null : await api('GET', '/api/orders', { query: { userId: me.id, size: 1 } });
    const units = (state.cart?.items ?? []).reduce((sum, item) => sum + item.quantity, 0);
    if (state.view !== 'profile') return;
    box.innerHTML = `
      <div class="profile">
        <h2>${escapeHtml(me.username)}</h2>
        <p class="hint">${admin
          ? 'Cuenta de administración compartida por todos los que prueban la demo. Gestiona el catálogo, los despachos y las métricas; no puede ver ni cambiar usuarios.'
          : 'Cuenta de prueba creada solo para vos al entrar. Nadie más ve tu carrito ni tus pedidos, y se borra en el próximo reinicio de la demo (cada 6 horas).'}</p>
        <dl class="profile-facts">
          <div><dt>Usuario</dt><dd>${escapeHtml(me.username)}</dd></div>
          <div><dt>Email</dt><dd>${escapeHtml(me.email)}</dd></div>
          <div><dt>Rol</dt><dd>${admin ? 'Administrador' : 'Cliente'}</dd></div>
          <div><dt>ID</dt><dd>${me.id}</dd></div>
          ${admin ? '' : `
          <div><dt>Pedidos</dt><dd>${orders.totalElements} <a href="#" data-goto="orders">Ver pedidos</a></dd></div>
          <div><dt>En el carrito</dt><dd>${units === 1 ? '1 unidad' : `${units} unidades`}</dd></div>`}
        </dl>
        ${admin ? '' : `
        <form id="address-form" class="profile-address">
          <label>
            <span class="addr-title">Dirección de envío</span>
            <input name="address" required maxlength="500" autocomplete="street-address" value="${escapeHtml(state.address)}"
              placeholder="Calle y número, ciudad, provincia (código postal)" />
          </label>
          <p class="hint">Tus pedidos se envían acá. La tienda despacha a esta dirección, sin pedirte nada más.</p>
          <button type="submit" class="secondary">Guardar dirección</button>
        </form>`}
        <p class="hint">Estos datos vienen de <code>GET /api/users/me</code>, que siempre responde con la cuenta del token. La dirección, de <code>/api/users/me/address</code>.</p>
      </div>`;
  } catch (error) {
    box.innerHTML = `<p class="empty">${escapeHtml(error.message)}</p>`;
  }
}

// Product page -------------------------------------------------------------
// The product page lives in the URL (#producto/ID), so back and forward work and a reload keeps it.

function route() {
  const product = location.hash.match(/^#producto\/(\d+)$/);
  const order = location.hash.match(/^#pedido\/(\d+)$/);
  if (product) showProduct(Number(product[1]));
  else if (order) showOrder(Number(order[1]));
  else if (location.hash === '#perfil') { if (state.view !== 'profile') showView('profile'); }
  else if (state.view === 'product') showView('catalog');
  else if (state.view === 'order') showView('orders');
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
          <div class="ledger-bar" aria-hidden="true"><i class="avail" style="flex-grow:${ledgerGrow(available, reserved)[0]}"></i><i class="resv" style="flex-grow:${ledgerGrow(available, reserved)[1]}"></i></div>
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
  $('#profile').addEventListener('click', (e) => {
    const link = e.target.closest('[data-goto]');
    if (!link) return;
    e.preventDefault();
    showView(link.dataset.goto);
  });

  $('#admin-products').addEventListener('submit', (e) => {
    e.preventDefault();
    adminProductAction(e.target, 'save');
  });
  $('#admin-products').addEventListener('click', (e) => {
    const form = e.target.closest('.admin-product');
    if (!form) return;
    if (e.target.closest('[data-restock]')) adminProductAction(form, 'restock');
    if (e.target.closest('[data-delete]')) adminProductAction(form, 'delete');
  });
  $('#admin-deleted').addEventListener('click', (e) => {
    const button = e.target.closest('[data-restore]');
    if (button) restoreProduct(Number(button.dataset.restore));
  });

  $('#cart-body').addEventListener('click', (e) => {
    if (e.target.closest('[data-clear]')) {
      clearCart();
      return;
    }
    const button = e.target.closest('button[data-qty]');
    if (button) changeQuantity(Number(button.dataset.product), Number(button.dataset.qty));
  });
  $('#cart-body').addEventListener('input', (e) => keepAddressDraft(e.target));
  $('#profile').addEventListener('submit', (e) => {
    if (!e.target.matches('#address-form')) return;
    e.preventDefault();
    saveAddress(e.target);
  });
  $('#cart-body').addEventListener('submit', (e) => {
    e.preventDefault();
    const button = e.target.querySelector('button[type="submit"]');
    button.disabled = true;
    checkout('CARD', e.target).finally(() => (button.disabled = false));
  });

  document.querySelectorAll('.seg[data-role]').forEach((button) =>
    button.addEventListener('click', () => {
      switchRole(button.dataset.role).then(afterSessionChange).catch(fail);
    }));
  document.querySelectorAll('.view-tab').forEach((tab) => tab.addEventListener('click', () => showView(tab.dataset.view)));

  const orderActions = (e) => {
    const target = e.target.closest('button');
    if (!target) return;
    if (target.dataset.pay) { target.disabled = true; pay(Number(target.dataset.pay)); }
    if (target.dataset.cancel) cancel(Number(target.dataset.cancel));
    if (target.dataset.deliver) deliver(Number(target.dataset.deliver));
    if (target.dataset.refund) refund(Number(target.dataset.refund));
    if (target.dataset.ship) ship(Number(target.dataset.ship), target);
    if (target.dataset.returnOpen) {
      const form = target.parentElement.querySelector(`form[data-return="${target.dataset.returnOpen}"]`);
      form.hidden = false;
      target.hidden = true;
    }
    if (target.dataset.returnApprove) answerReturn(Number(target.dataset.returnApprove), 'approve');
    if (target.dataset.returnReject) answerReturn(Number(target.dataset.returnReject), 'reject');
    if (target.dataset.returnReceive) answerReturn(Number(target.dataset.returnReceive), 'receive');
  };
  const returnForms = (e) => {
    if (!e.target.matches('form[data-return]')) return;
    e.preventDefault();
    requestReturn(Number(e.target.dataset.return), e.target);
  };
  $('#orders').addEventListener('click', orderActions);
  $('#order').addEventListener('click', orderActions);
  $('#order').addEventListener('submit', returnForms);
  $('#orders').addEventListener('submit', returnForms);
  $('#admin-orders').addEventListener('click', orderActions);
  $('#admin-returns').addEventListener('click', orderActions);
  $('#new-product').addEventListener('submit', (e) => {
    e.preventDefault();
    createProduct(e.target);
  });
}

// Wallet link ---------------------------------------------------------------

async function loadWalletLink() {
  try {
    const config = await api('GET', '/api/config', { auth: false });
    state.walletUrl = config.walletUrl;
    const link = $('#wallet-link');
    // ?resume=1 tells the wallet to reopen the page the visitor left there.
    const target = new URL(config.walletUrl);
    target.searchParams.set('resume', '1');
    link.href = target.href;
    link.hidden = false;
  } catch {
    /* the link stays hidden: everything else works without it */
  }
}

// Start ---------------------------------------------------------------------

async function start() {
  initTheme();
  bindEvents();
  state.session = storage.read();
  renderSession();
  await Promise.all([loadCategories(), loadProducts(), loadWalletLink()]);
  route();

  // Every visit starts inside the demo: the saved session if it still works, otherwise a new customer.
  try {
    const saved = state.session;
    let resumed = false;
    if (saved) {
      try {
        await startSession(saved);
        resumed = true;
      } catch {
        storage.forget(saved.role);
      }
    }
    if (!resumed) await demoLogin('CUSTOMER', { quiet: true });
  } catch (error) {
    state.session = null;
    fail(error);
  }
  renderSession();
  renderCart();
  resumePlace();

  // Digital Money House sends the buyer back here with ?order=<id>&payment=approved|rejected.
  const params = new URLSearchParams(location.search);
  const orderId = params.get('order');
  if (orderId) {
    const result = params.get('payment');
    history.replaceState(null, '', `${location.pathname}#pedido/${orderId}`);
    const messages = {
      approved: ['Pagaste con Digital Money House. El pedido pasa a pagado en cuanto llega el aviso de la billetera.', 'ok'],
      rejected: ['Rechazaste el pago en la billetera. El pedido se cancela y el stock vuelve a estar disponible.', 'warn'],
    };
    const [message, tone] = messages[result] ?? ['Volviste de la billetera sin pagar. El stock sigue reservado hasta que venza.', 'info'];
    notify(message, tone, true);
    if (state.session) {
      route();
      if (result) waitForPayment(Number(orderId));
    }
  }
}

// The wallet's notification usually lands before the buyer is back, but not always: look again a few times.
async function waitForPayment(orderId, tries = 6) {
  for (let i = 0; i < tries; i += 1) {
    await new Promise((resolve) => setTimeout(resolve, 1500));
    try {
      const order = await api('GET', `/api/orders/${orderId}`);
      if (order.status !== 'PENDING') {
        if (state.view === 'order') showOrder(orderId);
        return;
      }
    } catch {
      return;
    }
  }
}

start();
