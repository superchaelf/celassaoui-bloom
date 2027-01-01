#!/bin/bash
# Starts everything: database, Java backend, Python agent and web page. Ctrl+C stops it all.
cd "$(dirname "$0")" || exit 1

for port in 5434 8180 8100 4300; do
  if lsof -nP -iTCP:$port -sTCP:LISTEN >/dev/null 2>&1; then
    echo "Port $port is already in use. Is the app already running?"
    exit 1
  fi
done

[ -d db-local/node_modules ] || (cd db-local && npm ci) || exit 1
[ -d frontend/node_modules ] || (cd frontend && npx -y npm@11 ci) || exit 1
if [ ! -x agent-python/.venv/bin/uvicorn ]; then
  (cd agent-python && python3 -m venv .venv && .venv/bin/pip install -r requirements.txt) || exit 1
fi

PROFILES=local
if [ -n "$ANTHROPIC_API_KEY" ]; then
  PROFILES=local,claude
  echo "ANTHROPIC_API_KEY found: answers are written by Claude."
else
  echo "No ANTHROPIC_API_KEY: demo mode, without generative AI."
fi

PIDS=""
stop() {
  trap - EXIT INT TERM
  kill $PIDS 2>/dev/null
  wait
}
trap stop EXIT
trap 'exit 0' INT TERM

echo "Starting... open http://localhost:4300 in about 30 seconds."
(cd db-local && exec node server.mjs) & PIDS="$PIDS $!"
until nc -z 127.0.0.1 5434 2>/dev/null; do sleep 0.5; done
(cd agent-python && exec .venv/bin/python -m uvicorn agent.api:app --port 8100) & PIDS="$PIDS $!"
(cd backend && SPRING_PROFILES_ACTIVE=$PROFILES exec ./mvnw -q spring-boot:run) & PIDS="$PIDS $!"
until nc -z 127.0.0.1 8180 2>/dev/null; do
  kill -0 "${PIDS##* }" 2>/dev/null || { wait "${PIDS##* }"; echo "The backend stopped. See the messages above."; exit 1; }
  sleep 0.5
done
(cd frontend && exec node node_modules/@angular/cli/bin/ng.js serve) & PIDS="$PIDS $!"

wait
