#!/usr/bin/env bash
# End-to-end smoke test of the full stack, through the gateway only.
#
# Run it after `docker compose up -d --build` (the CI job `e2e` does exactly that).
# Needs: bash, curl, jq. Every run registers a fresh user, so it can be repeated.
#
#   BASE_URL       gateway address               (default http://localhost:8080)
#   SMOKE_TIMEOUT  seconds to wait for each step (default 120)
#
# Field names follow the frozen contracts in docs/next/hubs-route-buying-brief.md and
# docs/next/round-6-brief.md (delivery, sale, weekly schedule) and docs/next/round-7-brief.md
# (operations). The fleet steps expect a delivery time of a few seconds (CI sets app.fleet.delivery.*
# through FLEET_DELIVERY_* in .env). The operations steps expect a fast world (CI sets WORLD_SPEED=2880,
# a game day in 30 s) and a short settlement interval (OPERATIONS_SETTLEMENT_INTERVAL=PT2S).
#
# With a fast world a flown game day can be settled whenever an aircraft is assigned, so every cash
# check after the first assignment adds the net of the wallet's "flights" category (cash-flow summary,
# ADR 0025) to the expected balance.
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
TIMEOUT="${SMOKE_TIMEOUT:-120}"

TOKEN=""
STATUS=""
BODY=""
STEP="start"

# ---------------------------------------------------------------- helpers

step() {
  STEP="$1"
  echo
  echo "=== ${STEP}"
}

# fail REASON: print the step, the reason and the last response, then stop.
fail() {
  {
    echo
    echo "FAILED in step: ${STEP}"
    echo "Reason: $1"
    echo "Last HTTP status: ${STATUS:-none}"
    echo "Last response body:"
    echo "${BODY:-<empty>}"
  } >&2
  exit 1
}

# api METHOD PATH [JSON_BODY]: one call through the gateway. Sets STATUS and BODY.
api() {
  local method="$1" path="$2" data="${3:-}"
  local out
  out="$(mktemp)"
  local args=(-sS -o "$out" -w '%{http_code}' -X "$method" -H 'Accept: application/json')
  if [[ -n "$TOKEN" ]]; then
    args+=(-H "Authorization: Bearer ${TOKEN}")
  fi
  if [[ -n "$data" ]]; then
    args+=(-H 'Content-Type: application/json' --data "$data")
  fi
  STATUS="$(curl "${args[@]}" "${BASE_URL}${path}")" || STATUS="000"
  BODY="$(cat "$out")"
  rm -f "$out"
}

# expect_status CODE: the last call must have answered CODE.
expect_status() {
  [[ "$STATUS" == "$1" ]] || fail "expected HTTP $1, got ${STATUS}"
}

# check JQ_FILTER DESCRIPTION: the filter must be true for the last body.
check() {
  jq -e "$1" <<<"$BODY" >/dev/null 2>&1 || fail "check failed: $2 (jq: $1)"
  echo "ok: $2"
}

# field JQ_FILTER: print one value of the last body.
field() {
  jq -r "$1" <<<"$BODY"
}

# wait_until DESCRIPTION COMMAND [ARGS...]: run COMMAND every 2 s until it succeeds or
# TIMEOUT seconds have passed.
wait_until() {
  local what="$1"
  shift
  local deadline=$((SECONDS + TIMEOUT))
  until "$@"; do
    if ((SECONDS >= deadline)); then
      fail "timed out after ${TIMEOUT}s waiting for: ${what}"
    fi
    sleep 2
  done
  echo "ok: ${what}"
}

# ------------------------------------------------------ polling conditions

auth_reachable() {
  api POST /api/auth/login '{"username":"e2e_nobody","password":"not-the-password"}'
  [[ "$STATUS" == 4* ]]
}

home_matches() { # home_matches JQ_FILTER
  api GET /api/home/me
  [[ "$STATUS" == 200 ]] && jq -e "$1" <<<"$BODY" >/dev/null 2>&1
}

status_is() { # status_is PATH STATUS: also stops early on CANCELLED
  api GET "$1"
  if [[ "$STATUS" == 200 ]] && [[ "$(field .status)" == CANCELLED && "$2" != CANCELLED ]]; then
    fail "${1} was CANCELLED ($(field .cancelReason))"
  fi
  [[ "$STATUS" == 200 ]] && [[ "$(field .status)" == "$2" ]]
}

fitting_model_exists() { # fitting_model_exists ROUTE_ID
  api GET "/api/fleet/models?routeId=$1"
  [[ "$STATUS" == 200 ]] && jq -e 'any(.[]; .fits == true)' <<<"$BODY" >/dev/null 2>&1
}

home_cash() {
  api GET /api/home/me
  expect_status 200
  field .wallet.cash
}

# flights_net: sets FLIGHTS_NET to the net of the wallet's "flights" category (flight.revenue credits
# minus flight.loss debits) over the last 7 days.
flights_net() {
  api GET /api/wallets/me/summary
  [[ "$STATUS" == 200 ]] || return 1
  FLIGHTS_NET="$(field '[.byCategory[] | select(.category == "flights") | .net] | add // 0')"
  [[ "$FLIGHTS_NET" =~ ^-?[0-9]+$ ]]
}

cash_matches_with_flights() { # cash_matches_with_flights EXPECTED_CASH_WITHOUT_FLIGHTS
  flights_net || return 1
  home_matches ".wallet.cash == $(($1 + FLIGHTS_NET))"
}

operations_route_matches() { # operations_route_matches ROUTE_ID JQ_FILTER (on the route's market)
  api GET "/api/operations/routes/$1"
  [[ "$STATUS" == 200 ]] && jq -e "$2" <<<"$BODY" >/dev/null 2>&1
}

profitable_day_settled() {
  api GET '/api/operations/results?days=7'
  [[ "$STATUS" == 200 ]] && jq -e 'any(.[]; .status == "SETTLED" and .revenue > 0 and .profit > 0
                                          and (.lines | length) > 0)' <<<"$BODY" >/dev/null 2>&1
}

revenue_credited() {
  api GET '/api/wallets/me/transactions?currency=CASH&limit=100'
  [[ "$STATUS" == 200 ]] && jq -e 'any(.items[]; .reason == "flight.revenue" and .outcome == "CREDITED"
                                          and .amount > 0 and .category == "flights")' <<<"$BODY" >/dev/null 2>&1
}

# ------------------------------------------------------------------ steps

step "Wait until auth-service answers through the gateway"
wait_until "auth reachable" auth_reachable

step "Register and log in a new user"
SUFFIX="$(date +%s)$RANDOM"
USERNAME="e2e_${SUFFIX}"
PASSWORD="e2e-password-${SUFFIX}"
api POST /api/auth/register \
  "$(jq -nc --arg u "$USERNAME" --arg p "$PASSWORD" '{username: $u, email: ($u + "@example.com"), password: $p}')"
expect_status 201
check '.userId != null and .token != null' "registered ${USERNAME}"
api POST /api/auth/login "$(jq -nc --arg u "$USERNAME" --arg p "$PASSWORD" '{username: $u, password: $p}')"
expect_status 200
TOKEN="$(field .token)"
[[ -n "$TOKEN" && "$TOKEN" != null ]] || fail "login returned no token"
echo "ok: logged in"

step "Home shows the player, the wallet and no hubs yet"
wait_until "player, wallet and empty hubs on Home" \
  home_matches '.player != null and .wallet != null and .wallet.cash > 0 and .hubs == []'
CASH_START="$(field .wallet.cash)"
echo "cash at start: ${CASH_START}"

step "World: continents, countries and the airports of one country"
api GET /api/world/continents
expect_status 200
check 'length == 6' "six continents"
check 'all(.[]; .code != null and .name != null and .countries > 0 and .airports > 0)' "continent fields"
api GET /api/world/continents/AS/countries
expect_status 200
check 'any(.[]; .code == "AE" and .continent == "AS" and .airports > 0)' "AE is listed in Asia"
api GET /api/world/countries/AE/airports
expect_status 200
check 'any(.[]; .iata == "DXB")' "DXB is an airport of AE"
check 'all(.[]; .countryName != null and .continent == "AS" and .annualPassengers > 0
                and .trafficStars >= 1 and .trafficStars <= 5 and .taxPerFlight > 0 and .runwayCategory >= 1)' \
  "airport market fields"
check '[.[].annualPassengers] == ([.[].annualPassengers] | sort | reverse)' "sorted by yearly passengers"
api GET /api/world/countries/ZZ/airports
expect_status 404
check '.code == "world.country_not_found"' "unknown country is 404"

step "First hub at DXB is free and active at once"
api POST /api/network/hubs '{"iata":"DXB"}'
expect_status 202
check '.status == "ACTIVE" and .price == 0' "hub ACTIVE, price 0"
HUB_ID="$(field .hubId)"
wait_until "Home lists the DXB hub" home_matches \
  "any(.hubs[]; .hubId == \"${HUB_ID}\" and .iata == \"DXB\" and .latitude != null and .longitude != null)"
api GET /api/network/hubs
expect_status 200
check "any(.[]; .hubId == \"${HUB_ID}\" and .free == true and .status == \"ACTIVE\" and .runwayCategory >= 1)" \
  "hub in the hub list"
[[ "$(home_cash)" == "$CASH_START" ]] || fail "a free hub changed the cash balance"
echo "ok: cash unchanged"

step "Route quote DXB to LHR carries the full first discount"
api GET '/api/network/routes/quote?from=DXB&to=LHR'
expect_status 200
check '.from == "DXB" and .to == "LHR" and .distanceKm > 100' "quote pair and distance"
check '.discountPercent == 70 and .routesOpenedAtHub == 0' "first discount is 70 %"
check '.grossPrice > 0 and .price < .grossPrice' "price below gross"
check '.nextDiscountPercent < .discountPercent' "next discount is smaller"
QUOTED_PRICE="$(field .price)"

step "Paid audit DXB to LHR"
api POST /api/network/audits '{"from":"DXB","to":"LHR"}'
expect_status 202
check '.auditId != null and .cost > 0' "audit accepted with a fee"
AUDIT_ID="$(field .auditId)"
AUDIT_COST="$(field .cost)"
wait_until "audit COMPLETED" status_is "/api/network/audits/${AUDIT_ID}" COMPLETED
check '.from == "DXB" and .to == "LHR" and .completedAt != null and .result != null' "audit completed"
check '.result | .distanceKm > 100 and .routeCategory >= 1 and .trafficStars >= 1 and .trafficStars <= 5
                and .taxPerFlight > 0 and .demandEconomy > 0 and .demandBusiness >= 0 and .demandFirst >= 0
                and .grossPrice > 0 and .price < .grossPrice and .discountPercent == 70' "audit result fields"
CASH_AFTER_AUDIT=$((CASH_START - AUDIT_COST))
wait_until "cash dropped by the audit fee (${AUDIT_COST})" \
  home_matches ".wallet.cash == ${CASH_AFTER_AUDIT}"

step "Open route DXB to LHR at the quoted price"
api POST /api/network/routes '{"from":"DXB","to":"LHR"}'
expect_status 202
check ".cost == ${QUOTED_PRICE} and .discountPercent == 70 and .grossCost > .cost" "charged the quoted price"
ROUTE1_ID="$(field .routeId)"
ROUTE1_DISCOUNT="$(field .discountPercent)"
wait_until "route DXB-LHR ACTIVE" status_is "/api/network/routes/${ROUTE1_ID}" ACTIVE
check ".hubId == \"${HUB_ID}\"" "route belongs to the DXB hub"
CASH_AFTER_ROUTE1=$((CASH_AFTER_AUDIT - QUOTED_PRICE))
wait_until "cash dropped by the route price (${QUOTED_PRICE})" \
  home_matches ".wallet.cash == ${CASH_AFTER_ROUTE1}"
wait_until "Home lists route DXB-LHR" \
  home_matches "any(.routes[]; .id == \"${ROUTE1_ID}\" and .from == \"DXB\" and .to == \"LHR\")"

step "A second route from the same hub gets a smaller discount"
api GET '/api/network/routes/quote?from=DXB&to=AUH'
expect_status 200
check ".discountPercent < ${ROUTE1_DISCOUNT} and .routesOpenedAtHub == 1" "second quote has a smaller discount"
api POST /api/network/routes '{"from":"DXB","to":"AUH"}'
expect_status 202
check ".discountPercent < ${ROUTE1_DISCOUNT}" "second route charged with the smaller discount"
ROUTE2_ID="$(field .routeId)"
ROUTE2_COST="$(field .cost)"
wait_until "route DXB-AUH ACTIVE" status_is "/api/network/routes/${ROUTE2_ID}" ACTIVE

step "A route under 100 km is refused"
api POST /api/network/routes '{"from":"DXB","to":"DWC"}'
expect_status 400
check '.code == "network.too_close"' "DXB-DWC is network.too_close"

step "Buy a KS-40 (or the cheapest model) that fits the DXB-AUH route"
wait_until "fleet knows the route and a model fits" fitting_model_exists "$ROUTE2_ID"
MODEL_ID="$(field 'if any(.[]; .modelId == "KS-40" and .fits == true) then "KS-40"
                   else ([.[] | select(.fits == true)] | min_by(.price) | .modelId) end')"
MODEL_UNITS="$(field "[.[] | select(.modelId == \"${MODEL_ID}\")][0].cabinUnits")"
echo "buying ${MODEL_ID} with ${MODEL_UNITS} economy seats"
api POST /api/fleet/aircraft \
  "$(jq -nc --arg m "$MODEL_ID" --argjson e "$MODEL_UNITS" '{modelId: $m, economy: $e, business: 0, first: 0}')"
expect_status 202
AIRCRAFT_ID="$(field .aircraftId)"
AIRCRAFT_PRICE="$(field .price)"

step "The paid aircraft is IN_DELIVERY, then the delivery job delivers it"
wait_until "aircraft IN_DELIVERY" status_is "/api/fleet/aircraft/${AIRCRAFT_ID}" IN_DELIVERY
check '.deliveryDueAt != null and .deliveredAt == null' "delivery due time set"
wait_until "aircraft IN_SERVICE (test delivery time)" status_is "/api/fleet/aircraft/${AIRCRAFT_ID}" IN_SERVICE
check '.deliveryDueAt == null and .deliveredAt != null' "delivered"
wait_until "Home fleet shows the aircraft, none on order" \
  home_matches '.fleet != null and .fleet.aircraft == 1 and .fleet.unassigned == 1 and .fleet.onOrder == 0'
CASH_AFTER_AIRCRAFT=$((CASH_AFTER_ROUTE1 - ROUTE2_COST - AIRCRAFT_PRICE))
wait_until "cash dropped by the second route and the aircraft" \
  home_matches ".wallet.cash == ${CASH_AFTER_AIRCRAFT}"

step "Assign it to DXB-AUH by a weekly schedule"
api PUT "/api/fleet/aircraft/${AIRCRAFT_ID}/schedule" \
  "$(jq -nc --arg r "$ROUTE2_ID" '{routeId: $r, departures: [2880, 0, 1440]}')"
expect_status 200
check ".assignment.routeId == \"${ROUTE2_ID}\" and .assignment.weeklyRotations == 3" "assigned with 3 rotations"
check '.departures == [0, 1440, 2880] and .roundTripMinutes > 0' "departures sorted, round trip set"
check '.utilisation > 0 and .utilisation < 1' "utilisation is a fraction of the week"
api PUT "/api/fleet/aircraft/${AIRCRAFT_ID}/schedule" \
  "$(jq -nc --arg r "$ROUTE2_ID" '{routeId: $r, departures: [0, 1]}')"
expect_status 409
check '.code == "fleet.schedule_overlap"' "overlapping departures are refused"
wait_until "Home fleet shows no unassigned aircraft" home_matches '.fleet.unassigned == 0'

step "An assigned aircraft cannot be sold"
api GET "/api/fleet/aircraft/${AIRCRAFT_ID}/sale-quote"
expect_status 200
api POST "/api/fleet/aircraft/${AIRCRAFT_ID}/sale" '{"minValue":0}'
expect_status 409
check '.code == "fleet.aircraft_assigned"' "sale of an assigned aircraft is fleet.aircraft_assigned"

step "Unassign it"
api DELETE "/api/fleet/aircraft/${AIRCRAFT_ID}/assignment"
expect_status 204
wait_until "Home fleet shows the aircraft unassigned" home_matches '.fleet.unassigned == 1'

step "Sell it at the quoted value and the cash goes up by that value"
SALE_VALUE=""
for attempt in 1 2 3; do
  api GET "/api/fleet/aircraft/${AIRCRAFT_ID}/sale-quote"
  expect_status 200
  check '.value >= .partsValue and .partsValue > 0 and .ageBand >= 1 and .wear >= 0' "quote fields"
  QUOTE="$(field .value)"
  api POST "/api/fleet/aircraft/${AIRCRAFT_ID}/sale" "$(jq -nc --argjson v "$QUOTE" '{minValue: $v}')"
  if [[ "$STATUS" == 409 && "$(field .code)" == fleet.sale_value_changed ]]; then
    echo "value changed between quote and sale (game time moved on), quoting again"
    continue
  fi
  expect_status 202
  check ".aircraftId == \"${AIRCRAFT_ID}\" and .value >= ${QUOTE} and .requestId != null" "sale accepted"
  SALE_VALUE="$(field .value)"
  break
done
[[ -n "$SALE_VALUE" ]] || fail "the sale value kept changing"
status_is "/api/fleet/aircraft/${AIRCRAFT_ID}" SOLD || fail "aircraft is not SOLD"
echo "ok: aircraft SOLD for ${SALE_VALUE}"
api GET /api/fleet/aircraft
expect_status 200
check "all(.[]; .aircraftId != \"${AIRCRAFT_ID}\")" "a sold aircraft is not in the fleet list"
CASH_AFTER_SALE=$((CASH_AFTER_AIRCRAFT + SALE_VALUE))
wait_until "cash went up by the sale value (${SALE_VALUE}), plus any settled flights" \
  cash_matches_with_flights "$CASH_AFTER_SALE"
wait_until "Home fleet is empty again" home_matches '.fleet.aircraft == 0 and .fleet.unassigned == 0'

step "Close route DXB-LHR and it leaves Home"
api DELETE "/api/network/routes/${ROUTE1_ID}"
expect_status 204
wait_until "route DXB-LHR CLOSED" status_is "/api/network/routes/${ROUTE1_ID}" CLOSED
wait_until "Home no longer lists route DXB-LHR" \
  home_matches "all(.routes[]; .id != \"${ROUTE1_ID}\")"

step "Operations: the DXB-AUH market, fares around the reference fares"
wait_until "operations knows route DXB-AUH" operations_route_matches "$ROUTE2_ID" \
  '.from == "DXB" and .to == "AUH" and .referenceFares.economy > 0 and .demandPerDay.economy > 0'
check '.fares.economy * 2 >= .referenceFares.economy and .fares.economy <= 2 * .referenceFares.economy' \
  "economy fare within ref / 2 .. 2 × ref"
api GET /api/operations/routes
expect_status 200
check "any(.[]; .routeId == \"${ROUTE2_ID}\") and all(.[]; .routeId != \"${ROUTE1_ID}\")" \
  "the open route is listed, the closed one is not"

step "Buy a second aircraft for DXB-AUH"
api POST /api/fleet/aircraft \
  "$(jq -nc --arg m "$MODEL_ID" --argjson e "$MODEL_UNITS" '{modelId: $m, economy: $e, business: 0, first: 0}')"
expect_status 202
AIRCRAFT2_ID="$(field .aircraftId)"
AIRCRAFT2_PRICE="$(field .price)"
wait_until "second aircraft IN_SERVICE (test delivery time)" status_is "/api/fleet/aircraft/${AIRCRAFT2_ID}" IN_SERVICE
CASH_AFTER_AIRCRAFT2=$((CASH_AFTER_SALE - AIRCRAFT2_PRICE))
wait_until "cash dropped by the second aircraft (${AIRCRAFT2_PRICE}), plus any settled flights" \
  cash_matches_with_flights "$CASH_AFTER_AIRCRAFT2"

step "Assign it to DXB-AUH with two departures every day"
DAILY_DEPARTURES="$(jq -nc '[range(0; 7) | (. * 1440 + 360), (. * 1440 + 1080)]')"
api PUT "/api/fleet/aircraft/${AIRCRAFT2_ID}/schedule" \
  "$(jq -nc --arg r "$ROUTE2_ID" --argjson d "$DAILY_DEPARTURES" '{routeId: $r, departures: $d}')"
expect_status 200
check ".assignment.routeId == \"${ROUTE2_ID}\" and .assignment.weeklyRotations == 14" "assigned with 14 rotations"
wait_until "operations counts the aircraft's seats on DXB-AUH" operations_route_matches "$ROUTE2_ID" \
  ".offeredSeatsPerDay.economy > 0 and any(.aircraft[]; .aircraftId == \"${AIRCRAFT2_ID}\" and .departuresPerWeek == 14)"
check 'all(.loadFactor[]; . >= 0 and . <= 1)' "load factor is a fraction 0..1"

step "A game day passes: a profitable day is settled and paid into the wallet"
SAVED_TIMEOUT="$TIMEOUT"
TIMEOUT=$((TIMEOUT > 240 ? TIMEOUT : 240))
wait_until "a settled day with revenue and a profit" profitable_day_settled
wait_until "a flight.revenue credit in the wallet history" revenue_credited
TIMEOUT="$SAVED_TIMEOUT"
wait_until "cash equals the purchases and sale plus the settled flights" cash_matches_with_flights "$CASH_AFTER_AIRCRAFT2"
((FLIGHTS_NET > 0)) || fail "the flights' net is not positive (${FLIGHTS_NET})"
echo "ok: flights raised the cash by ${FLIGHTS_NET}"
wait_until "Home shows a profit for the last settled day" \
  home_matches '.operations != null and .operations.profit > 0 and .operations.revenue > 0 and .operations.unpaid == false'

echo
echo "E2E SMOKE PASSED (user ${USERNAME})"
