#!/bin/sh
# On the emulator: a PDF that is encrypted without a password and a Kindle book, opened as from the Files app. Both must be among the books afterwards (25 Dec 2026).
# The tests on the computer have parts of Java that Android has not, so only this shows that the PDF reader works on a phone.
A=com.batchmine.pocket
adb push app/src/test/resources/book-locked-open.pdf /sdcard/Download/Knjiga.pdf
adb push coretest/books/m.azw3 /sdcard/Download/Buch.azw3
for f in "Knjiga.pdf application/pdf" "Buch.azw3 application/octet-stream"; do
  set -- $f
  adb shell content call --uri content://media --method scan_file --arg "/storage/emulated/0/Download/$1" > /dev/null
  sleep 2
  id=$(adb shell content query --uri content://media/external/file --projection _id --where "\"_display_name='$1'\"" | sed -n 's/.*_id=\([0-9]*\).*/\1/p' | head -1)
  echo "$1 is file $id"
  adb shell am start -W -a android.intent.action.VIEW -d "content://media/external/file/$id" -t "$2" --grant-read-uri-permission -n $A/.MainActivity
  sleep 12
  adb exec-out screencap -p > "screens/7-$1.png"
done
