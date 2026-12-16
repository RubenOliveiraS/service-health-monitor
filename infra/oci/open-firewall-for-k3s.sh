#!/bin/sh
# Oracle's Ubuntu images come with an iptables firewall that rejects everything but
# SSH, and also rejects forwarded traffic, which is how traffic reaches the pods. The
# cloud firewall (the security list in network.tf) decides what may reach the machine
# from outside; this script lets through what k3s needs, above Oracle's REJECT rules.
# Runs once, from cloud-init, before k3s is installed.
set -eu

rules=/etc/iptables/rules.v4
# Not an Oracle image, or already done: nothing to change.
[ -f "$rules" ] || exit 0
grep -q -e '--comment k3s' "$rules" && exit 0

# 10.42.0.0/16 is k3s's pod network.
sed -i \
  -e '/^-A INPUT -j REJECT/i -A INPUT -p tcp -m multiport --dports 80,443 -m comment --comment k3s -j ACCEPT' \
  -e '/^-A INPUT -j REJECT/i -A INPUT -s 10.42.0.0/16 -m comment --comment k3s -j ACCEPT' \
  -e '/^-A FORWARD -j REJECT/i -A FORWARD -s 10.42.0.0/16 -m comment --comment k3s -j ACCEPT' \
  -e '/^-A FORWARD -j REJECT/i -A FORWARD -d 10.42.0.0/16 -m comment --comment k3s -j ACCEPT' \
  "$rules"
iptables-restore < "$rules"
