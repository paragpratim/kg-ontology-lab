#!/bin/sh
set -eu

root=$(CDPATH= cd -- "$(dirname "$0")/.." && pwd -P)
state="$root/.llama"
model="$state/Qwen_Qwen3-4B-Instruct-2507-Q4_K_M.gguf"
binary="$state/llama-b13077/llama-server"
archive="$state/llama-b13077-bin-macos-arm64.tar.gz"
label="org.fusadora.kg-ontology-lab.llama.$(printf '%s' "$root" | shasum -a 256 | cut -c1-12)"
port=18081
binary_sha=c482ded2152632a99384d3e54e59fd961e4c70230b10ecad4bb4b2a5dc65d8a9
model_sha=2fde00ce69dd4899c70d020845e2638353015bba0fdf161b3eb965f2bca4464e

checksum() {
  printf '%s  %s\n' "$2" "$1" | shasum -a 256 -c -
}

setup() {
  if [ "$(uname -s)" != Darwin ] || [ "$(uname -m)" != arm64 ]; then
    echo "The pinned llama.cpp build requires macOS on Apple Silicon." >&2
    exit 1
  fi
  mkdir -p "$state"
  if [ ! -x "$binary" ] || [ ! -f "$state/llama-b13077/.installed" ]; then
    curl --fail --location --retry 3 -o "$archive" \
      https://github.com/ggml-org/llama.cpp/releases/download/b13077/llama-b13077-bin-macos-arm64.tar.gz
    checksum "$archive" "$binary_sha"
    tar -xzf "$archive" -C "$state"
    test -x "$binary" || { echo "llama-server not found in the release archive." >&2; exit 1; }
    touch "$state/llama-b13077/.installed"
    rm -f "$archive"
  fi
  if [ ! -f "$model" ]; then
    curl --fail --location --retry 3 -o "$model.part" \
      https://huggingface.co/bartowski/Qwen_Qwen3-4B-Instruct-2507-GGUF/resolve/ae44f08e1392f39c0e474af10c3ff8355c8b6688/Qwen_Qwen3-4B-Instruct-2507-Q4_K_M.gguf
    checksum "$model.part" "$model_sha"
    mv "$model.part" "$model"
  else
    checksum "$model" "$model_sha"
  fi
}

start() {
  setup
  if launchctl list "$label" >/dev/null 2>&1; then
    curl --fail --silent --max-time 2 "http://127.0.0.1:$port/health" >/dev/null || {
      echo "The lab's llama.cpp service is registered but not healthy; see $state/server.log and server.err.log." >&2
      exit 1
    }
    active_model=$(curl --fail --silent --show-error --max-time 2 "http://127.0.0.1:$port/props" |
      plutil -extract model_path raw -o - -) || {
      echo "Could not determine the running llama.cpp model." >&2
      exit 1
    }
    if [ "$active_model" != "$model" ]; then
      echo "The lab's llama.cpp server is running a different model. Run task llm-down, then retry." >&2
      exit 1
    fi
    return
  fi
  if lsof -nP -iTCP:"$port" -sTCP:LISTEN -t >/dev/null 2>&1; then
    echo "Port $port is already in use; refusing to connect to an unrelated service." >&2
    exit 1
  fi
  launchctl submit -l "$label" -o "$state/server.log" -e "$state/server.err.log" -- \
    "$binary" --model "$model" --alias local-java --host 127.0.0.1 --port "$port" \
    --jinja --ctx-size 16384 --parallel 1 --threads 4 --threads-batch 4 \
    --device MTL0 --gpu-layers all --cors-origins "http://host.docker.internal:$port"
  attempts=0
  while [ "$attempts" -lt 120 ]; do
    if curl --fail --silent --max-time 2 "http://127.0.0.1:$port/health" >/dev/null; then
      echo "llama.cpp is ready at http://127.0.0.1:$port"
      return
    fi
    sleep 1
    attempts=$((attempts + 1))
  done
  echo "llama.cpp did not become ready; see $state/server.log and server.err.log." >&2
  launchctl remove "$label"
  exit 1
}

stop() {
  if launchctl list "$label" >/dev/null 2>&1; then
    launchctl remove "$label"
  fi
}

case "${1:-}" in
  setup) setup ;;
  start) start ;;
  stop) stop ;;
  *) echo "Usage: $0 {setup|start|stop}" >&2; exit 2 ;;
esac
