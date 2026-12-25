#!/bin/bash
# Puts the keychain list back and removes the temporary keychain and profiles tf-mini.sh made.
W="$RUNNER_TEMP/tf"
[ -f "$W/oldkc.txt" ] && security list-keychains -d user -s $(cat "$W/oldkc.txt")
security delete-keychain "$W/tf.keychain-db" 2>/dev/null || true
[ -f "$W/installed.txt" ] && while read -r f; do rm -f "$f"; done < "$W/installed.txt"
rm -rf "$W"
echo "TF| keychain list put back, temporary keychain and profiles removed" >> tf.log
