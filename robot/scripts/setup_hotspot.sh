#!/usr/bin/env bash
# Make the Pi a Wi-Fi access point with NetworkManager.
#
#   sudo ARMADILLO_PSK='choose-a-password' robot/scripts/setup_hotspot.sh
#
# Pi address: 192.168.4.1/24 (DHCP for clients is provided by "shared" mode).
# 192.168.4.1 matters: the app only allows cleartext HTTP (video) to a few
# addresses, and this is one of them.
# WARNING: wlan0 leaves any current Wi-Fi network, so an SSH session over Wi-Fi
# will drop. Use Ethernet or a keyboard. Undo with:
#   sudo nmcli connection delete armadillo-ap
set -euo pipefail

SSID="${ARMADILLO_SSID:-ARMADRILLO_ROBOT}"
PSK="${ARMADILLO_PSK:-}"
IFACE="${ARMADILLO_IFACE:-wlan0}"
ADDRESS="192.168.4.1/24"
NAME="armadillo-ap"

[[ $EUID -eq 0 ]] || { echo "run with sudo" >&2; exit 1; }
(( ${#PSK} >= 8 )) || { echo "set ARMADILLO_PSK (8+ characters)" >&2; exit 1; }

nmcli connection delete "$NAME" >/dev/null 2>&1 || true
nmcli connection add type wifi ifname "$IFACE" con-name "$NAME" ssid "$SSID" autoconnect yes
nmcli connection modify "$NAME" \
    802-11-wireless.mode ap \
    802-11-wireless.band bg \
    wifi-sec.key-mgmt wpa-psk \
    wifi-sec.psk "$PSK" \
    ipv4.method shared \
    ipv4.addresses "$ADDRESS" \
    ipv6.method disabled \
    connection.autoconnect-priority 100
nmcli connection up "$NAME"
echo "Hotspot '$SSID' up. Gateway 192.168.4.1:8080, video http://192.168.4.1:8081/stream"
