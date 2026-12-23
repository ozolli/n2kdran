#!/bin/sh
# Génère docs/manuel/n2kdran-manuel.pdf à partir de manuel.html.
# Usage : sh build.sh   (depuis docs/manuel)
set -e
cd "$(dirname "$0")"
sh annoter.sh
# WeasyPrint (paquet weasyprint), sinon Chromium.
if command -v weasyprint >/dev/null 2>&1; then
    weasyprint -q manuel.html n2kdran-manuel.pdf
else
    chromium --headless --disable-gpu --no-pdf-header-footer \
        --print-to-pdf="$PWD/n2kdran-manuel.pdf" "file://$PWD/manuel.html" 2>/dev/null
fi
echo "PDF : $PWD/n2kdran-manuel.pdf"
