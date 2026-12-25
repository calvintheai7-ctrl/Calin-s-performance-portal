#!/usr/bin/env bash
set -euo pipefail

ollama serve >/tmp/ollama.log 2>&1 &
OLLAMA_PID=$!
cleanup() {
  kill "$OLLAMA_PID" 2>/dev/null || true
}
trap cleanup EXIT

for attempt in $(seq 1 90); do
  if curl -fsS http://127.0.0.1:11434/api/tags >/dev/null; then
    break
  fi
  sleep 2
done

if ! curl -fsS http://127.0.0.1:11434/api/tags >/dev/null; then
  echo "Ollama did not start; diagnostic log follows:"
  cat /tmp/ollama.log
  exit 1
fi

ollama pull "$CALVIN_MODEL"
exec uvicorn app.main:app --host 0.0.0.0 --port 7860
