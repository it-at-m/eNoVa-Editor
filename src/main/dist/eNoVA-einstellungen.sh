#!/bin/sh
set -eu

# Oeffnet nur das Fenster "Einstellungen" des eNoVA-Editors
# (Absender, Zeilenenden der XML-Ausgabe, Adresse der Online-Hilfe).
# Ohne Schreibrechte im Programmverzeichnis zeigt der Dialog die Werte nur an.

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
cd "$SCRIPT_DIR"

export ENOVA_HOME="$SCRIPT_DIR"

exec "$SCRIPT_DIR/app/bin/java" \
    -cp "$SCRIPT_DIR/app/app-libs/*" \
    de.muenchen.enovaeditor.Launcher --einstellungen
