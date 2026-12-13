#!/usr/bin/env bash
# Çalışan sisteme (docker compose up) karşı Postman koleksiyonunu Newman ile çalıştırır.
set -e
cd "$(dirname "$0")"
docker run --rm --network otel-rezervasyon_default -v "$PWD:/etc/newman" postman/newman:6-alpine \
  run otel-rezervasyon.postman_collection.json --env-var baseUrl=http://api-gateway:8080
