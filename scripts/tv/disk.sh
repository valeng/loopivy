# Runs on the TV. "on" makes a small test drive inside the TV, with the videos from test-drive, and "off" takes it away,
# as if it was pulled out. "out" ejects it, and "in" brings the same drive back. "look" shows what is in the folder
# that Android gives apps on it, and whether the videos are still the same.
# For testing "Add from USB" without a real drive. Android's own tests use the same virtual disk.
# "on" formats a disk, so it does nothing while a real drive is plugged in, and touches only a disk of the kind 7: a file
# that acts as a disk. A USB drive is of the kind 8.
FILES=/data/local/tmp/test-drive
case "$1" in
  on)
    if [ -n "$(sm list-disks)" ]; then echo "A drive is plugged in. Nothing done."; exit 1; fi
    sm set-virtual-disk true
    for i in 1 2 3 4 5 6 7 8 9 10; do DISK=$(sm list-disks); [ -n "$DISK" ] && break; sleep 1; done
    case "$DISK" in
      *" "* | *"
"*) echo "More than one disk: $DISK. Nothing formatted."; exit 1 ;;
      disk:7,*) sm partition "$DISK" public ;;
      *) echo "Not a test disk: $DISK. Nothing formatted."; exit 1 ;;
    esac
    for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
      ID=$(sm list-volumes public | grep ' mounted ' | cut -d' ' -f3)
      [ -n "$ID" ] && break
      sleep 1
    done
    [ -n "$ID" ] || { echo "The test drive did not start."; sm list-volumes all; exit 1; }
    cp -r $FILES/* "/storage/$ID/" && ls -lR "/storage/$ID"
    ;;
  out)
    for ID in $(sm list-volumes public | grep '^public:7,.* mounted ' | cut -d' ' -f1); do sm unmount "$ID"; done
    sm list-volumes public
    ;;
  in)
    for ID in $(sm list-volumes public | grep '^public:7,.* unmounted ' | cut -d' ' -f1); do sm mount "$ID"; done
    sm list-volumes public
    ;;
  look)
    for ID in $(sm list-volumes public | grep '^public:7,.* mounted ' | cut -d' ' -f3); do
      cd "/storage/$ID" || exit 1
      (cd "$FILES" && find . -type f) | while read -r F; do
        if cmp "$FILES/$F" "$F"; then echo "Same: $F"; else echo "Changed: $F"; fi
      done
      ls -lR Android/data
      df .
    done
    ;;
  off)
    sm set-virtual-disk false
    rm -rf $FILES
    sleep 2
    sm list-volumes all
    ;;
esac
