#!/bin/bash
# Runs XcodeGen, installing it first if this machine doesn't have it. GitHub's Macs have Homebrew; Manan's Mac mini
# (the self-hosted runner, no Homebrew, no admin password) gets the release binary in ~/.local/xcodegen instead.
set -e
if ! command -v xcodegen >/dev/null 2>&1; then
  if [ -x "$HOME/.local/xcodegen/bin/xcodegen" ]; then :
  elif command -v brew >/dev/null 2>&1; then brew install xcodegen
  else
    tmp=$(mktemp -d)
    curl -fsSL -o "$tmp/x.zip" https://github.com/yonaskolb/XcodeGen/releases/latest/download/xcodegen.zip
    unzip -q "$tmp/x.zip" -d "$tmp"
    rm -rf "$HOME/.local/xcodegen"; mkdir -p "$HOME/.local"
    mv "$(dirname "$(dirname "$(find "$tmp" -type f -name xcodegen -perm -u+x | head -1)")")" "$HOME/.local/xcodegen"
    rm -rf "$tmp"
  fi
  export PATH="$HOME/.local/xcodegen/bin:$PATH"
fi
xcodegen "$@"
