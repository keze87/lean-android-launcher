#!/usr/bin/env bash
# ============================================================================
# Qué hace: Compila el APK release (solo si hubo cambios o con --force) y
#           después pregunta en qué dispositivo(s) instalar por ADB (USB o TCP).
# Cómo se usa: ./deploy.sh [--force | -f]
# ============================================================================
set -euo pipefail

APK_PATH="app/build/outputs/apk/release/app-release.apk"
FORCE_BUILD=0

for arg in "$@"; do
  case "$arg" in
    -f|--force)
      FORCE_BUILD=1
      ;;
    -h|--help)
      echo "Uso: ./deploy.sh [--force | -f]"
      echo "  -f, --force   Fuerza la recompilación del APK release aunque no haya cambios."
      exit 0
      ;;
    *)
      echo "Opción desconocida: $arg (usá --help para ver las opciones)."
      exit 1
      ;;
  esac
done

if ! command -v adb >/dev/null 2>&1; then
  echo "Error: 'adb' no está instalado o no se encuentra en el PATH."
  exit 1
fi

needs_rebuild() {
  [[ "$FORCE_BUILD" -eq 1 ]] && return 0
  [[ ! -f "$APK_PATH" ]] && return 0

  local inputs=(
    app/src
    app/build.gradle.kts
    app/proguard-rules.pro
    build.gradle.kts
    settings.gradle.kts
    gradle.properties
    gradle/libs.versions.toml
  )
  [[ -f keystore.properties ]] && inputs+=(keystore.properties)

  local existing=()
  for path in "${inputs[@]}"; do
    [[ -e "$path" ]] && existing+=("$path")
  done

  [[ -n "$(find "${existing[@]}" -type f -newer "$APK_PATH" -print -quit)" ]]
}

if needs_rebuild; then
  echo "==> Compilando el módulo :app (Release)..."
  chmod +x ./gradlew
  ./gradlew --stacktrace :app:assembleRelease
else
  echo "==> Sin cambios desde el último build; reutilizando $APK_PATH (usá --force para recompilar)."
fi

if [[ ! -f "$APK_PATH" ]]; then
  echo "Error: No se encontró el APK en $APK_PATH"
  exit 1
fi

SERIALS=()
DEVICE_LABELS=()

while IFS= read -r line; do
  [[ -z "$line" || "$line" == "List of devices attached"* ]] && continue

  serial=$(awk '{print $1}' <<< "$line")
  state=$(awk '{print $2}' <<< "$line")

  if [[ "$state" == "device" ]]; then
    model=$(grep -oE 'model:[^ ]+' <<< "$line" | cut -d: -f2 || true)
    if [[ "$serial" == *:* ]]; then
      tipo="TCP"
    else
      tipo="USB"
    fi
    SERIALS+=("$serial")
    DEVICE_LABELS+=("[$tipo] $serial${model:+ ($model)}")
  fi
done < <(adb devices -l)

TARGETS=()
LABELS=()

if (( ${#SERIALS[@]} > 0 )); then
  LABELS+=("Todos los dispositivos conectados (${#SERIALS[@]}) [por defecto]")
  LABELS+=("${DEVICE_LABELS[@]}")
fi

LABELS+=("Conectar nuevo dispositivo por TCP...")
LABELS+=("Salir")

echo "Seleccioná el dispositivo destino (Enter para instalar en todos):"
for i in "${!LABELS[@]}"; do
  echo "$((i + 1))) ${LABELS[$i]}"
done

while true; do
  read -rp "Opción [1]: " reply
  reply="${reply:-1}"

  if ! [[ "$reply" =~ ^[0-9]+$ ]]; then
    echo "Opción inválida, intentá de nuevo."
    continue
  fi

  idx=$((reply - 1))
  if (( idx < 0 || idx >= ${#LABELS[@]} )); then
    echo "Opción inválida, intentá de nuevo."
    continue
  fi

  opt="${LABELS[$idx]}"
  if [[ "$opt" == "Salir" ]]; then
    exit 0
  elif [[ "$opt" == "Conectar nuevo dispositivo por TCP..." ]]; then
    read -rp "Ingresá IP[:PUERTO] (ej. 192.168.1.50 o 192.168.1.50:41235): " input_addr
    [[ -z "$input_addr" ]] && { echo "Dirección vacía."; exit 1; }
    [[ "$input_addr" != *:* ]] && input_addr="${input_addr}:5555"

    echo "==> Conectando a $input_addr..."
    adb connect "$input_addr"

    if ! adb devices | grep -qE "^${input_addr}[[:space:]]+device$"; then
      echo "Error: No se pudo conectar a $input_addr."
      exit 1
    fi
    TARGETS=("$input_addr")
    break
  elif (( ${#SERIALS[@]} > 0 && idx == 0 )); then
    TARGETS=("${SERIALS[@]}")
    break
  else
    serial_idx=$(( ${#SERIALS[@]} > 0 ? idx - 1 : idx ))
    TARGETS=("${SERIALS[$serial_idx]}")
    break
  fi
done

echo "==> Destinos seleccionados: ${TARGETS[*]}"
for target in "${TARGETS[@]}"; do
  echo "==> Instalando $APK_PATH en $target..."
  adb -s "$target" install -r "$APK_PATH"
done

echo "==> ¡Instalación completada!"
