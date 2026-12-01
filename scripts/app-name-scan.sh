#!/usr/bin/env bash
# C-02 / D-17: the working name is one config value. Fails if the current APP_NAME value appears
# (case-sensitive) in app source or any *.kts outside gradle.properties.
# Exit: 0 clean, 1 hit (printed), 2 error. Pitfall P2: git grep exits 0 on a match, 1 on none.
set -uo pipefail
cd "$(dirname "$0")/.." || { echo "APP-NAME-SCAN: error cd"; exit 2; }

if [ -n "${APP_NAME+x}" ]; then
  value="$APP_NAME"
else
  value="$(grep '^APP_NAME=' gradle.properties | head -1 | cut -d= -f2-)"
fi
if [ -z "$value" ]; then
  echo "APP-NAME-SCAN: error empty APP_NAME"
  exit 2
fi

git grep --untracked -n -F -e "$value" -- shared androidApp desktopApp '*.kts' ':!gradle.properties'
rc=$?
case $rc in
  0) echo "APP-NAME-SCAN: FAIL literal APP_NAME value found above; use AppConfig.APP_NAME"; exit 1 ;;
  1) echo "APP-NAME-SCAN: clean"; exit 0 ;;
  *) echo "APP-NAME-SCAN: error $rc"; exit 2 ;;
esac
