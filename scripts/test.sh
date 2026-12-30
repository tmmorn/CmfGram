#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ECJ:?Set ECJ to ecj-3.39.0.jar}"
test -f dist/CmfGram-4.0.0.template || bash build-watch.sh
dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
java -jar "$ECJ" -17 -proc:none -nowarn -d "$dir" android/src/ru/wristgram/bridge/{StopPhrase,WatchInstall,Pairing,Protocol,FmcWire,Reader,Route,Extras,MediaData,Timeline,Power,Quick}.java tests/*Test.java
run_case(){ local test="$1"; shift; java -cp "$dir" "ru.wristgram.bridge.$test" "$@"; }
run_case ProtocolTest tests/vector.hex
run_case ExtrasTest
run_case StopPhraseTest
mkdir -p tests/vectors
run_case TimelineTest tests/vectors/feed.hex
run_case MediaTest tests/vectors/photo.hex tests/vectors/offline.hex
run_case PairingTest dist/CmfGram-4.0.0.template "$dir/fixture.wp2app"
run_case ReadingTest tests/pages.txt
run_case InstallTest "$dir/fixture.wp2app"
PYTHONPATH=sdk/src python3 - "$dir/fixture.wp2app" <<'PY'
from wp2apps import package
from pathlib import Path
import sys
r = package.parse(Path(sys.argv[1]).read_bytes())
assert r.name == "CmfGram" and "wp3" in package.models(r.image) and r.version == 4000000
print("Watch package OK",r.name,r.version,r.abi_minor,len(r.image))
PY
python3 tests/test_plugin.py
