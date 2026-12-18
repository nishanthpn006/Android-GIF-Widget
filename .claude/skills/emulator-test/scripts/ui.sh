#!/bin/bash
# ui.sh dump            -> list visible texts/descs with centers
# ui.sh tap "Text"      -> tap the first element whose text or content-desc equals Text
A=/opt/android-sdk/platform-tools/adb
dump() {
  $A shell rm -f /sdcard/ui.xml  # never read a stale dump when a dump fails
  for i in 1 2 3; do
    $A shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && break
    sleep 3
  done
  $A shell cat /sdcard/ui.xml | python3 -I -c '
import sys,re
x=sys.stdin.read()
for m in re.finditer(r"<node [^>]*>", x):
    n=m.group(0)
    t=re.search(r" text=\"([^\"]*)\"",n).group(1); d=re.search(r"content-desc=\"([^\"]*)\"",n).group(1)
    b=re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"",n)
    if (t or d) and b:
        x1,y1,x2,y2=map(int,b.groups()); print(f"{(x1+x2)//2},{(y1+y2)//2}\t{t}\t{d}")
'
}
case "$1" in
  dump) dump ;;
  tap)
    line=$(dump | awk -F'\t' -v t="$2" '$2==t || $3==t {print; exit}')
    if [ -z "$line" ]; then echo "NOT FOUND: $2"; exit 1; fi
    xy=${line%%$'\t'*}; $A shell input tap ${xy%,*} ${xy#*,}; echo "tapped $2 at $xy" ;;
esac
