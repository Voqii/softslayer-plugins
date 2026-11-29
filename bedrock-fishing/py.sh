#!/bin/sh
# Run python with pillow + pyyaml in a capped container: ./py.sh glyphs.py ...
# $HOME is mounted at the same path, so this folder and the Java pack must both be somewhere under $HOME.
exec docker run --rm --memory 1g -u $(id -u):$(id -g) -e HOME=/tmp -v "$HOME":"$HOME" -v bedrockfish_pip:/pip -e PYTHONPATH=/pip -w "$PWD" python:3.12-slim sh -c 'python -c "import PIL,yaml" 2>/dev/null || pip -q install --target /pip pillow pyyaml >/dev/null 2>&1; python "$@"' -- "$@"
