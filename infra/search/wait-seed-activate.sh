#!/usr/bin/env sh
set -eu

SYNC_RUN_ID="${SYNC_RUN_ID:-5fa4011a-fb0e-4c02-998f-ba59901032ef}"
SEARCH_API="${SEARCH_API:-http://127.0.0.1:8081}"
METARANK_API="${METARANK_API:-http://127.0.0.1:8084}"
ROOT_DIR=$(CDPATH= cd -- "$(dirname "$0")/../.." && pwd)

cd "$ROOT_DIR"

while :; do
  row=$(docker exec postgres psql -U root -d moviedb -Atc \
    "select status||'|'||current_page||'|'||total_pages||'|'||items_processed||'|'||items_failed from api_sync_runs where id='${SYNC_RUN_ID}'")
  status=$(printf '%s' "$row" | cut -d'|' -f1)
  active=$(docker exec postgres psql -U root -d moviedb -Atc \
    "select count(*) from api_sync_runs where status in ('RUNNING','QUEUED')")
  printf 'movie-sync %s active=%s\n' "$row" "$active"
  if [ "$active" = "0" ]; then
    case "$status" in
      SUCCESS|PARTIAL_SUCCESS) break ;;
      *) printf 'movie sync ended in unsafe terminal state: %s\n' "$status" >&2; exit 3 ;;
    esac
  fi
  sleep 30
done

while :; do
  pending=$(docker exec postgres psql -U root -d moviedb -Atc \
    "select count(*) from movie_search_outbox where published_at is null")
  printf 'search-outbox pending=%s\n' "$pending"
  [ "$pending" = "0" ] && break
  sleep 5
done

docker compose up -d metarank
until curl -fsS "$METARANK_API/metrics" >/dev/null; do
  printf 'waiting for Metarank API\n'
  sleep 5
done

model_keys=$(docker exec redis redis-cli -n 11 DBSIZE)
if [ "$model_keys" = "0" ]; then
  python3 infra/search/generate-synthetic-search-data.py \
    --sessions "${SYNTHETIC_SESSIONS:-1800}" \
    --metarank-url "$METARANK_API"

  train_result="$ROOT_DIR/infra/metarank/data/train-result.json"
  train_attempt=1
  while :; do
    if curl -fsS -X POST "$METARANK_API/train/search" -o "$train_result" \
        && jq -e '.features | length > 0' "$train_result" >/dev/null; then
      printf 'Metarank model trained with %s feature groups\n' "$(jq -r '.features | length' "$train_result")"
      break
    fi
    [ "$train_attempt" -ge 5 ] && { printf 'Metarank training did not produce a model\n' >&2; exit 4; }
    train_attempt=$((train_attempt + 1))
    printf 'Metarank training not ready; retry %s/5 in 60s\n' "$train_attempt"
    sleep 60
  done
else
  printf 'reusing trained Metarank model from Redis DB 11 (%s keys)\n' "$model_keys"
fi

# This is the first application image mutation in this workflow. It is only
# reached after the movie fetch queue and search outbox are both drained.
docker compose build core-service
SEARCH_METARANK_ENABLED=true SEARCH_SEMANTIC_ENABLED=true \
  docker compose up -d --force-recreate core-service
docker compose restart prometheus

until curl -fsS "$SEARCH_API/actuator/health" | jq -e '.status == "UP"' >/dev/null; do
  printf 'waiting for rebuilt core-service\n'
  sleep 10
done

meili_key=$(docker inspect meilisearch --format '{{range .Config.Env}}{{println .}}{{end}}' \
  | sed -n 's/^MEILI_MASTER_KEY=//p' | head -n 1)
while :; do
  active_tasks=$(curl -fsS -H "Authorization: Bearer $meili_key" \
    'http://127.0.0.1:7700/tasks?statuses=enqueued,processing&limit=1' | jq -r '.total')
  printf 'meilisearch active-tasks=%s\n' "$active_tasks"
  [ "$active_tasks" = "0" ] && break
  sleep 15
done

relevance_result="$ROOT_DIR/infra/metarank/data/hybrid-relevance-result.json"
python3 infra/search/evaluate-relevance.py --api "$SEARCH_API" --k 10 --min-recall 0.70 \
  > "$relevance_result"
cat "$relevance_result"

printf 'P1/P2 activation completed\n'
