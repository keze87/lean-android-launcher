#!/usr/bin/env bash
# ============================================================================
# Qué hace: Compila el APK release (si hace falta) e instala por ADB (USB o TCP).
# Cómo usar: ./deploy.sh
# ============================================================================
set -euo pipefail

APK_PATH="app/build/outputs/apk/release/app-release.apk"

if ! command -v adb >/dev/null 2>&1; then
  echo "Error: 'adb' no está instalado o no se encuentra en el PATH."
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
echo "==> Compilando el módulo :app (Release)..."
chmod +x ./gradlew
set -x
./gradlew --stacktrace :app:assembleRelease

if [[ ! -f "$APK_PATH" ]]; then
  echo "Error: No se encontró el APK en $APK_PATH"
  exit 1
fi

for target in "${TARGETS[@]}"; do
  echo "==> Instalando $APK_PATH en $target..."
  adb -s "$target" install -r "$APK_PATH"
done

echo "==> ¡Instalación completada!"