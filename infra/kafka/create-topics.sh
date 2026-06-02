#!/bin/bash
# Script to create Kafka topics manually if needed.
# Usage: ./create-topics.sh

echo "Waiting for Kafka to be ready..."
sleep 10

echo "Creating Kafka topics..."

# Topics to create
TOPICS=(
  "user.registered"
  "movie.clicked"
  "movie.watched"
  "movie.rated"
  "recommendation.generated"
)

for topic in "${TOPICS[@]}"; do
  docker exec -t movie_kafka kafka-topics \
    --create \
    --if-not-exists \
    --bootstrap-server localhost:9092 \
    --partitions 1 \
    --replication-factor 1 \
    --topic "$topic"
done

echo "All topics created successfully!"
