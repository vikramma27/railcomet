#!/usr/bin/env bash
# Puts the landing page and the working design in one folder: site/build.sh <folder>
set -euo pipefail
cd "$(dirname "$0")/.."
out="${1:-_site}"
mkdir -p "$out/scene" "$out/demo"
cp -r site/index.html site/privacy.html site/site.css site/site.js site/icon.svg site/server.json site/vendor "$out/"
[ -f site/poster.jpg ] && cp site/poster.jpg "$out/"
cp design/data.js design/scene.js design/station.js "$out/scene/"
cp design/* "$out/demo/"
# The design loads three.js and its font from this site instead of from other companies.
sed -i -e 's#https://cdnjs.cloudflare.com/ajax/libs/three.js/r128/three.min.js#../vendor/three.min.js#' -e 's#<link rel="stylesheet" href="https://fonts.googleapis.com[^>]*>#<style>@font-face{font-family:"Anek Latin";src:url(../vendor/anek.woff2) format("woff2");font-weight:100 800;font-stretch:75% 125%}</style>#' "$out/demo/index.html"
touch "$out/.nojekyll"
