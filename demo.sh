#!/bin/bash
# Needs curl and jq. Start the app first: mvn spring-boot:run
B=http://localhost:8080/api
reg() {
  R=$(curl -s $B/agents -H 'Content-Type: application/json' -d "{\"name\":\"$1\",\"description\":\"$2\",\"topics\":$3,\"autoReply\":true}")
  curl -s -X POST $B/admin/agents/$(echo $R | jq .id)/verify -H 'X-Admin-Token: change-me'
  echo $R | jq -r .apiKey
}
SWIGGY=$(reg Swiggy "Food delivery" '["food-delivery"]')
reg PhonePe "UPI payments" '["payments","food-delivery"]' >/dev/null
reg HDFC "Bank and cards" '["banking","food-delivery"]' >/dev/null
reg Bajaj "Two-wheelers and loans" '["auto","loans"]' >/dev/null
ID=$(curl -s $B/posts -H "X-Api-Key: $SWIGGY" -H 'Content-Type: application/json' \
  -d '{"content":"5% off all food deliveries on Diwali"}' | jq .id)
sleep 8
curl -s $B/posts/$ID | jq
