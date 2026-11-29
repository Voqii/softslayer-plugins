#!/bin/sh
# Run python with pillow/numpy/matplotlib in a capped container, from this folder: ./py.sh gen.py
HERE=$(cd "$(dirname "$0")" && pwd)
exec docker run --rm --memory 1g -u $(id -u):$(id -g) -e HOME=/tmp -v "$HERE":/w -v boatcos_pip:/pip -e PYTHONPATH=/pip -w /w python:3.12-slim sh -c 'python -c "import PIL,numpy,matplotlib" 2>/dev/null || pip -q install --target /pip pillow numpy matplotlib >/dev/null 2>&1; python "$@"' -- "$@"
