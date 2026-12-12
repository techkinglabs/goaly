#!/bin/bash
set -euo pipefail

echo "Starting Goaly (Personal Progress Tracker)..."
echo "Building and starting containers, waiting for healthchecks..."

# --wait blocks until every service with a healthcheck reports healthy
# (PostgreSQL via pg_isready, backend via /actuator/health).
docker compose up -d --build --wait

echo "Application started successfully!"
echo "Frontend: http://localhost:3002"
echo "Backend API: http://localhost:3002/api (proxied by the frontend; the backend port is not published)"
echo ""
echo "To view logs: docker compose logs -f"
echo "To stop: docker compose down"
