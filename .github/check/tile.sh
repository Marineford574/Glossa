#!/bin/sh
# On the emulator: the tile in the quick settings is added and tapped, and the small look-up opens over the screen (25 Dec 2026).
T='com.batchmine.pocket/com.batchmine.pocket.Quick\$Tile'
adb shell input keyevent KEYCODE_HOME; sleep 1
adb shell "cmd statusbar add-tile $T"; sleep 2
adb shell cmd statusbar expand-settings; sleep 3
adb shell "cmd statusbar click-tile $T"; sleep 5
adb exec-out screencap -p > screens/8-tile.png
adb shell dumpsys activity activities | grep -m1 'topResumedActivity\|mResumedActivity' | tee screens/tile.txt
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell cmd statusbar collapse
