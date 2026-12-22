#!/usr/bin/env bash
# Make the Pi a Wi-Fi access point with NetworkManager. It starts at every boot.
#
#   sudo ARMADRILLO_PSK='choose-a-password' deploy/setup_hotspot.sh
#
# Pi address 10.42.0.1 (the app's default). DHCP for phones comes from "shared" mode.
# WARNING: wlan0 leaves any current Wi-Fi network, so an SSH session over Wi-Fi
# will drop. Use Ethernet or a keyboard. Undo with:
#   sudo nmcli connection delete armadrillo-ap
set -euo pipefail

SSID="${ARMADRILLO_SSID:-ARMADRILLO}"
PSK="${ARMADRILLO_PSK:-}"
IFACE="${ARMADRILLO_IFACE:-wlan0}"
ADDRESS="10.42.0.1/24"
NAME="armadrillo-ap"

[[ $EUID -eq 0 ]] || { echo "run with sudo" >&2; exit 1; }
(( ${#PSK} >= 8 )) || { echo "set ARMADRILLO_PSK (8+ characters)" >&2; exit 1; }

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
    connection.autoconnect yes \
    connection.autoconnect-priority 100
nmcli connection up "$NAME"
echo "Hotspot '$SSID' up. App: host 10.42.0.1 port 8080, video http://10.42.0.1:8081/stream"
