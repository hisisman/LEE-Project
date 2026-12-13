# Pansiyon / Otel Rezervasyon Sistemi

BSM 514 Servise Dayalı Yazılım Tasarımı dönem projesi (Konu 8: tarih aralığı çakışmaları ve iptal politikasına göre kısmi iade).

Sistem bağımsız servislerden oluşur; tüm istekler tek bir **API Gateway** üzerinden geçer. Rezervasyon iş akışı **RabbitMQ** üzerinden asenkron yürüyen bir **Saga** ile yönetilir. Ödeme başarısız olursa tutulan oda geceleri **telafi (compensation)** adımıyla serbest bırakılır. İptalde iade tutarı **serverless** bir fonksiyon ile hesaplanır.

## Mimari

| Bileşen | Port | Sorumluluk | Veri |
|---|---|---|---|
| `api-gateway` | **8080** | Yönlendirme, JWT doğrulama, korelasyon ID, CORS | – |
| `auth-service` | 8081 | Kayıt, giriş, JWT üretimi, roller (CUSTOMER / ADMIN) | `auth_db` (users) |
| `room-service` | 8082 | Oda kataloğu, gece bazlı doluluk, çakışma kontrolü, **v1/v2** oda listesi | `room_db` (rooms, room_nights) |
| `reservation-service` | 8083 | Rezervasyon durum makinesi, **Saga orkestratörü** | `reservation_db` (reservations, saga_events) |
| `payment-service` | 8084 | Simüle ödeme ve iade (idempotent) | `payment_db` (payments) |
| `refund-function` | 8085 | **Serverless** iade hesaplama (Spring Cloud Function, AWS Lambda uyumlu) | durumsuz |
| RabbitMQ | 5672 / 15672 | Asenkron komut ve olaylar (`otel.exchange`) | – |
| Loki + Grafana | 3100 / **3001** | Merkezi loglama (korelasyon ID ile arama) | – |
| Swagger UI | **8090** | OpenAPI sözleşmeleri (`api-specs/`) | – |
| Web arayüzü (nginx) | **3000** | Sade HTML/JS; yalnızca gateway'e istek atar | – |

Diyagramlar `docs/diagrams/` klasöründedir (kullanım durumu, durum, mimari, Saga sekans diyagramları).

### Saga akışı

```
POST /reservations ─► PENDING ──room.hold──► room-service
                                  ◄─room.hold.result─┤
         başarısız ─► REJECTED                       │ başarılı
                        ROOM_HELD ──payment.charge──► payment-service
                                  ◄─payment.result───┤
         başarılı  ─► CONFIRMED                      │ başarısız
                        TELAFİ: room.release ─► room-service (geceleri sil)
                        ─► PAYMENT_FAILED
```

İptal: `CONFIRMED → CANCELLATION_PENDING` (refund-function senkron çağrılır) → `payment.refund` → `room.release` → `CANCELLED`.

İptal politikası: girişe **≥7 gün %100**, **3–6 gün %50**, **<3 gün %0** iade.

## Kurulum ve çalıştırma

Gereksinim: Docker Desktop (Docker Compose v2). Java veya Maven kurulu olması gerekmez; derleme Docker içinde yapılır.

```bash
git clone <repo-url>
cd LEE-Project
docker compose up -d --build        # tek komut; ilk derleme birkaç dakika sürer
docker compose ps                    # tüm servisler "healthy" olmalı
```

| Adres | Açıklama |
|---|---|
| http://localhost:3000 | Web arayüzü |
| http://localhost:8080 | API Gateway |
| http://localhost:8090 | Swagger UI (tüm servislerin OpenAPI tanımları) |
| http://localhost:15672 | RabbitMQ yönetim paneli (guest / guest) |
| http://localhost:3001 | Grafana → Explore → Loki: `{app=~".+"} \|= "<korelasyon-id>"` |

Demo kullanıcılar:

| Rol | E-posta | Şifre |
|---|---|---|
| ADMIN | admin@otel.com | Admin123! |
| CUSTOMER | musteri@otel.com | Musteri123! |

Test kartları: `4111111111111111` başarılı ödeme, `4000000000000002` her zaman reddedilir (telafi senaryosu).

Durdurmak için: `docker compose down` (verileri de silmek için `-v`).

## Testler

```bash
# Birim testleri (Docker içinde Maven)
docker run --rm -v "$PWD:/src" -w /src maven:3.9-eclipse-temurin-21 mvn -B verify

# Postman koleksiyonu (sistem çalışırken), 65 istek / ~195 doğrulama
bash postman/run-tests.sh
```

Koleksiyon `postman/otel-rezervasyon.postman_collection.json` dosyasındadır; Postman'e içe aktarılıp `baseUrl=http://localhost:8080` ile de çalıştırılabilir. `postman/gen.sh` koleksiyonu üretir.

GitHub Actions (`.github/workflows/ci.yml`) her push'ta birim testlerini çalıştırır, ardından sistemi Docker Compose ile ayağa kaldırıp Postman koleksiyonunu Newman ile koşturur.

## API özeti

| Metot | Yol | Yetki |
|---|---|---|
| POST | `/api/v1/auth/register`, `/api/v1/auth/login` | herkes |
| GET | `/api/v1/auth/me` | giriş yapmış |
| GET, PATCH | `/api/v1/users`, `/api/v1/users/{id}/role` | ADMIN |
| GET | `/api/v1/rooms`, `/api/v1/rooms/{id}`, `/api/v1/rooms/{id}/quote` | herkes |
| GET | `/api/v2/rooms?checkIn&checkOut&guests&page&size` | herkes (**v2**) |
| POST, PUT, DELETE | `/api/v1/rooms[/{id}]`, GET `/api/v1/rooms/{id}/occupancy` | ADMIN |
| POST | `/api/v1/reservations` → **202 Accepted** | CUSTOMER, ADMIN |
| GET | `/api/v1/reservations[?status]`, `/api/v1/reservations/{id}` | sahibi / ADMIN |
| POST | `/api/v1/reservations/{id}/cancel` → 202 | sahibi / ADMIN |
| POST | `/api/v1/reservations/{id}/complete`, GET `/api/v1/reservations/stats` | ADMIN |
| GET | `/api/v1/payments`, `/api/v1/payments/{id}`, `/api/v1/payments/by-reservation/{id}` | sahibi / ADMIN |
| GET | `/api/v1/refunds/policy` | herkes |
| POST | `/api/v1/refunds/calculate` (serverless) | giriş yapmış |

Hatalar tüm servislerde RFC 7807 formatındadır (`application/problem+json`): `type, title, status, detail, instance, code, correlationId, timestamp, errors`.

## Proje yapısı

```
api-specs/            OpenAPI 3 sözleşmeleri (kodlamadan önce yazıldı)
common/               Ortak kütüphane: JWT doğrulama, korelasyon ID, hata formatı, mesaj sözleşmeleri
auth-service/ room-service/ reservation-service/ payment-service/
refund-function/      Serverless fonksiyon
api-gateway/          Spring Cloud Gateway
frontend/             Web arayüzü (HTML/CSS/JS)
postman/              Test koleksiyonu
docs/diagrams/        PlantUML kaynakları ve PNG çıktıları
infra/                Grafana yapılandırması
docker-compose.yml    Tek komutla dağıtım
```

## Serverless fonksiyon

`refund-function` iş mantığını durumsuz `java.util.function.Function` bean'i olarak tanımlar (Spring Cloud Function). Docker Compose ortamında `spring-cloud-function-web` ile HTTP'den çağrılır. Aynı jar, handler olarak `org.springframework.cloud.function.adapter.aws.FunctionInvoker` verilerek AWS Lambda'ya dağıtılabilir (`spring.cloud.function.definition=calculateRefund`).

## Teknolojiler

Java 21, Spring Boot 3.5, Spring Cloud 2025.0 (Gateway, Function), Spring Security (OAuth2 Resource Server, HS256 JWT), Spring Data JPA, PostgreSQL 16, RabbitMQ 4, Loki + Grafana, Docker Compose, Postman / Newman, GitHub Actions.

## Ekran görüntüleri ve rapor

Arayüz ekran görüntüleri `docs/screenshots/`, proje raporu `docs/rapor/` klasöründedir.

| Başarılı Saga | Ödeme hatası → telafi | Yönetim paneli |
|---|---|---|
| ![](docs/screenshots/04-saga-onaylandi.png) | ![](docs/screenshots/05-saga-telafi.png) | ![](docs/screenshots/11-yonetim-paneli.png) |
