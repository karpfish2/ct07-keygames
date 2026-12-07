#!/bin/bash
# Установка на CT07: выдаёт WRITE_SECURE_SETTINGS, убирает из «режима мыши», запускает сборник.
exec "$(dirname "$0")/scripts/ct07-install.sh" "$(dirname "$0")/build/app.apk" .GamesActivity
