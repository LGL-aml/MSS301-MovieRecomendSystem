#!/usr/bin/env sh
set -eu

SEARCH_API="${SEARCH_API:-http://localhost:8081}"
CASES_FILE="${CASES_FILE:-$(dirname "$0")/relevance-smoke.json}"

command -v curl >/dev/null 2>&1 || { echo "curl is required" >&2; exit 2; }
command -v jq >/dev/null 2>&1 || { echo "jq is required" >&2; exit 2; }

total=$(jq 'length' "$CASES_FILE")
passed=0
result_file=$(mktemp)
trap 'rm -f "$result_file"' EXIT

jq -c '.[]' "$CASES_FILE" | while IFS= read -r test_case; do
  query=$(printf '%s' "$test_case" | jq -r '.query')
  relevant=$(printf '%s' "$test_case" | jq -c '.relevant')
  response=$(curl -fsSG "$SEARCH_API/api/movies/search/suggestions" \
    --data-urlencode "q=$query" --data-urlencode "limit=10")
  returned=$(printf '%s' "$response" | jq -c '[.data[].slug]')
  hits=$(jq -n --argjson expected "$relevant" --argjson actual "$returned" \
    '$expected | map(select(. as $item | $actual | index($item))) | length')
  expected_count=$(printf '%s' "$relevant" | jq 'length')
  if [ "$hits" -gt 0 ]; then
    result="PASS"
  else
    result="FAIL"
  fi
  printf '%s query="%s" hits=%s/%s returned=%s\n' \
    "$result" "$query" "$hits" "$expected_count" "$returned"
done | tee "$result_file"

passed=$(grep -c '^PASS ' "$result_file" || true)
printf 'summary: %s/%s cases returned at least one judged relevant result in top 10\n' "$passed" "$total"
[ "$passed" -eq "$total" ]
