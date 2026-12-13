#!/usr/bin/env bash
# Postman koleksiyonunu üretir (okunabilirlik için istekler burada tanımlı). Çıktı: otel-rezervasyon.postman_collection.json
set -e
cd "$(dirname "$0")"
OUT=otel-rezervasyon.postman_collection.json
first=1
# req NAME METHOD PATH AUTH(customer|admin|none) BODY TESTS [PREREQ]
req() {
  local name="$1" method="$2" path="$3" auth="$4" body="$5" tests="$6" pre="${7:-}"
  [ $first -eq 1 ] && first=0 || printf ',\n' >> $OUT
  local hdr='{"key":"Content-Type","value":"application/json"}'
  case $auth in
    customer) hdr="$hdr"',{"key":"Authorization","value":"Bearer {{customerToken}}"}' ;;
    admin) hdr="$hdr"',{"key":"Authorization","value":"Bearer {{adminToken}}"}' ;;
    other) hdr="$hdr"',{"key":"Authorization","value":"Bearer {{otherToken}}"}' ;;
  esac
  local bodyjson=""
  if [ -n "$body" ]; then
    bodyjson=',"body":{"mode":"raw","raw":'"$(printf '%s' "$body" | sed 's/\\/\\\\/g; s/"/\\"/g; s/^/"/; s/$/"/')"'}'
  fi
  local events='[{"listen":"test","script":{"type":"text/javascript","exec":['"$(js "$tests")"']}}'
  if [ -n "$pre" ]; then
    events="$events"',{"listen":"prerequest","script":{"type":"text/javascript","exec":['"$(js "$pre")"']}}'
  fi
  events="$events]"
  cat >> $OUT <<EOF
{"name":"$name","event":$events,"request":{"method":"$method","header":[$hdr]$bodyjson,"url":"{{baseUrl}}$path"}}
EOF
}
# JS satırlarını JSON string dizisine çevirir
js() { printf '%s\n' "$1" | sed 's/\\/\\\\/g; s/"/\\"/g; s/^/"/; s/$/"/' | paste -sd, -; }
folder() { [ $first -eq 1 ] || printf '\n' >> $OUT; printf ']},\n{"name":"%s","item":[\n' "$1" >> $OUT; first=1; }

POLL='const r = pm.response.json();
const target = pm.variables.get("waitFor").split(",");
const n = Number(pm.environment.get("pollCount") || pm.collectionVariables.get("pollCount") || 0);
if (!target.includes(r.status) && n < 30) {
  pm.collectionVariables.set("pollCount", n + 1);
  postman.setNextRequest(pm.info.requestName);
  return;
}
pm.collectionVariables.set("pollCount", 0);'
WAIT='setTimeout(function () {}, 500);'

cat > $OUT <<'EOF'
{"info":{"name":"Otel Rezervasyon - API Testleri","description":"Tüm uç noktalar API Gateway üzerinden test edilir. Asenkron Saga adımları yoklama (polling) ile beklenir.","schema":"https://schema.getpostman.com/json/collection/v2.1.0/collection.json"},
"variable":[{"key":"baseUrl","value":"http://localhost:8080"},{"key":"pollCount","value":"0"}],
"event":[{"listen":"prerequest","script":{"type":"text/javascript","exec":[
"if (!pm.collectionVariables.get('checkIn')) {",
"  const off = 30 + Math.floor(Math.random() * 600);",
"  const d = n => { const x = new Date(); x.setDate(x.getDate() + n); return x.toISOString().slice(0, 10); };",
"  pm.collectionVariables.set('checkIn', d(off)); pm.collectionVariables.set('checkOut', d(off + 2));",
"  pm.collectionVariables.set('soonIn', d(4)); pm.collectionVariables.set('soonOut', d(5));",
"  pm.collectionVariables.set('runId', Date.now().toString()); pm.collectionVariables.set('runIdShort', Date.now().toString().slice(-7));",
"}"]}},
{"listen":"test","script":{"type":"text/javascript","exec":[
"pm.test('Korelasyon ID başlığı döner', () => pm.response.to.have.header('X-Correlation-Id'));",
"if (pm.response.code >= 400) { pm.test('Hata formatı RFC 7807 (code, status, correlationId)', () => { const e = pm.response.json(); pm.expect(e).to.have.property('code'); pm.expect(e).to.have.property('status', pm.response.code); pm.expect(e).to.have.property('correlationId'); }); }"]}}],
"item":[
{"name":"1 - Auth","item":[
EOF

req "Register - yeni müşteri (201)" POST /api/v1/auth/register none '{"email":"test{{runId}}@ornek.com","password":"Sifre123!","fullName":"Test Kullanıcı"}' 'pm.test("201 Created", () => pm.response.to.have.status(201));
const u = pm.response.json();
pm.test("Rol CUSTOMER", () => pm.expect(u.role).to.eql("CUSTOMER"));
pm.collectionVariables.set("newUserId", u.id);'
req "Register - aynı e-posta (409)" POST /api/v1/auth/register none '{"email":"test{{runId}}@ornek.com","password":"Sifre123!","fullName":"Test Kullanıcı"}' 'pm.test("409 Conflict", () => pm.response.to.have.status(409));
pm.test("EMAIL_EXISTS", () => pm.expect(pm.response.json().code).to.eql("EMAIL_EXISTS"));'
req "Register - geçersiz girdi (400)" POST /api/v1/auth/register none '{"email":"gecersiz","password":"1","fullName":""}' 'pm.test("400 Bad Request", () => pm.response.to.have.status(400));
pm.test("Alan hataları listelenir", () => pm.expect(pm.response.json().errors).to.have.property("email"));'
req "Login - müşteri (200)" POST /api/v1/auth/login none '{"email":"musteri@otel.com","password":"Musteri123!"}' 'pm.test("200 OK", () => pm.response.to.have.status(200));
const t = pm.response.json();
pm.test("JWT döner", () => pm.expect(t.accessToken.split(".")).to.have.length(3));
pm.collectionVariables.set("customerToken", t.accessToken);
pm.collectionVariables.set("customerId", t.user.id);'
req "Login - yeni kullanıcı (200)" POST /api/v1/auth/login none '{"email":"test{{runId}}@ornek.com","password":"Sifre123!"}' 'pm.test("200 OK", () => pm.response.to.have.status(200));
pm.collectionVariables.set("otherToken", pm.response.json().accessToken);'
req "Login - yönetici (200)" POST /api/v1/auth/login none '{"email":"admin@otel.com","password":"Admin123!"}' 'pm.test("200 OK", () => pm.response.to.have.status(200));
pm.test("Rol ADMIN", () => pm.expect(pm.response.json().user.role).to.eql("ADMIN"));
pm.collectionVariables.set("adminToken", pm.response.json().accessToken);'
req "Login - yanlış şifre (401)" POST /api/v1/auth/login none '{"email":"musteri@otel.com","password":"yanlis"}' 'pm.test("401 Unauthorized", () => pm.response.to.have.status(401));'
req "Me (200)" GET /api/v1/auth/me customer '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
pm.test("E-posta doğru", () => pm.expect(pm.response.json().email).to.eql("musteri@otel.com"));'
req "Me - token yok (401)" GET /api/v1/auth/me none '' 'pm.test("401 Unauthorized", () => pm.response.to.have.status(401));'
req "Users - müşteri (403)" GET /api/v1/users customer '' 'pm.test("403 Forbidden", () => pm.response.to.have.status(403));'
req "Users - yönetici (200)" GET /api/v1/users admin '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
pm.test("Liste", () => pm.expect(pm.response.json().length).to.be.above(1));'
req "User rolü değiştir - yönetici (200)" PATCH '/api/v1/users/{{newUserId}}/role' admin '{"role":"CUSTOMER"}' 'pm.test("200 OK", () => pm.response.to.have.status(200));'
req "User rolü - geçersiz rol (400)" PATCH '/api/v1/users/{{newUserId}}/role' admin '{"role":"SUPERUSER"}' 'pm.test("400 Bad Request", () => pm.response.to.have.status(400));'
req "User rolü - olmayan kullanıcı (404)" PATCH '/api/v1/users/999999/role' admin '{"role":"ADMIN"}' 'pm.test("404 Not Found", () => pm.response.to.have.status(404));'

folder "2 - Rooms (v1 / v2)"
req "Rooms v1 - liste (200)" GET /api/v1/rooms none '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
const rooms = pm.response.json();
pm.test("v1 alanları (açıklama/müsaitlik yok)", () => { pm.expect(rooms[0]).to.have.property("pricePerNight"); pm.expect(rooms[0]).to.not.have.property("availability"); });
const r = rooms.find(x => x.number === "103");
pm.collectionVariables.set("roomId", r.id);
pm.collectionVariables.set("failRoomId", rooms.find(x => x.number === "102").id);'
req "Rooms v2 - müsaitlik + fiyat (200)" GET '/api/v2/rooms?checkIn={{checkIn}}&checkOut={{checkOut}}&guests=2&page=0&size=10' none '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
const p = pm.response.json();
pm.test("Sayfalama alanları", () => pm.expect(p).to.include.keys("items", "page", "size", "totalItems", "totalPages"));
pm.test("Toplam fiyat 2 gece", () => pm.expect(p.items[0].price.nights).to.eql(2));
pm.test("Kapasite filtresi", () => p.items.forEach(i => pm.expect(i.capacity).to.be.at.least(2)));'
req "Rooms v2 - geçersiz tarih aralığı (400)" GET '/api/v2/rooms?checkIn={{checkOut}}&checkOut={{checkIn}}' none '' 'pm.test("400 Bad Request", () => pm.response.to.have.status(400));
pm.test("INVALID_DATE_RANGE", () => pm.expect(pm.response.json().code).to.eql("INVALID_DATE_RANGE"));'
req "Room detay (200)" GET '/api/v1/rooms/{{roomId}}' none '' 'pm.test("200 OK", () => pm.response.to.have.status(200));'
req "Room detay - yok (404)" GET /api/v1/rooms/999999 none '' 'pm.test("404 Not Found", () => pm.response.to.have.status(404));'
req "Room quote (200)" GET '/api/v1/rooms/{{roomId}}/quote?checkIn={{checkIn}}&checkOut={{checkOut}}' none '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
pm.test("Müsait", () => pm.expect(pm.response.json().available).to.be.true);'
req "Room ekle - token yok (401)" POST /api/v1/rooms none '{"number":"X1","type":"SINGLE","capacity":1,"pricePerNight":1000}' 'pm.test("401 Unauthorized", () => pm.response.to.have.status(401));'
req "Room ekle - müşteri (403)" POST /api/v1/rooms customer '{"number":"X1","type":"SINGLE","capacity":1,"pricePerNight":1000}' 'pm.test("403 Forbidden", () => pm.response.to.have.status(403));'
req "Room ekle - yönetici (201)" POST /api/v1/rooms admin '{"number":"T{{runIdShort}}","type":"DOUBLE","capacity":2,"pricePerNight":1500,"description":"Test odası"}' 'pm.test("201 Created", () => pm.response.to.have.status(201));
pm.collectionVariables.set("newRoomId", pm.response.json().id);'
req "Room ekle - geçersiz (400)" POST /api/v1/rooms admin '{"number":"","type":"SINGLE","capacity":0,"pricePerNight":0}' 'pm.test("400 Bad Request", () => pm.response.to.have.status(400));'
req "Room güncelle - yönetici (200)" PUT '/api/v1/rooms/{{newRoomId}}' admin '{"number":"U{{runIdShort}}","type":"SUITE","capacity":3,"pricePerNight":2500,"description":"Güncellendi"}' 'pm.test("200 OK", () => pm.response.to.have.status(200));
pm.test("Tip güncellendi", () => pm.expect(pm.response.json().type).to.eql("SUITE"));'
req "Room doluluk - yönetici (200)" GET '/api/v1/rooms/{{roomId}}/occupancy?from={{checkIn}}&to={{checkOut}}' admin '' 'pm.test("200 OK", () => pm.response.to.have.status(200));'
req "Room satışa kapat - yönetici (204)" DELETE '/api/v1/rooms/{{newRoomId}}' admin '' 'pm.test("204 No Content", () => pm.response.to.have.status(204));'

folder "3 - Reservations (Saga)"
req "Rezervasyon - token yok (401)" POST /api/v1/reservations none '{"roomId":{{roomId}},"checkIn":"{{checkIn}}","checkOut":"{{checkOut}}","guests":2,"cardNumber":"4111111111111111"}' 'pm.test("401 Unauthorized", () => pm.response.to.have.status(401));'
req "Rezervasyon - geçersiz tarih (400)" POST /api/v1/reservations customer '{"roomId":{{roomId}},"checkIn":"{{checkOut}}","checkOut":"{{checkIn}}","guests":2,"cardNumber":"4111111111111111"}' 'pm.test("400 Bad Request", () => pm.response.to.have.status(400));'
req "Rezervasyon - geçersiz kart (400)" POST /api/v1/reservations customer '{"roomId":{{roomId}},"checkIn":"{{checkIn}}","checkOut":"{{checkOut}}","guests":2,"cardNumber":"123"}' 'pm.test("400 Bad Request", () => pm.response.to.have.status(400));
pm.test("cardNumber alan hatası", () => pm.expect(pm.response.json().errors).to.have.property("cardNumber"));'
req "Rezervasyon - kapasite aşımı (400)" POST /api/v1/reservations customer '{"roomId":{{roomId}},"checkIn":"{{checkIn}}","checkOut":"{{checkOut}}","guests":5,"cardNumber":"4111111111111111"}' 'pm.test("400 Bad Request", () => pm.response.to.have.status(400));
pm.test("CAPACITY_EXCEEDED", () => pm.expect(pm.response.json().code).to.eql("CAPACITY_EXCEEDED"));'
req "Rezervasyon - olmayan oda (404)" POST /api/v1/reservations customer '{"roomId":999999,"checkIn":"{{checkIn}}","checkOut":"{{checkOut}}","guests":1,"cardNumber":"4111111111111111"}' 'pm.test("404 Not Found", () => pm.response.to.have.status(404));'
req "Rezervasyon oluştur - başarılı (202)" POST /api/v1/reservations customer '{"roomId":{{roomId}},"checkIn":"{{checkIn}}","checkOut":"{{checkOut}}","guests":2,"cardNumber":"4111111111111111"}' 'pm.test("202 Accepted", () => pm.response.to.have.status(202));
pm.test("Location başlığı", () => pm.response.to.have.header("Location"));
const r = pm.response.json();
pm.test("Başlangıç durumu PENDING", () => pm.expect(r.status).to.be.oneOf(["PENDING", "ROOM_HELD", "CONFIRMED"]));
pm.collectionVariables.set("resId", r.id);'
req "Saga bekle - CONFIRMED" GET '/api/v1/reservations/{{resId}}' customer '' "$POLL"'
pm.test("Durum CONFIRMED", () => pm.expect(r.status).to.eql("CONFIRMED"));
pm.test("Ödeme ID atanmış", () => pm.expect(r.paymentId).to.be.a("number"));
pm.test("Saga adımları kayıtlı", () => pm.expect(r.events.map(e => e.step)).to.include.members(["ROOM_HOLD", "PAYMENT", "RESERVATION_CONFIRMED"]));' 'pm.variables.set("waitFor", "CONFIRMED,REJECTED,PAYMENT_FAILED");
'"$WAIT"
req "Rezervasyon - aynı tarih çakışması (409)" POST /api/v1/reservations customer '{"roomId":{{roomId}},"checkIn":"{{checkIn}}","checkOut":"{{checkOut}}","guests":1,"cardNumber":"4111111111111111"}' 'pm.test("409 Conflict", () => pm.response.to.have.status(409));
pm.test("ROOM_NOT_AVAILABLE", () => pm.expect(pm.response.json().code).to.eql("ROOM_NOT_AVAILABLE"));'
req "Rezervasyon - başka kullanıcı erişimi (403)" GET '/api/v1/reservations/{{resId}}' other '' 'pm.test("403 Forbidden", () => pm.response.to.have.status(403));'
req "Rezervasyon - yok (404)" GET /api/v1/reservations/999999 customer '' 'pm.test("404 Not Found", () => pm.response.to.have.status(404));'
req "Rezervasyon - ödeme reddedilecek kart (202)" POST /api/v1/reservations customer '{"roomId":{{failRoomId}},"checkIn":"{{checkIn}}","checkOut":"{{checkOut}}","guests":2,"cardNumber":"4000000000000002"}' 'pm.test("202 Accepted", () => pm.response.to.have.status(202));
pm.collectionVariables.set("failResId", pm.response.json().id);'
req "Saga bekle - PAYMENT_FAILED + telafi" GET '/api/v1/reservations/{{failResId}}' customer '' "$POLL"'
pm.test("Durum PAYMENT_FAILED", () => pm.expect(r.status).to.eql("PAYMENT_FAILED"));
pm.test("Hata sebebi", () => pm.expect(r.failureReason).to.include("reddedildi"));
pm.test("Telafi adımı çalıştı", () => pm.expect(r.events.map(e => e.step)).to.include("COMPENSATION_ROOM_RELEASE"));' 'pm.variables.set("waitFor", "CONFIRMED,REJECTED,PAYMENT_FAILED");
'"$WAIT"
req "Telafi sonrası oda tekrar müsait (200)" GET '/api/v1/rooms/{{failRoomId}}/quote?checkIn={{checkIn}}&checkOut={{checkOut}}' none '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
pm.test("Oda serbest bırakıldı (available=true)", () => pm.expect(pm.response.json().available).to.be.true);' "$WAIT"
req "Rezervasyonlarım (200)" GET /api/v1/reservations customer '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
const ids = pm.response.json().map(r => r.id);
pm.test("Oluşturulan rezervasyonlar listede", () => pm.expect(ids).to.include.members([Number(pm.collectionVariables.get("resId")), Number(pm.collectionVariables.get("failResId"))]));'
req "Rezervasyon filtre - status (200)" GET '/api/v1/reservations?status=CONFIRMED' admin '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
pm.test("Yalnızca CONFIRMED", () => pm.response.json().forEach(r => pm.expect(r.status).to.eql("CONFIRMED")));'
req "Başarısız rezervasyon iptal edilemez (409)" POST '/api/v1/reservations/{{failResId}}/cancel' customer '' 'pm.test("409 Conflict", () => pm.response.to.have.status(409));
pm.test("INVALID_STATE", () => pm.expect(pm.response.json().code).to.eql("INVALID_STATE"));'
req "Tamamla - müşteri (403)" POST '/api/v1/reservations/{{resId}}/complete' customer '' 'pm.test("403 Forbidden", () => pm.response.to.have.status(403));'
req "İptal - %100 iade (202)" POST '/api/v1/reservations/{{resId}}/cancel' customer '' 'pm.test("202 Accepted", () => pm.response.to.have.status(202));
const c = pm.response.json();
pm.test("Girişe 7+ gün: %100 iade", () => { pm.expect(c.refundRate).to.eql(100); pm.expect(c.refundAmount).to.eql(c.totalAmount); });'
req "Saga bekle - CANCELLED" GET '/api/v1/reservations/{{resId}}' customer '' "$POLL"'
pm.test("Durum CANCELLED", () => pm.expect(r.status).to.eql("CANCELLED"));
pm.test("İade adımı ve oda serbest", () => pm.expect(r.events.map(e => e.step)).to.include.members(["REFUND_CALCULATED", "REFUND", "ROOM_RELEASE"]));' 'pm.variables.set("waitFor", "CANCELLED,CONFIRMED");
'"$WAIT"
req "İptal edilmiş tekrar iptal (409)" POST '/api/v1/reservations/{{resId}}/cancel' customer '' 'pm.test("409 Conflict", () => pm.response.to.have.status(409));'
req "Kısa vadeli rezervasyon (202)" POST /api/v1/reservations customer '{"roomId":{{roomId}},"checkIn":"{{soonIn}}","checkOut":"{{soonOut}}","guests":1,"cardNumber":"4111111111111111"}' 'pm.test("202 veya 409 (oda doluysa)", () => pm.expect(pm.response.code).to.be.oneOf([202, 409]));
if (pm.response.code === 202) { pm.collectionVariables.set("soonResId", pm.response.json().id); } else { pm.collectionVariables.unset("soonResId"); postman.setNextRequest("Stats - yönetici (200)"); }'
req "Saga bekle - kısa vadeli CONFIRMED" GET '/api/v1/reservations/{{soonResId}}' customer '' "$POLL"'
pm.test("Durum CONFIRMED", () => pm.expect(r.status).to.eql("CONFIRMED"));' 'pm.variables.set("waitFor", "CONFIRMED,REJECTED,PAYMENT_FAILED");
'"$WAIT"
req "İptal - 4 gün kala %50 kısmi iade (202)" POST '/api/v1/reservations/{{soonResId}}/cancel' customer '' 'pm.test("202 Accepted", () => pm.response.to.have.status(202));
const c = pm.response.json();
pm.test("%50 kısmi iade", () => { pm.expect(c.refundRate).to.eql(50); pm.expect(c.refundAmount).to.eql(c.totalAmount / 2); });'
req "Stats - yönetici (200)" GET /api/v1/reservations/stats admin '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
pm.test("Durum dağılımı", () => pm.expect(pm.response.json().byStatus).to.have.property("CANCELLED"));'
req "Stats - müşteri (403)" GET /api/v1/reservations/stats customer '' 'pm.test("403 Forbidden", () => pm.response.to.have.status(403));'
req "Tamamlanacak rezervasyon (202)" POST /api/v1/reservations customer '{"roomId":{{roomId}},"checkIn":"{{checkIn}}","checkOut":"{{checkOut}}","guests":2,"cardNumber":"4111111111111111"}' 'pm.test("202 Accepted (iptal sonrası oda tekrar satılabilir)", () => pm.response.to.have.status(202));
pm.collectionVariables.set("resId2", pm.response.json().id);' "$WAIT"
req "Saga bekle - CONFIRMED (2)" GET '/api/v1/reservations/{{resId2}}' customer '' "$POLL"'
pm.test("Durum CONFIRMED", () => pm.expect(r.status).to.eql("CONFIRMED"));' 'pm.variables.set("waitFor", "CONFIRMED,REJECTED,PAYMENT_FAILED");
'"$WAIT"
req "Tamamla (check-out) - yönetici (200)" POST '/api/v1/reservations/{{resId2}}/complete' admin '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
pm.test("Durum COMPLETED", () => pm.expect(pm.response.json().status).to.eql("COMPLETED"));'

folder "4 - Payments"
req "Ödemelerim (200)" GET /api/v1/payments customer '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
const p = pm.response.json();
pm.test("Müşteri yalnızca kendi ödemelerini görür", () => p.forEach(x => pm.expect(x.userId).to.eql(Number(pm.collectionVariables.get("customerId")))));'
req "Ödeme - rezervasyona göre, iade edildi (200)" GET '/api/v1/payments/by-reservation/{{resId}}' customer '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
const p = pm.response.json();
pm.test("Tam iade: REFUNDED", () => pm.expect(p.status).to.eql("REFUNDED"));
pm.collectionVariables.set("paymentId", p.id);'
req "Ödeme - başarısız kayıt (200)" GET '/api/v1/payments/by-reservation/{{failResId}}' customer '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
pm.test("FAILED", () => pm.expect(pm.response.json().status).to.eql("FAILED"));'
req "Ödeme detay (200)" GET '/api/v1/payments/{{paymentId}}' customer '' 'pm.test("200 OK", () => pm.response.to.have.status(200));'
req "Ödeme detay - başka kullanıcı (403)" GET '/api/v1/payments/{{paymentId}}' other '' 'pm.test("403 Forbidden", () => pm.response.to.have.status(403));'
req "Ödeme - yok (404)" GET /api/v1/payments/999999 admin '' 'pm.test("404 Not Found", () => pm.response.to.have.status(404));'
req "Ödemeler - token yok (401)" GET /api/v1/payments none '' 'pm.test("401 Unauthorized", () => pm.response.to.have.status(401));'

folder "5 - Refund function (serverless)"
req "İptal politikası (200)" GET /api/v1/refunds/policy none '' 'pm.test("200 OK", () => pm.response.to.have.status(200));
pm.test("3 kademe", () => pm.expect(pm.response.json()).to.have.length(3));'
req "İade hesapla - %50 (200)" POST /api/v1/refunds/calculate customer '{"totalAmount":3000,"checkIn":"{{soonIn}}"}' 'pm.test("200 OK", () => pm.response.to.have.status(200));
const r = pm.response.json();
pm.test("4 gün kala %50", () => { pm.expect(r.refundRate).to.eql(50); pm.expect(r.refundAmount).to.eql(1500); });'
req "İade hesapla - token yok (401)" POST /api/v1/refunds/calculate none '{"totalAmount":3000,"checkIn":"{{soonIn}}"}' 'pm.test("401 Unauthorized", () => pm.response.to.have.status(401));'

printf '\n]}\n]}\n' >> $OUT
echo "Oluşturuldu: $OUT"
