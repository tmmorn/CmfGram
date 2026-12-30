#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if [ ! -d sdk ]; then
  git clone https://github.com/fmctools/cmf-watch-sdk.git sdk
  git -C sdk checkout e9f22df8b9e1960ab20500f0d25522140404bd39
fi
rustup target list --installed | grep -q thumbv7em-none-eabi || rustup target add thumbv7em-none-eabi
rustup component list --installed | grep -q llvm-tools || rustup component add llvm-tools-preview
host=$(rustc -vV | sed -n 's/^host: //p')
objcopy="$(rustc --print sysroot)/lib/rustlib/$host/bin/llvm-objcopy"
(cd watch && WP2_ICON="$PWD/icon.wp2icon" cargo build --locked --release)
mkdir -p dist
elf=watch/target/thumbv7em-none-eabi/release/wristgram
"$objcopy" -O binary --set-section-flags .data=alloc,load,contents "$elf" watch/wristgram.bin
PYTHONPATH=sdk/src python3 - <<'PY'
from pathlib import Path
from wp2apps import package
b=Path("watch/wristgram.bin").read_bytes()
elf=Path("watch/target/thumbv7em-none-eabi/release/wristgram").read_bytes()
p=package.pack(b,name="CmfGram",version=4000000,entry=package.check_elf(b,elf),relocs=package.relocations(elf),abi_minor=package.abi_minor(b,elf))
package.parse(p)
Path("dist/CmfGram-4.0.0.template").write_bytes(p)
PY
