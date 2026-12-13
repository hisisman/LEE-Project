// Otel Rezervasyon - sade JavaScript tek sayfa uygulaması.
// Tüm çağrılar API Gateway'e (window.API_BASE) yapılır; servislere doğrudan erişim yoktur.
const API = window.API_BASE;
const app = document.getElementById('app');
const FINAL = ['CONFIRMED', 'REJECTED', 'PAYMENT_FAILED', 'CANCELLED', 'COMPLETED'];
const STATUS_TR = {
  PENDING: 'Beklemede', ROOM_HELD: 'Oda tutuldu', CONFIRMED: 'Onaylandı', REJECTED: 'Reddedildi',
  PAYMENT_FAILED: 'Ödeme başarısız (geri alındı)', CANCELLATION_PENDING: 'İptal sürüyor',
  CANCELLED: 'İptal edildi', COMPLETED: 'Tamamlandı'
};
let pollTimer = null;

// ------------------------------------------------------------ yardımcılar
const session = {
  get token() { return localStorage.getItem('token'); },
  get user() { return JSON.parse(localStorage.getItem('user') || 'null'); },
  save(t) { localStorage.setItem('token', t.accessToken); localStorage.setItem('user', JSON.stringify(t.user)); },
  clear() { localStorage.removeItem('token'); localStorage.removeItem('user'); },
  isAdmin() { return this.user && this.user.role === 'ADMIN'; }
};

async function api(method, path, body) {
  const headers = { 'Content-Type': 'application/json' };
  if (session.token) headers.Authorization = 'Bearer ' + session.token;
  const res = await fetch(API + path, { method, headers, body: body ? JSON.stringify(body) : undefined });
  const cid = res.headers.get('X-Correlation-Id');
  if (cid) document.getElementById('lastCid').textContent = cid;
  const text = await res.text();
  const data = text ? JSON.parse(text) : null;
  if (res.status === 401 && session.token && !path.includes('/auth/login')) {
    session.clear();
    toast('Oturum süresi doldu, tekrar giriş yapın', true);
    location.hash = '#/login';
  }
  if (!res.ok) {
    const msg = data && (data.detail || data.message) || res.statusText;
    const errs = data && data.errors ? ' (' + Object.entries(data.errors).map(([k, v]) => k + ': ' + v).join(', ') + ')' : '';
    const err = new Error(msg + errs);
    err.status = res.status;
    err.data = data;
    throw err;
  }
  return data;
}

function toast(msg, error) {
  const t = document.getElementById('toast');
  t.textContent = msg;
  t.className = 'toast' + (error ? ' error' : '');
  clearTimeout(t._h);
  t._h = setTimeout(() => t.className = 'toast hidden', 4500);
}

const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const money = v => v == null ? '-' : Number(v).toLocaleString('tr-TR', { minimumFractionDigits: 2 }) + ' ₺';
const badge = s => `<span class="badge s-${esc(s)}">${esc(STATUS_TR[s] || s)}</span>`;
const isoDate = d => d.toISOString().slice(0, 10);
const addDays = (n) => { const d = new Date(); d.setDate(d.getDate() + n); return isoDate(d); };

function renderNav() {
  const u = session.user;
  const nav = document.getElementById('nav');
  if (!u) { nav.innerHTML = '<a href="#/rooms">Odalar</a><a href="#/login">Giriş / Kayıt</a>'; return; }
  nav.innerHTML = `
    <a href="#/rooms">Odalar</a>
    <a href="#/reservations">Rezervasyonlarım</a>
    ${u.role === 'ADMIN' ? '<a href="#/admin">Yönetim</a>' : ''}
    <span style="margin-left:16px;font-size:13px">${esc(u.fullName)} (${esc(u.role)})</span>
    <button id="logout">Çıkış</button>`;
  document.getElementById('logout').onclick = () => { session.clear(); location.hash = '#/login'; };
}

// ------------------------------------------------------------ ekranlar
async function loginView() {
  app.innerHTML = `
  <div class="grid">
    <div class="card"><h2>Giriş</h2>
      <form id="loginForm">
        <label>E-posta<input name="email" type="email" required value="musteri@otel.com"></label><br>
        <label>Şifre<input name="password" type="password" required value="Musteri123!"></label><br>
        <button class="btn">Giriş yap</button>
      </form>
      <p class="muted">Demo: musteri@otel.com / Musteri123! · admin@otel.com / Admin123!</p>
    </div>
    <div class="card"><h2>Kayıt ol</h2>
      <form id="registerForm">
        <label>Ad Soyad<input name="fullName" required></label><br>
        <label>E-posta<input name="email" type="email" required></label><br>
        <label>Şifre<input name="password" type="password" required minlength="6"></label><br>
        <button class="btn">Kayıt ol</button>
      </form>
    </div>
  </div>`;
  document.getElementById('loginForm').onsubmit = async e => {
    e.preventDefault();
    const f = Object.fromEntries(new FormData(e.target));
    try {
      session.save(await api('POST', '/api/v1/auth/login', f));
      toast('Hoş geldiniz ' + session.user.fullName);
      location.hash = session.isAdmin() ? '#/admin' : '#/rooms';
    } catch (err) { toast(err.message, true); }
  };
  document.getElementById('registerForm').onsubmit = async e => {
    e.preventDefault();
    const f = Object.fromEntries(new FormData(e.target));
    try {
      await api('POST', '/api/v1/auth/register', f);
      session.save(await api('POST', '/api/v1/auth/login', { email: f.email, password: f.password }));
      toast('Kayıt başarılı');
      location.hash = '#/rooms';
    } catch (err) { toast(err.message, true); }
  };
}

async function roomsView() {
  const params = new URLSearchParams(location.hash.split('?')[1] || '');
  const checkIn = params.get('checkIn') || addDays(10);
  const checkOut = params.get('checkOut') || addDays(12);
  const guests = params.get('guests') || '2';
  app.innerHTML = `
  <div class="card"><h2>Müsait odalar <span class="muted">(GET /api/v2/rooms)</span></h2>
    <form id="search" class="row">
      <label>Giriş<input type="date" name="checkIn" value="${checkIn}" required></label>
      <label>Çıkış<input type="date" name="checkOut" value="${checkOut}" required></label>
      <label>Kişi<input type="number" name="guests" min="1" max="10" value="${guests}"></label>
      <button class="btn">Ara</button>
    </form>
  </div>
  <div id="roomList" class="grid"></div>`;
  document.getElementById('search').onsubmit = e => {
    e.preventDefault();
    location.hash = '#/rooms?' + new URLSearchParams(new FormData(e.target)).toString();
  };
  try {
    const q = new URLSearchParams({ checkIn, checkOut, guests });
    const page = await api('GET', '/api/v2/rooms?' + q);
    document.getElementById('roomList').innerHTML = page.items.map(r => `
      <div class="card">
        <h3>Oda ${esc(r.number)} <span class="badge">${esc(r.type)}</span></h3>
        <div class="muted">${esc(r.description || '')}</div>
        <p>Kapasite: ${r.capacity} kişi<br>Gecelik: ${money(r.price.perNight)}<br>
        <b>${r.price.nights} gece toplam: ${money(r.price.total)}</b></p>
        <p>${r.availability.available ? '<span class="badge s-true">Müsait</span>' : '<span class="badge s-false">Dolu</span>'}</p>
        <button class="btn" ${r.availability.available ? '' : 'disabled'}
          onclick="location.hash='#/book?roomId=${r.id}&checkIn=${checkIn}&checkOut=${checkOut}&guests=${guests}'">Rezerve et</button>
      </div>`).join('') || '<p>Uygun oda bulunamadı.</p>';
  } catch (err) { toast(err.message, true); }
}

async function bookView() {
  if (!session.token) { location.hash = '#/login'; return; }
  const p = new URLSearchParams(location.hash.split('?')[1] || '');
  const roomId = p.get('roomId');
  let quote;
  try {
    quote = await api('GET', `/api/v1/rooms/${roomId}/quote?checkIn=${p.get('checkIn')}&checkOut=${p.get('checkOut')}`);
  } catch (err) { toast(err.message, true); return; }
  app.innerHTML = `
  <div class="card"><h2>Rezervasyon: Oda ${esc(quote.roomNumber)}</h2>
    <p>${esc(p.get('checkIn'))} → ${esc(p.get('checkOut'))} · ${quote.nights} gece · <b>${money(quote.totalPrice)}</b></p>
    <form id="bookForm" class="row">
      <label>Kişi<input name="guests" type="number" min="1" max="10" value="${esc(p.get('guests') || 1)}"></label>
      <label>Kart numarası
        <select name="cardNumber">
          <option value="4111111111111111">4111 1111 1111 1111 (başarılı ödeme)</option>
          <option value="4000000000000002">4000 0000 0000 0002 (reddedilir → telafi)</option>
        </select>
      </label>
      <button class="btn">Rezervasyonu tamamla</button>
    </form>
    <p class="muted">İşlem Saga ile asenkron yürür: oda tutma → ödeme. Ödeme başarısız olursa oda otomatik serbest bırakılır.</p>
  </div>`;
  document.getElementById('bookForm').onsubmit = async e => {
    e.preventDefault();
    const f = Object.fromEntries(new FormData(e.target));
    try {
      const r = await api('POST', '/api/v1/reservations', {
        roomId: Number(roomId), checkIn: p.get('checkIn'), checkOut: p.get('checkOut'),
        guests: Number(f.guests), cardNumber: f.cardNumber
      });
      toast('Rezervasyon alındı (202 Accepted), Saga başladı');
      location.hash = '#/reservation/' + r.id;
    } catch (err) { toast(err.message, true); }
  };
}

function resultBox(r) {
  switch (r.status) {
    case 'CONFIRMED': return `<div class="result ok">✅ Rezervasyonunuz onaylandı. Ödeme alındı (${money(r.totalAmount)}).</div>`;
    case 'COMPLETED': return `<div class="result ok">✅ Konaklama tamamlandı.</div>`;
    case 'REJECTED': return `<div class="result fail">❌ Rezervasyon reddedildi: ${esc(r.failureReason)}</div>`;
    case 'PAYMENT_FAILED': return `<div class="result comp">↩️ Ödeme başarısız oldu (${esc(r.failureReason)}). Saga telafi adımı çalıştı: tutulan oda geceleri serbest bırakıldı, işlem geri alındı.</div>`;
    case 'CANCELLED': return `<div class="result comp">↩️ Rezervasyon iptal edildi. İade: ${money(r.refundAmount)} (%${r.refundRate}). Oda serbest bırakıldı.</div>`;
    default: return `<div class="result wait">⏳ İşleniyor (${badge(r.status)})… sayfa otomatik yenilenir.</div>`;
  }
}

async function reservationView(id) {
  if (!session.token) { location.hash = '#/login'; return; }
  let r;
  try { r = await api('GET', '/api/v1/reservations/' + id); } catch (err) { toast(err.message, true); return; }
  app.innerHTML = `
  <div class="card">
    <h2>Rezervasyon #${r.id} ${badge(r.status)}</h2>
    ${resultBox(r)}
    <table>
      <tr><th>Oda</th><td>${esc(r.roomNumber)}</td><th>Tarih</th><td>${r.checkIn} → ${r.checkOut} (${r.nights} gece)</td></tr>
      <tr><th>Kişi</th><td>${r.guests}</td><th>Tutar</th><td>${money(r.totalAmount)}</td></tr>
      <tr><th>Kart</th><td>**** ${esc(r.cardLast4)}</td><th>Ödeme</th><td>${r.paymentId ? '#' + r.paymentId : '-'}</td></tr>
    </table>
    <div id="cancelArea" style="margin-top:12px"></div>
  </div>
  <div class="card"><h3>Saga adımları</h3>
    <ul class="timeline">${(r.events || []).map(e => `
      <li class="${esc(e.outcome)}"><b>${esc(e.step)}</b> ${badge(e.outcome)}<br>${esc(e.message)}
      <div class="muted">${new Date(e.createdAt).toLocaleTimeString('tr-TR')} · cid=${esc(e.correlationId)}</div></li>`).join('')}
    </ul>
  </div>`;
  if (r.status === 'CONFIRMED') {
    const area = document.getElementById('cancelArea');
    try {
      const calc = await api('POST', '/api/v1/refunds/calculate',
        { reservationId: r.id, totalAmount: r.totalAmount, checkIn: r.checkIn });
      area.innerHTML = `<p class="muted">İptal politikası (serverless fonksiyon): girişe ${calc.daysBeforeCheckIn} gün →
        %${calc.refundRate} iade = <b>${money(calc.refundAmount)}</b></p>
        <button class="btn danger" id="cancelBtn">Rezervasyonu iptal et</button>`;
      document.getElementById('cancelBtn').onclick = async () => {
        if (!confirm(`İptal edilsin mi? İade: ${money(calc.refundAmount)}`)) return;
        try { await api('POST', `/api/v1/reservations/${r.id}/cancel`); toast('İptal başladı'); reservationView(id); }
        catch (err) { toast(err.message, true); }
      };
    } catch (err) { area.innerHTML = `<p class="muted">İade hesaplanamadı: ${esc(err.message)}</p>`; }
  }
  if (!FINAL.includes(r.status)) {
    pollTimer = setTimeout(() => { if (location.hash === '#/reservation/' + id) reservationView(id); }, 1000);
  }
}

async function reservationsView() {
  if (!session.token) { location.hash = '#/login'; return; }
  try {
    const list = await api('GET', '/api/v1/reservations');
    app.innerHTML = `<div class="card"><h2>Rezervasyonlarım</h2>
      <table><tr><th>#</th><th>Oda</th><th>Tarih</th><th>Tutar</th><th>Durum</th><th>İade</th><th></th></tr>
      ${list.map(r => `<tr><td>${r.id}</td><td>${esc(r.roomNumber)}</td><td>${r.checkIn} → ${r.checkOut}</td>
        <td>${money(r.totalAmount)}</td><td>${badge(r.status)}</td><td>${r.refundAmount != null ? money(r.refundAmount) : '-'}</td>
        <td><a href="#/reservation/${r.id}">Detay</a></td></tr>`).join('') || '<tr><td colspan="7">Henüz rezervasyon yok.</td></tr>'}
      </table></div>`;
  } catch (err) { toast(err.message, true); }
}

async function adminView() {
  if (!session.isAdmin()) { app.innerHTML = '<div class="card"><h2>403</h2>Bu ekran yalnızca ADMIN rolü içindir.</div>'; return; }
  app.innerHTML = `
    <div class="card"><h2>Yönetim paneli</h2><div id="stats" class="grid"></div></div>
    <div class="card"><h3>Tüm rezervasyonlar</h3>
      <label style="max-width:260px">Durum filtresi<select id="statusFilter"><option value="">Tümü</option>
        ${Object.keys(STATUS_TR).map(s => `<option value="${s}">${STATUS_TR[s]}</option>`).join('')}</select></label>
      <div id="allRes"></div></div>
    <div class="card"><h3>Oda yönetimi</h3>
      <form id="roomForm" class="row">
        <label>No<input name="number" required size="5"></label>
        <label>Tip<select name="type"><option>SINGLE</option><option>DOUBLE</option><option>SUITE</option><option>FAMILY</option></select></label>
        <label>Kapasite<input name="capacity" type="number" min="1" max="10" value="2"></label>
        <label>Gecelik ₺<input name="pricePerNight" type="number" min="1" step="0.01" value="1500"></label>
        <label>Açıklama<input name="description"></label>
        <button class="btn">Oda ekle</button>
      </form><div id="roomsAdmin"></div></div>
    <div class="card"><h3>Ödemeler</h3><div id="payments"></div></div>
    <div class="card"><h3>Kullanıcılar</h3><div id="users"></div></div>`;
  document.getElementById('statusFilter').onchange = loadAdminReservations;
  document.getElementById('roomForm').onsubmit = async e => {
    e.preventDefault();
    const f = Object.fromEntries(new FormData(e.target));
    try {
      await api('POST', '/api/v1/rooms', { ...f, capacity: Number(f.capacity), pricePerNight: Number(f.pricePerNight) });
      toast('Oda eklendi'); e.target.reset(); loadAdminRooms();
    } catch (err) { toast(err.message, true); }
  };
  loadStats(); loadAdminReservations(); loadAdminRooms(); loadPayments(); loadUsers();
}

async function loadStats() {
  const s = await api('GET', '/api/v1/reservations/stats');
  document.getElementById('stats').innerHTML = `
    <div><div class="muted">Toplam rezervasyon</div><div class="stat">${s.total}</div></div>
    <div><div class="muted">Gelir (iade düşülmüş)</div><div class="stat">${money(s.confirmedRevenue)}</div></div>
    <div><div class="muted">Toplam iade</div><div class="stat">${money(s.refundedTotal)}</div></div>
    <div><div class="muted">Durumlar</div>${Object.entries(s.byStatus).filter(([, v]) => v > 0).map(([k, v]) => `${badge(k)} ${v}`).join('<br>') || '-'}</div>`;
}

async function loadAdminReservations() {
  const st = document.getElementById('statusFilter').value;
  const list = await api('GET', '/api/v1/reservations' + (st ? '?status=' + st : ''));
  document.getElementById('allRes').innerHTML = `<table><tr><th>#</th><th>Müşteri</th><th>Oda</th><th>Tarih</th><th>Tutar</th><th>Durum</th><th></th></tr>
    ${list.map(r => `<tr><td><a href="#/reservation/${r.id}">${r.id}</a></td><td>${esc(r.userEmail)}</td><td>${esc(r.roomNumber)}</td>
      <td>${r.checkIn} → ${r.checkOut}</td><td>${money(r.totalAmount)}</td><td>${badge(r.status)}</td>
      <td>${r.status === 'CONFIRMED' ? `<button class="btn ok" onclick="completeRes(${r.id})">Çıkış yap</button>` : ''}</td></tr>`).join('')}</table>`;
}

window.completeRes = async id => {
  try { await api('POST', `/api/v1/reservations/${id}/complete`); toast('Konaklama tamamlandı'); loadAdminReservations(); loadStats(); }
  catch (err) { toast(err.message, true); }
};

async function loadAdminRooms() {
  const rooms = await api('GET', '/api/v1/rooms');
  document.getElementById('roomsAdmin').innerHTML = `<table><tr><th>No</th><th>Tip</th><th>Kapasite</th><th>Gecelik</th><th></th></tr>
    ${rooms.map(r => `<tr><td>${esc(r.number)}</td><td>${esc(r.type)}</td><td>${r.capacity}</td><td>${money(r.pricePerNight)}</td>
      <td><button class="btn danger" onclick="deactivateRoom(${r.id})">Satışa kapat</button></td></tr>`).join('')}</table>`;
}

window.deactivateRoom = async id => {
  if (!confirm('Oda satışa kapatılsın mı?')) return;
  try { await api('DELETE', '/api/v1/rooms/' + id); toast('Oda satışa kapatıldı'); loadAdminRooms(); }
  catch (err) { toast(err.message, true); }
};

async function loadPayments() {
  const list = await api('GET', '/api/v1/payments');
  document.getElementById('payments').innerHTML = `<table><tr><th>#</th><th>Rezervasyon</th><th>Tutar</th><th>İade</th><th>Durum</th><th>Sebep</th></tr>
    ${list.map(p => `<tr><td>${p.id}</td><td>${p.reservationId}</td><td>${money(p.amount)}</td><td>${money(p.refundedAmount)}</td>
      <td><span class="badge">${esc(p.status)}</span></td><td>${esc(p.failureReason || '')}</td></tr>`).join('')}</table>`;
}

async function loadUsers() {
  const users = await api('GET', '/api/v1/users');
  document.getElementById('users').innerHTML = `<table><tr><th>#</th><th>Ad</th><th>E-posta</th><th>Rol</th><th></th></tr>
    ${users.map(u => `<tr><td>${u.id}</td><td>${esc(u.fullName)}</td><td>${esc(u.email)}</td><td>${esc(u.role)}</td>
      <td>${u.id !== session.user.id ? `<button class="btn secondary" onclick="toggleRole(${u.id},'${u.role}')">${u.role === 'ADMIN' ? 'CUSTOMER yap' : 'ADMIN yap'}</button>` : ''}</td></tr>`).join('')}</table>`;
}

window.toggleRole = async (id, role) => {
  try { await api('PATCH', `/api/v1/users/${id}/role`, { role: role === 'ADMIN' ? 'CUSTOMER' : 'ADMIN' }); toast('Rol güncellendi'); loadUsers(); }
  catch (err) { toast(err.message, true); }
};

// ------------------------------------------------------------ yönlendirme
async function router() {
  clearTimeout(pollTimer);
  renderNav();
  const hash = location.hash || '#/rooms';
  document.querySelectorAll('nav a').forEach(a => a.classList.toggle('active', hash.startsWith(a.getAttribute('href'))));
  const path = hash.split('?')[0];
  try {
    if (path === '#/login') return loginView();
    if (path === '#/rooms') return roomsView();
    if (path === '#/book') return bookView();
    if (path === '#/reservations') return reservationsView();
    if (path.startsWith('#/reservation/')) return reservationView(path.split('/')[2]);
    if (path === '#/admin') return adminView();
    location.hash = '#/rooms';
  } catch (err) { toast(err.message, true); }
}

document.getElementById('apiBase').textContent = API;
window.addEventListener('hashchange', router);
router();
