#!/usr/bin/env bash
# VocabLearn - sıfır bir cihazda tam kurulum scripti.
#
# Ne yapar:
#   1) vocablearn-backend ve vocablearn-frontend repolarını GitHub'dan klonlar
#      (yan yana klasörlere: ./vocablearn/backend, ./vocablearn/frontend)
#   2) backend/.env dosyasını .env.example'dan oluşturur (yoksa) ve
#      JWT_SECRET boşsa otomatik üretir.
#   3) Postgres container'ını ayağa kaldırır, sağlıklı olmasını bekler.
#   4) Veritabanı boşsa VE backend/db-backup/vocablearn_backup.sql.gz elden
#      kopyalanmışsa (bu dosya repoya dahil DEĞİLDİR -- gerçek kullanıcı
#      verisi içerdiği için asla git'e girmez) onu restore eder. Yoksa
#      backend kendi seeder'larıyla (parça/bağlaç/modal/quiz içeriği)
#      zaten dolu bir veritabanıyla açılır.
#   5) backend + frontend image'larını build edip ayağa kaldırır.
#
# Kullanım:
#   ./setup.sh
#
# Gereksinimler: git, docker, docker compose (v2 plugin).

set -euo pipefail

BACKEND_REPO="https://github.com/emirtalhakose0571-alt/vocablearn-backend.git"
FRONTEND_REPO="https://github.com/emirtalhakose0571-alt/vocablearn-frontend.git"
INSTALL_DIR="${VOCABLEARN_INSTALL_DIR:-$PWD/vocablearn}"

log() { printf '\n\033[1;34m==> %s\033[0m\n' "$1"; }
die() { printf '\n\033[1;31mHATA: %s\033[0m\n' "$1" >&2; exit 1; }

command -v git >/dev/null 2>&1 || die "git bulunamadı. Önce git kurun."
command -v docker >/dev/null 2>&1 || die "docker bulunamadı. Önce Docker kurun."
command -v openssl >/dev/null 2>&1 || die "openssl bulunamadı (JWT_SECRET üretimi için gerekli)."
docker compose version >/dev/null 2>&1 || die "'docker compose' (v2 plugin) bulunamadı."

log "Kurulum klasörü: $INSTALL_DIR"
mkdir -p "$INSTALL_DIR"
cd "$INSTALL_DIR"

if [ -d backend/.git ]; then
  log "backend zaten klonlanmış, güncelleniyor (git pull)"
  git -C backend pull --ff-only
else
  log "backend klonlanıyor"
  git clone -b modular "$BACKEND_REPO" backend
fi

if [ -d frontend/.git ]; then
  log "frontend zaten klonlanmış, güncelleniyor (git pull)"
  git -C frontend pull --ff-only
else
  log "frontend klonlanıyor"
  git clone -b modular "$FRONTEND_REPO" frontend
fi

cd backend

if [ ! -f .env ]; then
  log ".env dosyası oluşturuluyor (.env.example'dan)"
  cp .env.example .env
fi

if ! grep -q '^JWT_SECRET=.\+' .env; then
  log "JWT_SECRET boş -- rastgele, gerçek bir secret üretiliyor"
  NEW_JWT_SECRET="$(openssl rand -base64 48)"
  if grep -q '^JWT_SECRET=' .env; then
    sed -i.bak "s|^JWT_SECRET=.*|JWT_SECRET=$NEW_JWT_SECRET|" .env && rm -f .env.bak
  else
    echo "JWT_SECRET=$NEW_JWT_SECRET" >> .env
  fi
fi

log "Postgres ayağa kaldırılıyor"
docker compose up -d postgres

log "Postgres'in sağlıklı olması bekleniyor"
for i in $(seq 1 30); do
  status="$(docker inspect -f '{{.State.Health.Status}}' vocablearn-postgres 2>/dev/null || echo starting)"
  [ "$status" = "healthy" ] && break
  sleep 2
done
[ "$status" = "healthy" ] || die "Postgres 60sn içinde sağlıklı olmadı. 'docker logs vocablearn-postgres' kontrol edin."

DUMP_FILE="db-backup/vocablearn_backup.sql.gz"
TABLE_COUNT="$(docker exec vocablearn-postgres psql -U vocablearn -d vocablearn -tAc \
  "SELECT count(*) FROM information_schema.tables WHERE table_schema='public'" 2>/dev/null || echo 0)"

if [ "$TABLE_COUNT" -eq 0 ] 2>/dev/null && [ -f "$DUMP_FILE" ]; then
  log "Veritabanı boş -- yedek restore ediliyor ($DUMP_FILE)"
  gunzip -c "$DUMP_FILE" | docker exec -i vocablearn-postgres psql -U vocablearn -d vocablearn
else
  log "Veritabanında zaten $TABLE_COUNT tablo var veya yedek dosyası yok -- restore atlanıyor"
  log "(Backend ilk açılışta Flyway migration + seed verisiyle kendi şemasını zaten kurar.)"
fi

log "backend + frontend build edilip ayağa kaldırılıyor (ilk build birkaç dakika sürebilir)"
docker compose up -d --build backend frontend

log "Tamamlandı!"
echo "  Frontend : http://localhost:3000"
echo "  Backend  : http://localhost:8080"
echo "  Swagger  : http://localhost:8080/swagger-ui.html"
echo
echo "Durumu izlemek için: docker compose -f \"$INSTALL_DIR/backend/docker-compose.yml\" logs -f"
