#!/usr/bin/env bash
# Linux x86_64. SIM_DIR points to the built simulator, not its Rust source.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${SIM_DIR:?Set SIM_DIR to the absolute folder containing libwp2_sim.so}"
test -f "$SIM_DIR/libwp2_sim.so"
export LD_LIBRARY_PATH="$SIM_DIR${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
(
 cd watch
 export WP2_ICON="$PWD/icon.wp2icon"
 export RUSTFLAGS="--cfg wp2_sim --check-cfg=cfg(wp2_sim) -L native=$SIM_DIR"
 cargo build --locked --target x86_64-unknown-linux-gnu --target-dir target/sim \
  --config profile.dev.overflow-checks=false --config profile.dev.debug-assertions=false
)
for case in simulate long edit quick past features; do
 python3 "tests/$case.py"
done
python3 tests/v4.py
python3 tests/v5.py
python3 tests/pair_modes.py
python3 tests/build23.py
python3 tests/build25.py
