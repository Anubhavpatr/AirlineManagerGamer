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
#
# Round 8 (docs/next/round-8-research-loans-brief.md) runs with a second, fresh player so its cash
# checks are not moved by the first player's flights: a MINIBANK loan raises the cash, a gated model
# (AL-140) is refused with fleet.model_locked, the daily R$ budget pays for its research AIR-AL-140,
# the research completes in a few seconds (CI sets RESEARCH_DURATION_DIVISOR=300: 15 min become 3 s)
# and the model can then be ordered. The R$ budget needs about five game days (2.5 min in CI).
#
# Round 9 (docs/next/round-9-brief.md) goes on with the second player: it opens a hub and a route but
# flies nothing, so each settled day carries only its loan (structuralProfit = -loanCharges); the
# standing gets a game day, the daily ranking lists it (CI sets PROGRESSION_RANKING_INTERVAL=PT5S), the
# spending level changes once (then the one-game-day cooldown refuses), and Home shows the standing.
#
# Round 10 (docs/next/round-10-brief.md): every hub, route and aircraft brings staff jobs, and from the
# first hub on staff-service debits a daily payroll (CI sets STAFF_PAYROLL_INTERVAL=PT5S). So every cash
# check of the first player also adds the net of the wallet's "staff" category (payroll and hiring
# debits), like the flights. The first player sees its hub's 25 agency jobs, hires 10 workers for 3,000,
# gets a settled day with payroll > 0, and is refused a retirement without idle staff. The second
# player's round 9 days carry the payroll too (structuralProfit = -(loanCharges + payroll)); it then
# extends its MINIBANK loan by one week and is refused an extension past the bank's longest term.
#
# Round 11 (docs/next/round-11-brief.md): the first player lists its twelve services at 0, changes LOUNGES to
# +1 (from the next game day), is refused a second change within the game day and +2 without research.
# A third, fresh player (the second cannot afford three aircraft) quotes 3 KS-40 at 300 bp off, orders them
# (CI sets FLEET_ORDER_FULFILMENT_INTERVAL=PT5S), sees the order COMPLETED with three aircraft and one debit
# for the total, and is refused 11 aircraft in one order.
#
# Round 12 (docs/next/round-12-brief.md): the first player trains its 10 recruits (round 10's hires) to ENTRY in
# GROUND, then 2 of them to PROFESSIONAL and 1 professional to MANAGER (cover 9, saving 54 a day), and is refused
# a training of 11 recruits; the training debits fall in the wallet's "staff" category, so the cash check holds.
# The second player starts at BB (score 25), reads the four-day structural forecast and takes a 100,000 market
# loan over 4 weeks with the today + 8 estimate as its forecast; a second one is refused while the first waits.
# Its judgement (about nine game days, 4.5 min in CI) is awaited at the very end, after the round 11 player, with
# a 360 s timeout. No new compose variable.
#
# Round 13 (docs/next/round-13-brief.md): a fourth, fresh player runs cargo. It is registered before the round 8
# steps and left alone, so its daily R$ budget (200,000) grows meanwhile; its steps run after the round 11 player and
# need 1,800,000 R$ for GEN-CARGO-1, CRG-KF-20 and GEN-STAFF-1. The freighter flies DXB-BOM (about 1,930 km), not the
# brief's DXB-LHR: a KF-20 has a range of 2,200 km. CI sets CARGO_SETTLEMENT_INTERVAL=PT2S.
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

status_is() { # status_is PATH STATUS: also stops early on CANCELLED, REJECTED and TIMED_OUT (round 11 orders)
  api GET "$1"
  if [[ "$STATUS" == 200 ]] && [[ "$(field .status)" == CANCELLED && "$2" != CANCELLED ]]; then
    fail "${1} was CANCELLED ($(field .cancelReason))"
  fi
  if [[ "$STATUS" == 200 ]] && [[ "$(field .status)" =~ ^(REJECTED|TIMED_OUT)$ && "$2" != "$(field .status)" ]]; then
    fail "${1} ended $(field .status)"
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

# staff_net: sets STAFF_NET to the net of the wallet's "staff" category (staff.payroll and staff.hiring
# debits; round 10) over the last 7 days. staff.refund credits fall under "refunds" and are not expected.
staff_net() {
  api GET /api/wallets/me/summary
  [[ "$STATUS" == 200 ]] || return 1
  STAFF_NET="$(field '[.byCategory[] | select(.category == "staff") | .net] | add // 0')"
  [[ "$STAFF_NET" =~ ^-?[0-9]+$ ]]
}

# cash_matches_with_flights EXPECTED_CASH_WITHOUT_FLIGHTS_AND_STAFF: the Home cash equals the expected
# amount plus the settled flights and, since round 10, the staff payroll and hiring debits.
cash_matches_with_flights() {
  flights_net || return 1
  staff_net || return 1
  home_matches ".wallet.cash == $(($1 + FLIGHTS_NET + STAFF_NET))"
}

staff_matches() { # staff_matches JQ_FILTER (on GET /api/staff)
  api GET /api/staff
  [[ "$STATUS" == 200 ]] && jq -e "$1" <<<"$BODY" >/dev/null 2>&1
}

training_matches() { # training_matches AREA JQ_FILTER (on that area's block of GET /api/staff .training.areas)
  api GET /api/staff
  [[ "$STATUS" == 200 ]] && jq -e --arg a "$1" "any(.training.areas[]; .area == \$a and ($2))" <<<"$BODY" >/dev/null 2>&1
}

rating_matches() { # rating_matches JQ_FILTER (on GET /api/banking/rating; round 12)
  api GET /api/banking/rating
  [[ "$STATUS" == 200 ]] && jq -e "$1" <<<"$BODY" >/dev/null 2>&1
}

staff_debit_seen() { # staff_debit_seen REASON JQ_EXTRA: a DEBITED staff movement in the wallet history
  api GET '/api/wallets/me/transactions?currency=CASH&limit=100'
  [[ "$STATUS" == 200 ]] && jq -e --arg r "$1" "any(.items[]; .reason == \$r and .outcome == \"DEBITED\"
                                          and .category == \"staff\" and ($2))" <<<"$BODY" >/dev/null 2>&1
}

payroll_day_settled() {
  api GET '/api/operations/results?days=7'
  [[ "$STATUS" == 200 ]] && jq -e 'any(.[]; .status == "SETTLED" and .payroll > 0)' <<<"$BODY" >/dev/null 2>&1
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

wallet_matches() { # wallet_matches JQ_FILTER (on GET /api/wallets/me: cash, researchPoints, ...)
  api GET /api/wallets/me
  [[ "$STATUS" == 200 ]] && jq -e "$1" <<<"$BODY" >/dev/null 2>&1
}

model_locked_is() { # model_locked_is MODEL_ID true|false (absent "locked" counts as false)
  api GET /api/fleet/models
  [[ "$STATUS" == 200 ]] && jq -e --arg m "$1" --argjson l "$2" \
    'any(.[]; .modelId == $m and ((.locked // false) == $l))' <<<"$BODY" >/dev/null 2>&1
}

loan_disbursed() {
  api GET '/api/wallets/me/transactions?currency=CASH&limit=50'
  [[ "$STATUS" == 200 ]] && jq -e 'any(.items[]; .reason == "loan.disbursement" and .outcome == "CREDITED"
                                          and .category == "loans")' <<<"$BODY" >/dev/null 2>&1
}

loan_charged_day_settled() {
  api GET '/api/operations/results?days=7'
  [[ "$STATUS" == 200 ]] && jq -e 'any(.[]; .status == "SETTLED" and .loanCharges > 0)' <<<"$BODY" >/dev/null 2>&1
}

progression_matches() { # progression_matches PATH JQ_FILTER
  api GET "$1"
  [[ "$STATUS" == 200 ]] && jq -e "$2" <<<"$BODY" >/dev/null 2>&1
}

# train AREA STEP WORKERS COST_PER_WORKER: a training accepted, paid by the wallet and TRAINED with every
# worker (round 12). Sets TRAINING_ID.
train() {
  api POST /api/staff/training "$(jq -nc --arg a "$1" --arg s "$2" --argjson w "$3" '{area: $a, step: $s, workers: $w}')"
  expect_status 202
  check ".status == \"PAYMENT_PENDING\" and .area == \"$1\" and .step == \"$2\" and .workers == $3
         and .cost == $(($3 * $4)) and .trained == null and .requestId != null" "training $2 x $3 in $1 accepted"
  TRAINING_ID="$(field .requestId)"
  wait_until "training $2 x $3 in $1 TRAINED" status_is "/api/staff/training/${TRAINING_ID}" TRAINED
  check ".trained == $3" "all $3 workers trained"
}

cargo_matches() { # cargo_matches PATH_SUFFIX JQ_FILTER (on GET /api/cargo<suffix>; round 13)
  api GET "/api/cargo$1"
  [[ "$STATUS" == 200 ]] && jq -e "$2" <<<"$BODY" >/dev/null 2>&1
}

cargo_revenue_credited() {
  api GET '/api/wallets/me/transactions?currency=CASH&limit=100'
  [[ "$STATUS" == 200 ]] && jq -e 'any(.items[]; .reason == "cargo.revenue" and .outcome == "CREDITED"
                                          and .amount > 0 and .category == "cargo")' <<<"$BODY" >/dev/null 2>&1
}

# do_research RESEARCH_ID COST: wait for the R$, start the research and wait until it is DONE (round 13).
do_research() {
  local saved="$TIMEOUT"
  TIMEOUT=$((TIMEOUT > 360 ? TIMEOUT : 360))
  wait_until "the R$ budget reaches $2 for $1" wallet_matches ".researchPoints >= $2"
  TIMEOUT="$saved"
  api POST "/api/research/$1/start"
  expect_status 202
  wait_until "$1 DONE (test duration)" status_is "/api/research/$1" DONE
}

# register_and_login PREFIX: a fresh user; sets TOKEN and USERNAME.
register_and_login() {
  local suffix username password
  suffix="$(date +%s)$RANDOM"
  username="$1_${suffix}"
  password="e2e-password-${suffix}"
  TOKEN=""
  api POST /api/auth/register \
    "$(jq -nc --arg u "$username" --arg p "$password" '{username: $u, email: ($u + "@example.com"), password: $p}')"
  expect_status 201
  api POST /api/auth/login "$(jq -nc --arg u "$username" --arg p "$password" '{username: $u, password: $p}')"
  expect_status 200
  TOKEN="$(field .token)"
  [[ -n "$TOKEN" && "$TOKEN" != null ]] || fail "login returned no token"
  USERNAME="$username"
  echo "ok: registered and logged in ${USERNAME}"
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
# Round 10: the hub's first payroll day may already be debited (staff category); nothing else moved.
wait_until "a free hub changed nothing but the staff payroll" cash_matches_with_flights "$CASH_START"
echo "ok: cash unchanged apart from the payroll"

step "Round 10: the hub brings 25 staff jobs, all agency workers"
wait_until "staff counts the hub's 25 jobs" staff_matches \
  '.jobs == 25 and .byAsset.hubs == 25 and .agencyWorkers == 25 and .permanentWorkers == 0 and .idleWorkers == 0
   and .pendingHiring == null and .dailyPayroll == 25 * .wages.agencyPerDay'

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
wait_until "cash dropped by the audit fee (${AUDIT_COST}), plus the staff payroll" \
  cash_matches_with_flights "$CASH_AFTER_AUDIT"

step "Open route DXB to LHR at the quoted price"
api POST /api/network/routes '{"from":"DXB","to":"LHR"}'
expect_status 202
check ".cost == ${QUOTED_PRICE} and .discountPercent == 70 and .grossCost > .cost" "charged the quoted price"
ROUTE1_ID="$(field .routeId)"
ROUTE1_DISCOUNT="$(field .discountPercent)"
wait_until "route DXB-LHR ACTIVE" status_is "/api/network/routes/${ROUTE1_ID}" ACTIVE
check ".hubId == \"${HUB_ID}\"" "route belongs to the DXB hub"
CASH_AFTER_ROUTE1=$((CASH_AFTER_AUDIT - QUOTED_PRICE))
wait_until "cash dropped by the route price (${QUOTED_PRICE}), plus the staff payroll" \
  cash_matches_with_flights "$CASH_AFTER_ROUTE1"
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
wait_until "cash dropped by the second route and the aircraft, plus the staff payroll" \
  cash_matches_with_flights "$CASH_AFTER_AIRCRAFT"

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

# ------------------------------------------------------- round 10: staff and payroll (first player)

step "Round 10: staff jobs from the hub, the open route and the aircraft"
wait_until "jobs of the hub, the route and the aircraft, only agency workers" staff_matches \
  '.jobs >= 25 and .byAsset.hubs == 25 and .byAsset.routes > 0 and .byAsset.aircraft > 0
   and .jobs == .byAsset.hubs + .byAsset.routes + .byAsset.aircraft
   and .agencyWorkers == .jobs and .permanentWorkers == 0 and .wages.hiringCost == 300'
api POST /api/staff/hiring '{"workers":0}'
expect_status 400
check '.code == "staff.invalid_workers"' "hiring 0 workers is refused"
api POST /api/staff/hiring '{"workers":100000}'
expect_status 409
check '.code == "staff.not_enough_agency_workers"' "hiring more than the agency workers is refused"

step "Round 10: hire 10 agency workers permanently for 3,000"
api POST /api/staff/hiring '{"workers":10}'
expect_status 202
check '.status == "PAYMENT_PENDING" and .workers == 10 and .cost == 3000 and .requestId != null' "hiring accepted"
HIRING_ID="$(field .requestId)"
wait_until "hiring HIRED" status_is "/api/staff/hiring/${HIRING_ID}" HIRED
wait_until "10 permanent workers, nothing pending" staff_matches \
  '.permanentWorkers == 10 and .agencyWorkers == .jobs - 10 and .idleWorkers == 0 and .pendingHiring == null'
wait_until "a staff.hiring debit of 3,000 in the staff category" staff_debit_seen staff.hiring '.requestedAmount == 3000'
wait_until "cash equals the purchases and sale plus the settled flights and the staff debits" \
  cash_matches_with_flights "$CASH_AFTER_AIRCRAFT2"

step "Round 10: the payroll is debited and subtracted in the structural profit"
SAVED_TIMEOUT="$TIMEOUT"
TIMEOUT=$((TIMEOUT > 240 ? TIMEOUT : 240))
wait_until "a staff.payroll debit in the staff category" staff_debit_seen staff.payroll '.requestedAmount > 0'
wait_until "a settled day with payroll > 0" payroll_day_settled
TIMEOUT="$SAVED_TIMEOUT"
check 'all(.[]; .structuralProfit == .revenue - .costs - .loanCharges - .payroll)' \
  "every day: structuralProfit = revenue - costs - loanCharges - payroll"

step "Round 10: retirement without idle staff is refused"
api POST /api/staff/retirement '{"workers":1}'
expect_status 409
check '.code == "staff.not_enough_idle_workers"' "no idle staff to retire"
api POST /api/staff/retirement '{"workers":0}'
expect_status 400
check '.code == "staff.invalid_workers"' "retiring 0 workers is refused"

# --------------------------------------------- round 11: services (first player, after its flights)

step "Round 11: twelve passenger services, all at 0"
api GET /api/operations/services
expect_status 200
check '(.services | length) == 12 and all(.services[]; .setting == 0 and .nextSetting == null
       and .budgetUnlocked == false and .premiumUnlocked == false)
       and .costPerPassenger == 0 and all(.points[]; . == 0)' "twelve services at 0, no points, no cost"
check '[.services[].group] | unique == ["CABIN", "GROUND", "PARTNERS"]' "three groups"
api GET /api/operations/services/catalogue
expect_status 200
check 'length == 12 and any(.[]; .serviceId == "LOUNGES" and .mainCharacteristic == "COMFORT"
       and .mainPerStep == 14 and .counterCharacteristic == "VALUE_FOR_MONEY" and .counterPerStep == 7
       and .costPerStep == 2)' "the static catalogue, LOUNGES as frozen"

step "Round 11: LOUNGES +1 from the next game day, then the cooldown and the lock"
api PUT /api/operations/services/LOUNGES '{"setting":1}'
expect_status 200
check 'any(.services[]; .serviceId == "LOUNGES" and .setting == 0 and .nextSetting == 1
       and .effectiveFrom != null and .changeableAt != null)' "LOUNGES changes to +1 from the next game day"
api PUT /api/operations/services/LOUNGES '{"setting":-1}'
expect_status 409
check '.code == "operations.service_change_cooldown" and .changeableAt != null' \
  "a second change of LOUNGES within a game day is refused"
api PUT /api/operations/services/LOUNGES '{"setting":2}'
expect_status 409
check '.code == "operations.setting_locked"' "+2 needs SRV-LOUNGES-PREMIUM"
api PUT /api/operations/services/NO_SUCH_SERVICE '{"setting":1}'
expect_status 404
check '.code == "operations.unknown_service"' "an unknown service is refused"
api GET /api/operations/characteristics
expect_status 200
check '(.services | length) == 6' "the characteristics carry the services part (round 11, additive)"

# ------------------------------------------- round 12: training and managers (first player, 10 recruits)

step "Round 12: the 10 hired workers are recruits; train them to ENTRY in GROUND"
wait_until "10 recruits, no manager, no training pending" staff_matches \
  '.levels.recruits == 10 and .levels.managers == 0 and .training.pending == null
   and (.training.areas | length) == 4 and .wages.trainingCost.ENTRY == 400'
train GROUND ENTRY 10 400
wait_until "10 entry workers in GROUND, no recruit left" staff_matches \
  '.levels.recruits == 0 and .levels.entry.GROUND == 10 and .permanentWorkers == 10'
wait_until "GROUND gauge A (RELIABILITY) at 10 units of 40, no points yet" training_matches GROUND \
  '.entry == 10 and .professional == 0 and .gauges[0].characteristic == "RELIABILITY"
   and .gauges[0].units == 10 and .gauges[0].size == 40 and .gauges[0].points == 0'
wait_until "a staff.training debit of 4,000 in the staff category" staff_debit_seen staff.training '.requestedAmount == 4000'

step "Round 12: 2 PROFESSIONAL in GROUND, then 1 MANAGER from GROUND"
train GROUND PROFESSIONAL 2 900
train GROUND MANAGER 1 2500
wait_until "1 manager covering the other 9 workers, saving 54 a day" staff_matches \
  '.levels.entry.GROUND == 8 and .levels.professional.GROUND == 1 and .levels.managers == 1
   and .managers.managers == 1 and .managers.coverPerManager == 40 and .managers.covered == 9
   and .managers.savingPerDay == 54 and .managers.overRatio == false and .managers.surchargePerDay == 0'

step "Round 12: training 11 recruits is refused; the cash keeps the staff category"
api POST /api/staff/training '{"area":"GROUND","step":"ENTRY","workers":11}'
expect_status 409
check '.code == "staff.not_enough_trainable_workers"' "11 recruits cannot be trained (none is left)"
api POST /api/staff/training '{"area":"NOWHERE","step":"ENTRY","workers":1}'
expect_status 400
check '.code == "staff.invalid_area"' "an unknown area is refused"
wait_until "cash equals the purchases and sale plus the settled flights and the staff debits (training included)" \
  cash_matches_with_flights "$CASH_AFTER_AIRCRAFT2"
api GET /api/operations/characteristics
expect_status 200
check '(.training | length) == 6' "the characteristics carry the training part (round 12, additive)"

FIRST_USER="$USERNAME"

# ------------------------------------------------- round 8: research and loans

step "Round 13: register the cargo player early, its R$ budget grows while the other players run"
register_and_login e2e_r13
wait_until "wallet opened" wallet_matches '.cash > 0'
FOURTH_USER="$USERNAME"
FOURTH_TOKEN="$TOKEN"

step "Round 8: a second, fresh player"
register_and_login e2e_r8
wait_until "wallet opened" wallet_matches '.cash > 0'
R8_CASH_START="$(field .cash)"
echo "cash at start: ${R8_CASH_START}"

step "Banks: MINIBANK is open, HARBOUR needs GEN-BANK-1"
api GET /api/banking/banks
expect_status 200
check 'any(.[]; .bankId == "MINIBANK" and .unlocked == true and .availableToBorrow >= 1000000
                and any(.termsWeeks[]; . == 4)
                and .rate.currentBp >= .rate.minBp and .rate.currentBp <= .rate.maxBp
                and (.rate.last7DaysBp | length) == 7)' "MINIBANK open, rate within its band, 7 days of history"
check 'any(.[]; .bankId == "HARBOUR" and .unlocked == false and .unlockResearchId == "GEN-BANK-1")' \
  "HARBOUR locked behind GEN-BANK-1"

step "Quote and take a 1,000,000 loan from MINIBANK over 4 weeks"
api GET '/api/banking/quote?bankId=MINIBANK&principal=1000000&termWeeks=4'
expect_status 200
check '.total == 1000000 + .charges and .charges >= 0
       and .weeklyPayment == ((.total + 3) / 4 | floor)' "total = principal + charges, weekly = ceil(total / 4)"
api POST /api/banking/loans '{"bankId":"MINIBANK","principal":1000000,"termWeeks":4}'
expect_status 202
check '.status == "PENDING_DISBURSEMENT" and .principal == 1000000 and .loanId != null' "loan accepted"
LOAN_ID="$(field .loanId)"
wait_until "loan ACTIVE" status_is "/api/banking/loans/${LOAN_ID}" ACTIVE
check '.remaining == .total and .weeksLeft == 4' "nothing paid back yet"
wait_until "cash rose by the principal" wallet_matches ".cash == $((R8_CASH_START + 1000000))"
wait_until "the disbursement is a CASH credit in the loans category" loan_disbursed
api POST /api/banking/loans '{"bankId":"HARBOUR","principal":100000,"termWeeks":4}'
expect_status 409
check '.code == "banking.bank_locked"' "a locked bank refuses a loan"

step "The gated AL-140 is locked and its order refused"
wait_until "AL-140 is locked for this player" model_locked_is AL-140 true
check 'any(.[]; .modelId == "AL-140" and .unlockResearchId == "AIR-AL-140")' "AL-140 needs AIR-AL-140"
check 'any(.[]; .modelId == "KS-40" and ((.locked // false) == false))' "KS-40 is open from the start"
AL140_UNITS="$(field '[.[] | select(.modelId == "AL-140")][0].cabinUnits')"
AL140_ORDER="$(jq -nc --argjson e "$AL140_UNITS" '{modelId: "AL-140", economy: $e, business: 0, first: 0}')"
api POST /api/fleet/aircraft "$AL140_ORDER"
expect_status 409
check '.code == "fleet.model_locked"' "ordering a locked model is fleet.model_locked"

step "Research AIR-AL-140 with the daily R$ budget"
api GET /api/research
expect_status 200
check '.labLevel == 0 and .dailyBudget == 200000 and .active == null' "Lab level 0, budget 200,000 R$ a day"
check 'any(.items[]; .researchId == "AIR-AL-140" and .status == "AVAILABLE" and .cost == 900000)' \
  "AIR-AL-140 is AVAILABLE for 900,000 R$"
check 'any(.items[]; .researchId == "GEN-BANK-2" and .status == "LOCKED")' "a level 2 research is LOCKED"
api POST /api/research/GEN-BANK-2/start
expect_status 409
check '.code == "research.locked"' "a locked research cannot start"
SAVED_TIMEOUT="$TIMEOUT"
TIMEOUT=$((TIMEOUT > 300 ? TIMEOUT : 300))
wait_until "the R$ budget reaches 900,000 (about five game days)" wallet_matches '.researchPoints >= 900000'
TIMEOUT="$SAVED_TIMEOUT"
api POST /api/research/AIR-AL-140/start
expect_status 202
check '.researchId == "AIR-AL-140" and .status == "PAYMENT_PENDING" and .requestId != null' "research start accepted"
api POST /api/research/AIR-AL-140/start
[[ "$STATUS" == 409 ]] || fail "a second start of the same research was not refused"
check '.code == "research.busy" or .code == "research.already_done"' "one active research per player"
wait_until "AIR-AL-140 DONE (test duration of a few seconds)" status_is /api/research/AIR-AL-140 DONE
api GET '/api/wallets/me/summary?currency=RESEARCH_POINTS'
expect_status 200
check 'any(.byCategory[]; .category == "research" and .income > 0 and .count >= 2)' \
  "R$ budget credits and the purchase are in the research category"

step "The unlocked AL-140 can be ordered"
wait_until "fleet unlocked AL-140 from ResearchCompleted" model_locked_is AL-140 false
api POST /api/fleet/aircraft "$AL140_ORDER"
expect_status 202
check '.aircraftId != null and .price > 0' "AL-140 order accepted"

# ------------------------------------- round 9: loan charges, standing, ranking, spending level

step "Round 9: the second player opens a hub and a route (no aircraft flies it)"
api POST /api/network/hubs '{"iata":"DXB"}'
expect_status 202
check '.status == "ACTIVE"' "hub ACTIVE"
R9_HUB_ID="$(field .hubId)"
api POST /api/network/routes '{"from":"DXB","to":"AUH"}'
expect_status 202
R9_ROUTE_ID="$(field .routeId)"
wait_until "route DXB-AUH ACTIVE" status_is "/api/network/routes/${R9_ROUTE_ID}" ACTIVE
check ".hubId == \"${R9_HUB_ID}\"" "route belongs to the second player's hub"

step "A settled day without flights carries the loan and the payroll: structuralProfit = -(loanCharges + payroll)"
SAVED_TIMEOUT="$TIMEOUT"
TIMEOUT=$((TIMEOUT > 240 ? TIMEOUT : 240))
wait_until "a settled day with positive loan charges" loan_charged_day_settled
TIMEOUT="$SAVED_TIMEOUT"
check 'all(.[]; .structuralProfit == .revenue - .costs - .loanCharges - .payroll)' \
  "every day: structuralProfit = revenue - costs - loanCharges - payroll (round 10)"
check 'any(.[]; .status == "SETTLED" and .loanCharges > 0 and .revenue == 0
                and .structuralProfit == -(.loanCharges + .payroll))' \
  "a day without flights: structuralProfit = -(loanCharges + payroll)"

step "Progression: the standing gets a game day"
SAVED_TIMEOUT="$TIMEOUT"
TIMEOUT=$((TIMEOUT > 240 ? TIMEOUT : 240))
wait_until "standing has a gameDay" progression_matches /api/progression/standing '.gameDay != null'
TIMEOUT="$SAVED_TIMEOUT"
check '(.days | length) == 7 and .days[-1].gameDay == .gameDay' "seven days ending at gameDay"
check '.stars == 0 and .tier == "NONE" and .next.stars == 1 and .next.threshold == 5000' \
  "a loan without flights earns no star"

step "Progression: the daily ranking lists me"
SAVED_TIMEOUT="$TIMEOUT"
TIMEOUT=$((TIMEOUT > 240 ? TIMEOUT : 240))
wait_until "ranking has me" progression_matches /api/progression/ranking '.me != null'
TIMEOUT="$SAVED_TIMEOUT"
check '.gameDay != null and .pageSize == 50 and .page == 0 and .players >= 1' "ranking page fields"
check '.me.position >= 1 and (.me.displayName | type) == "string" and .me.tier == "NONE"' "my ranking line"
api GET '/api/progression/ranking?tier=SILVER'
expect_status 400
check '.code == "progression.invalid_tier"' "an unknown tier is refused"

step "Progression: research points start empty"
api GET /api/progression/characteristic-points
expect_status 200
check '.unallocated == 0 and .capPerCharacteristic == 300 and .step == 10 and (.allocated | length) == 5' \
  "empty pool, cap 300, steps of 10"
api POST /api/progression/characteristic-points '{"characteristic":"COMFORT","points":10}'
expect_status 409
check '.code == "progression.points_unavailable"' "nothing to allocate yet"

step "Operations: characteristics and the spending level"
api GET /api/operations/characteristics
expect_status 200
check '(.values | length) == 6 and all(.values[]; . >= 0 and . <= 1000) and (.researchPoints | length) == 5
       and .spendingLevel >= -500 and .spendingLevel <= 500' "six values 0..1000, five research totals"
api PUT /api/operations/spending '{"level":600}'
expect_status 400
check '.code == "operations.spending_out_of_range"' "a level outside -500..500 is refused"
api PUT /api/operations/spending '{"level":-100}'
expect_status 200
check '.spendingChangeableAt != null and (.values | length) == 6' "spending level set, cooldown running"
api PUT /api/operations/spending '{"level":-50}'
expect_status 409
check '.code == "operations.spending_change_cooldown" and .changeableAt != null' "a second change within a game day is refused"

step "Home shows the standing and the last seven days"
wait_until "Home standing block" home_matches \
  '.standing != null and .standing.stars == 0 and .standing.tier == "NONE" and .standing.gameDay != null'
wait_until "Home seven-day strip with the structural profit" home_matches \
  '.operations != null and (.operations.lastSevenDays | length) >= 1
   and any(.operations.lastSevenDays[]; .structuralProfit != null and .structuralProfit < 0)'

# ----------------------------------------------------- round 10: loan extension (second player)

step "Round 10: extend a MINIBANK loan by one week"
# A fresh 4-week loan, so the step does not depend on how far the round 8 loan has been paid back.
api POST /api/banking/loans '{"bankId":"MINIBANK","principal":100000,"termWeeks":4}'
expect_status 202
EXT_LOAN_ID="$(field .loanId)"
wait_until "the second loan is ACTIVE" status_is "/api/banking/loans/${EXT_LOAN_ID}" ACTIVE
api GET /api/banking/banks
expect_status 200
LONGEST_WEEKS="$(field '[.[] | select(.bankId == "MINIBANK") | .termsWeeks | max][0]')"
[[ "$LONGEST_WEEKS" =~ ^[0-9]+$ ]] || fail "no longest MINIBANK term"
EXTENDED=""
for attempt in 1 2 3 4 5; do
  api GET "/api/banking/loans/${EXT_LOAN_ID}"
  expect_status 200
  check '.status == "ACTIVE"' "the loan is still ACTIVE"
  if [[ "$(field .paymentPending)" == true ]]; then
    echo "an installment is being paid, trying again"
    sleep 2
    continue
  fi
  WEEKS_BEFORE="$(field .weeksLeft)"
  WEEKLY_BEFORE="$(field .weeklyPayment)"
  CHARGES_BEFORE="$(field .charges)"
  ((WEEKS_BEFORE < LONGEST_WEEKS)) || fail "the loan already runs the longest term (${WEEKS_BEFORE} weeks)"
  api POST "/api/banking/loans/${EXT_LOAN_ID}/extend" '{"weeks":1}'
  if [[ "$STATUS" == 409 && "$(field .code)" == banking.payment_pending ]]; then
    echo "an installment started meanwhile, trying again"
    sleep 2
    continue
  fi
  expect_status 200
  check ".weeksLeft == $((WEEKS_BEFORE + 1)) and .weeklyPayment <= ${WEEKLY_BEFORE} and .charges >= ${CHARGES_BEFORE}
         and .total == .principal + .charges" "one week more, a lower or equal weekly payment, charges kept or grown"
  EXTENDED=yes
  break
done
[[ -n "$EXTENDED" ]] || fail "an installment kept the loan busy"
# weeksLeft >= 1, so extending by the longest term always passes it (and no installment can race this).
api POST "/api/banking/loans/${EXT_LOAN_ID}/extend" "$(jq -nc --argjson w "$LONGEST_WEEKS" '{weeks: $w}')"
expect_status 400
check '.code == "banking.invalid_term"' "an extension past the longest term (${LONGEST_WEEKS} weeks) is refused"

SECOND_USER="$USERNAME"

# ------------------------------- round 12: rating, structural forecast and a market loan (second player)

step "Round 12: the second player's credit rating starts at BB, score 25"
api GET /api/banking/rating
expect_status 200
check '.rating == "BB" and .score == 25 and .ratingFloor == 20 and .nextRatingAt == 30
       and .marketCapacity == 500000 and .marketOutstanding == 0 and .pending == null and .judgements == []' \
  "BB at 25, capacity 500,000, nothing pending"

step "Round 12: the structural forecast has four days"
api GET /api/operations/forecast
expect_status 200
check '.gameDay != null and (.days | length) == 4
       and all(.days[]; .structuralProfit == .turnover - .flightCosts - .loanCharges - .payroll)
       and all(.days[1:][]; .kind == "ESTIMATE") and (.days[0].kind == "ACTUAL" or .days[0].kind == "ESTIMATE")' \
  "yesterday, today, tomorrow and today + 8, each with its five columns"
MARKET_FORECAST="$(field '.days[3].structuralProfit')"
[[ "$MARKET_FORECAST" =~ ^-?[0-9]+$ ]] || fail "no today + 8 estimate"
echo "today + 8 estimate: ${MARKET_FORECAST}"

step "Round 12: a 100,000 market loan over 4 weeks with the today + 8 estimate as its forecast"
api GET '/api/banking/market-quote?bankId=MINIBANK&principal=100000&termWeeks=4'
expect_status 200
check '.bankId == "MINIBANK" and .principal == 100000 and .termWeeks == 4 and .rating == "BB"
       and .ratingAdjustmentBp == 100 and .forecastGameDay != null' "the quote carries the BB adjustment (+100 bp)"
MARKET_REQUEST="$(jq -nc --argjson f "$MARKET_FORECAST" '{bankId: "MINIBANK", principal: 100000, termWeeks: 4, forecast: $f}')"
api POST /api/banking/market-loans "$MARKET_REQUEST"
expect_status 202
check ".kind == \"MARKET\" and .principal == 100000 and .forecast.forecast == ${MARKET_FORECAST}
       and .forecast.actual == null and .forecast.scoreChange == null" "market loan accepted, its forecast unjudged"
MARKET_LOAN_ID="$(field .loanId)"
wait_until "the market loan is ACTIVE" status_is "/api/banking/loans/${MARKET_LOAN_ID}" ACTIVE
check '.kind == "MARKET" and .forecast.scoreChange == null' "the loan is a market loan waiting for its forecast day"
api POST /api/banking/market-loans "$MARKET_REQUEST"
expect_status 409
check '.code == "banking.forecast_pending"' "a second market loan is refused while the first forecast waits"
api GET /api/banking/rating
expect_status 200
check ".pending.loanId == \"${MARKET_LOAN_ID}\" and .pending.forecast == ${MARKET_FORECAST}" "the rating shows the pending forecast"
# The judgement needs about nine game days; it is awaited at the end, after the round 11 player.
SECOND_TOKEN="$TOKEN"

# ------------------------------------- round 11: multiple-aircraft orders (a third, fresh player)
# The second player cannot afford three aircraft (MINIBANK lends at most 2,000,000 and the AL-140 took
# 3,600,000), so the orders run with a fresh player: 5,000,000 CASH, no loan, no hub, no flights. Its new
# aircraft bring staff jobs, so the cash check adds the staff category as cash_matches_with_flights does.

step "Round 11: a third, fresh player"
register_and_login e2e_r11
wait_until "wallet opened" wallet_matches '.cash > 0'
R11_CASH_START="$(field .cash)"
echo "cash at start: ${R11_CASH_START}"
api GET /api/fleet/models
expect_status 200
KS40_UNITS="$(field '[.[] | select(.modelId == "KS-40")][0].cabinUnits')"
[[ "$KS40_UNITS" =~ ^[0-9]+$ ]] || fail "KS-40 is not in the catalogue"

step "Round 11: a quote for 3 KS-40 carries 300 bp off each"
api GET '/api/fleet/orders/quote?modelId=KS-40&quantity=3'
expect_status 200
check '.modelId == "KS-40" and .quantity == 3 and .discountBp == 300 and .capBp == 600
       and .unitPrice == .listPrice - ((.listPrice * 300 / 10000) | floor)
       and .total == 3 * .unitPrice' "150 bp per extra aircraft, cap 600, unit price floored"
QUOTED_TOTAL="$(field .total)"
(( QUOTED_TOTAL <= R11_CASH_START )) || fail "the quote (${QUOTED_TOTAL}) is more than the starting cash"

step "Round 11: order 3 KS-40, one debit, three aircraft"
R11_ORDER="$(jq -nc --argjson e "$KS40_UNITS" '{modelId: "KS-40", economy: $e, business: 0, first: 0, quantity: 3}')"
api POST /api/fleet/orders "$R11_ORDER"
expect_status 202
check ".status == \"PAYMENT_PENDING\" and .quantity == 3 and .discountBp == 300 and .total == ${QUOTED_TOTAL}
       and .created == 0 and (.aircraftIds | length) == 0" "order accepted, waiting for its payment"
ORDER_ID="$(field .orderId)"
wait_until "order COMPLETED (one aircraft per fulfilment step)" status_is "/api/fleet/orders/${ORDER_ID}" COMPLETED
check '.created == 3 and (.aircraftIds | length) == 3 and (.aircraftIds | unique | length) == 3' \
  "three distinct aircraft created"
for aircraft_id in $(field '.aircraftIds[]'); do
  api GET "/api/fleet/aircraft/${aircraft_id}"
  expect_status 200
  check ".aircraftId == \"${aircraft_id}\" and .modelId == \"KS-40\"" "aircraft ${aircraft_id} is a KS-40"
done
wait_until "cash down by the order total (plus the staff category)" \
  cash_matches_with_flights "$((R11_CASH_START - QUOTED_TOTAL))"
api GET '/api/wallets/me/summary'
expect_status 200
check "any(.byCategory[]; .category == \"aircraft\" and .net == -${QUOTED_TOTAL} and .count == 1)" \
  "one aircraft.purchase debit for the whole order"

step "Round 11: 11 aircraft in one order are refused"
api POST /api/fleet/orders "$(jq -c '.quantity = 11' <<<"$R11_ORDER")"
expect_status 400
check '.code == "fleet.invalid_quantity"' "an order is for 1 to 10 aircraft"
api GET '/api/fleet/orders/quote?modelId=KS-40&quantity=11'
expect_status 400
check '.code == "fleet.invalid_quantity"' "the quote refuses 11 too"

THIRD_USER="$USERNAME"

# ------------------------------------- round 13: cargo and the staff perks (the fourth player)

step "Round 13: a hub at DXB and a route to BOM; cargo is locked"
TOKEN="$FOURTH_TOKEN"
api POST /api/network/hubs '{"iata":"DXB"}'
expect_status 202
api POST /api/network/routes '{"from":"DXB","to":"BOM"}'
expect_status 202
CARGO_ROUTE_ID="$(field .routeId)"
wait_until "route DXB-BOM ACTIVE" status_is "/api/network/routes/${CARGO_ROUTE_ID}" ACTIVE
wait_until "cargo knows the route, still locked" cargo_matches "" \
  ".unlocked == false and any(.routes[]; .routeId == \"${CARGO_ROUTE_ID}\" and .demandPerDay > 0
   and .rate == .referenceRate and .nextRate == null and .capacityPerDay == 0 and .freighters == 0)"
check '.characteristics == {"TRANSIT": 500, "COVERAGE": 500} and .passengerDemandPenaltyBp == 0' "neutral characteristics, no penalty"
CARGO_RATE=$(($(field '.routes[0].referenceRate') + 10))
api PUT "/api/cargo/routes/${CARGO_ROUTE_ID}/rate" "{\"rate\":${CARGO_RATE}}"
expect_status 409
check '.code == "cargo.not_unlocked"' "no rate change before GEN-CARGO-1"

step "Round 13: research the cargo option, then the KF-20 freighter"
do_research GEN-CARGO-1 800000
wait_until "cargo is unlocked" cargo_matches "" '.unlocked == true'
wait_until "KF-20 is still locked in fleet" model_locked_is KF-20 true
do_research CRG-KF-20 500000
wait_until "fleet unlocked KF-20" model_locked_is KF-20 false
check 'any(.[]; .modelId == "KF-20" and .cargoTonnes == 20 and .cabinUnits == 0)' "a KF-20 carries 20 t and no passengers"

step "Round 13: buy a KF-20 without seats and fly it to BOM every day"
api POST /api/fleet/aircraft '{"modelId":"KF-20","economy":10,"business":0,"first":0}'
expect_status 400
check '.code == "fleet.invalid_cabin"' "a freighter has no seats"
api POST /api/fleet/aircraft '{"modelId":"KF-20","economy":0,"business":0,"first":0}'
expect_status 202
FREIGHTER_ID="$(field .aircraftId)"
wait_until "freighter IN_DELIVERY" status_is "/api/fleet/aircraft/${FREIGHTER_ID}" IN_DELIVERY
wait_until "freighter IN_SERVICE (test delivery time)" status_is "/api/fleet/aircraft/${FREIGHTER_ID}" IN_SERVICE
api PUT "/api/fleet/aircraft/${FREIGHTER_ID}/schedule" \
  "$(jq -nc --arg r "$CARGO_ROUTE_ID" '{routeId: $r, departures: [range(0; 7) | . * 1440 + 360]}')"
expect_status 200
wait_until "cargo counts the freighter on DXB-BOM" cargo_matches "" '.routes[0].freighters == 1'

step "Round 13: the cargo rate and a specialised service, from the next game day"
api PUT "/api/cargo/routes/${CARGO_ROUTE_ID}/rate" "{\"rate\":${CARGO_RATE}}"
expect_status 200
check ".nextRate == ${CARGO_RATE} and .rateChangeableAt != null" "the rate applies from the next game day"
api PUT /api/cargo/services/BONDED_WAREHOUSE '{"setting":1}'
expect_status 200
check '(.services | length) == 6 and any(.services[]; .serviceId == "BONDED_WAREHOUSE" and .setting == 0
       and .nextSetting == 1 and .effectiveFrom != null)' "BONDED_WAREHOUSE changes to +1 from the next game day"
api PUT /api/cargo/services/BONDED_WAREHOUSE '{"setting":2}'
expect_status 409
check '.code == "cargo.setting_locked"' "+2 needs CRG-SVC-BONDED_WAREHOUSE"
wait_until "the penalty of 100 bp applies" cargo_matches /services '.passengerDemandPenaltyBp == 100'

step "Round 13: a cargo day is settled and paid into the wallet"
SAVED_TIMEOUT="$TIMEOUT"
TIMEOUT=$((TIMEOUT > 240 ? TIMEOUT : 240))
wait_until "a SETTLED cargo day with tonnes" cargo_matches '/results?days=7' \
  'any(.[]; .status == "SETTLED" and .tonnes > 0 and .net > 0)'
check 'all(.[]; .net == .revenue - .flightCosts - .serviceCost)' "net = revenue - flight costs - service cost"
wait_until "a cargo.revenue credit in the cargo category" cargo_revenue_credited
TIMEOUT="$SAVED_TIMEOUT"

step "Round 13: GEN-STAFF-1 makes hiring 20 % cheaper"
do_research GEN-STAFF-1 500000
wait_until "staff shows the hiring perk" staff_matches \
  '.perks.hiringDiscountPercent == 20 and .wages.hiringCost == 240'

# ------------------------------------- round 12: the market loan's judgement (second player again)

step "Round 12: the second player's forecast is judged once (about nine game days)"
TOKEN="$SECOND_TOKEN"
SAVED_TIMEOUT="$TIMEOUT"
TIMEOUT=$((TIMEOUT > 360 ? TIMEOUT : 360))
wait_until "the market loan's forecast judged" rating_matches \
  ".pending == null and any(.judgements[]; .loanId == \"${MARKET_LOAN_ID}\" and .scoreChange != null)"
TIMEOUT="$SAVED_TIMEOUT"
check "(.judgements | length) == 1 and .judgements[0].forecast == ${MARKET_FORECAST}
       and (.judgements[0].scoreChange as \$c | [-10, -5, -2, 0, 2, 4] | any(. == \$c))
       and .score == ([0, ([69, 25 + .judgements[0].scoreChange] | min)] | max)
       and .judgements[0].ratingAfter == .rating" "judged once, one of the six score changes, the score moved by it"
api GET "/api/banking/loans/${MARKET_LOAN_ID}"
expect_status 200
check '.kind == "MARKET" and .forecast.scoreChange != null' "the loan carries its judged forecast"

echo
echo "E2E SMOKE PASSED (users ${FIRST_USER}, ${SECOND_USER}, ${THIRD_USER} and ${FOURTH_USER})"
