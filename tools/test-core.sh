#!/bin/sh
set -e
cd "$(dirname "$0")/.."
sh tools/check-core.sh
J=build/core-check
javac -Xlint:-options -cp $J -d $J $(find core/src/modern core/src/test -name '*.java')
java -cp $J caldoris.hearth.net.NetSelfTest
java -cp $J caldoris.hearth.crypto.CryptoSelfTest
java -Dhearth.pureCrypto=1 -cp $J caldoris.hearth.crypto.PurePathTest
