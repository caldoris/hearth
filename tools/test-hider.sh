#!/bin/sh
set -e
cd "$(dirname "$0")/.."
rm -rf build/hider-test && mkdir -p build/hider-test
H=versions/forge-1.8.9/src/main/java/caldoris/hearth/hiding
javac -source 8 -target 8 -Xlint:-options -proc:none -d build/hider-test $H/ChannelFilter.java $H/HideReport.java tools/hider-test/ChannelFilterTest.java
java -cp build/hider-test caldoris.hearth.hiding.ChannelFilterTest
