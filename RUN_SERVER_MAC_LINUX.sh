#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
python3 server/server.py --host 0.0.0.0 --port 8080
