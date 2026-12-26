#!/bin/sh
# On the emulator: the first start shows the guide round the app (screens/0-guide.png). Then the guides are switched off, as with "Don't open guides by themselves":
# they would lie over every page, and a video waits while one is open (26 Dec 2026).
P=/data/data/com.batchmine.pocket/shared_prefs/pocket.xml
adb exec-out screencap -p > screens/0-guide.png
adb shell am force-stop com.batchmine.pocket
adb root; sleep 3
adb shell "sed -e 's#<map />#<map></map>#' -e '/name=\"guide_auto\"/d' -e 's#</map>#<boolean name=\"guide_auto\" value=\"false\" /></map>#' $P > /data/local/tmp/p.xml && cat /data/local/tmp/p.xml > $P; grep -c guide_auto $P"
adb shell am start -W -n com.batchmine.pocket/.MainActivity
sleep 5
