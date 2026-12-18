#!/usr/bin/env bash
set -euo pipefail

ROOT="${1:-$PWD/build/rootfs}"
ARCH=arm64
SUITE=noble
MIRROR=https://ports.ubuntu.com/ubuntu-ports

sudo apt-get update
sudo apt-get install -y debootstrap zstd binutils
sudo rm -rf "$ROOT"
sudo mkdir -p "$ROOT"
sudo debootstrap --arch="$ARCH" --variant=minbase "$SUITE" "$ROOT" "$MIRROR"
sudo cp /etc/resolv.conf "$ROOT/etc/resolv.conf"

# OpenJDK's package post-install hooks invoke Java tools which require /proc.
# Mount the host pseudo-filesystems for chroot package configuration, then
# unmount them before creating the distributable rootfs archive.
cleanup_chroot_mounts() {
  sudo umount -l "$ROOT/proc" 2>/dev/null || true
}
# debootstrap creates the standard device nodes; do not bind the host /dev
# into the guest, so no host mount can leak into the distributable archive.
for spec in "null 1 3" "zero 1 5" "random 1 8" "urandom 1 9" "tty 5 0"; do
  set -- $spec
  if [ ! -e "$ROOT/dev/$1" ]; then
    sudo mknod -m 666 "$ROOT/dev/$1" c "$2" "$3"
  fi
done
sudo mkdir -p "$ROOT/dev/pts" "$ROOT/dev/shm"
sudo chmod 1777 "$ROOT/dev/shm"
sudo mount -t proc proc "$ROOT/proc"
trap cleanup_chroot_mounts EXIT

sudo tee "$ROOT/etc/apt/sources.list.d/ubuntu.sources" >/dev/null <<'SOURCES'
Types: deb
URIs: https://ports.ubuntu.com/ubuntu-ports
Suites: noble noble-updates noble-backports noble-security
Components: main universe restricted multiverse
Signed-By: /usr/share/keyrings/ubuntu-archive-keyring.gpg
SOURCES
sudo install -m 0755 /dev/stdin "$ROOT/usr/sbin/policy-rc.d" <<'POLICY'
#!/bin/sh
exit 101
POLICY

sudo chroot "$ROOT" /usr/bin/env DEBIAN_FRONTEND=noninteractive apt-get update
sudo chroot "$ROOT" /usr/bin/env DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
  ca-certificates locales tzdata \
  openjdk-17-jdk \
  xvfb xauth x11-utils x11-xserver-utils \
  libx11-6 libxext6 libxrender1 libxtst6 libxi6 libxrandr2 \
  libxinerama1 libxcursor1 libxfixes3 libxkbcommon0 \
  libgl1 libegl1 libgbm1 mesa-vulkan-drivers \
  libasound2t64 libgmp10 libmpfr6 fontconfig fonts-noto-core fonts-noto-cjk \
  procps iproute2 xkb-data

# GeoGebra's desktop UI must render CJK labels and accept Chinese input.
sudo chroot "$ROOT" /bin/sh -c "sed -i 's/^# zh_CN.UTF-8 UTF-8/zh_CN.UTF-8 UTF-8/' /etc/locale.gen && locale-gen zh_CN.UTF-8"
sudo chroot "$ROOT" /usr/bin/env DEBIAN_FRONTEND=noninteractive apt-get clean
sudo rm -rf "$ROOT/var/lib/apt/lists/"* "$ROOT/var/cache/apt/archives/"*
sudo rm -f "$ROOT/usr/sbin/policy-rc.d" "$ROOT/etc/resolv.conf"
sudo mkdir -p "$ROOT/opt/geogebra" "$ROOT/run" "$ROOT/tmp/.X11-unix"
sudo chmod 1777 "$ROOT/tmp" "$ROOT/tmp/.X11-unix"

sudo file "$ROOT/usr/lib/jvm/java-17-openjdk-arm64/bin/java"
sudo chroot "$ROOT" /usr/bin/java -version
sudo chroot "$ROOT" /usr/bin/Xvfb -help >/dev/null 2>&1 || true

# Exercise the Linux Swing/AWT stack in a virtual X11 display before packaging.
sudo tee "$ROOT/tmp/AwtSmoke.java" >/dev/null <<'JAVA'
import java.awt.GraphicsEnvironment;
import java.awt.Robot;
import java.awt.Rectangle;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;

public class AwtSmoke {
    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) throw new IllegalStateException("headless AWT");
        SwingUtilities.invokeAndWait(() -> {
            JFrame frame = new JFrame("GeoGebra Linux AWT smoke test");
            frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            frame.add(new JLabel("Swing/AWT initialized"));
            frame.setSize(480, 160);
            frame.setLocation(20, 20);
            frame.setVisible(true);
        });
        Thread.sleep(500);
        var image = new Robot().createScreenCapture(new Rectangle(0, 0, 640, 480));
        if (image.getWidth() != 640 || image.getHeight() != 480) {
            throw new IllegalStateException("AWT Robot capture failed");
        }
        System.out.println("PASS: Swing window created and AWT Robot captured X11 framebuffer");
        System.exit(0);
    }
}
JAVA
sudo chroot "$ROOT" /usr/bin/xvfb-run -a -s '-screen 0 1280x800x24' /usr/bin/java /tmp/AwtSmoke.java
sudo rm -f "$ROOT/tmp/AwtSmoke.java"
cleanup_chroot_mounts
trap - EXIT
if findmnt -rn -o TARGET | awk -v prefix="$ROOT/" 'index($0, prefix) == 1 { found=1 } END { exit !found }'; then
  echo "A host filesystem is still mounted inside the Linux rootfs; refusing to archive it." >&2
  findmnt -R "$ROOT" >&2 || true
  exit 1
fi

OUT="$(dirname "$ROOT")/ubuntu-noble-arm64-rootfs.tar.zst"
# Device nodes are supplied by the Android host through PRoot's /dev bind.
# Excluding them keeps the archive extractable by Android apps without CAP_MKNOD.
sudo tar --numeric-owner --xattrs --exclude='./dev/*' -C "$ROOT" -I 'zstd -T0 -10' -cf "$OUT" .
sudo chown "$(id -u):$(id -g)" "$OUT"
sha256sum "$OUT" > "$OUT.sha256"
