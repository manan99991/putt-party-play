#!/bin/bash
# Every Share button is ShareButton (22 Dec: the others opened a sheet on top of a sheet when tapped twice). Fails on any other.
cd "$(dirname "$0")/../../ios" || exit 1
bad=$(grep -rnE "ShareLink\(|UIActivityViewController\(" HandyTools --include=*.swift | grep -vE "^HandyTools/Engines/SharePresenter.swift|:[0-9]+:[[:space:]]*//" || true)
[ -z "$bad" ] || { echo "Use ShareButton (Engines/ShareButton.swift) here:"; echo "$bad"; exit 1; }
echo "One Share button: ok"
