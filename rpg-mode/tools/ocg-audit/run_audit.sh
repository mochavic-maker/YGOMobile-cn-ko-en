#!/usr/bin/env bash
set -euo pipefail

# One-click Linux x86_64 native ocgcore AI Audit & Canon Duel Benchmark runner
# Builds libygoengine.so & staging data strictly under /tmp/ocg_linux (keeps git repo clean).
#
# Usage:
#   bash rpg-mode/tools/ocg-audit/run_audit.sh <command> [args...]
#
# Commands:
#   build                                  Build /tmp/ocg_linux/libygoengine.so + compile Java runners
#   roundrobin [gamesPerPair=2] [seed=20261130]
#                                          Run all-timeline-dates AI round-robin tactical audit
#   calibrate [gamesPerPair=24] [seed=20261206]
#                                          Auto-discover all deck/roster/rule/banlist/errata/retirement change dates & compute empirical Elo/tiers
#   inject_calibration                     Write /tmp/ocg_linux/era_calibration_results.json into EraBountyCalibrator.java
#   canon100 [games=100] [seed=20261130]   Run 100-game H2H audit for every Canon Duel
#   canon_vs_era [games=2] [seed=20261130] Run Canon Side A & B vs all unlocked era AIs audit
#   card_usage [logDir=/tmp/ocg_linux/canon_logs]
#                                          Scan duel logs for 0%-activation cards & utilization stats
#   benchmark [h2h=100] [rrPairs=6] [seed=20261130]
#                                          Compute 100-game H2H win rates + Bradley-Terry Elo & S~D tiers
#   inject_benchmark                       Write /tmp/ocg_linux/canon_benchmark_results.json into ocg_canon_duels.json
#   all                                    Run build -> roundrobin -> canon100 (2 seeds) -> canon_vs_era (2 seeds) -> card_usage

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
WORK_DIR="/tmp/ocg_linux"
GRADLE_INIT=""
if [ -f "/tmp/official-repos.gradle" ]; then
    GRADLE_INIT="--init-script /tmp/official-repos.gradle"
fi

CMD="${1:-help}"
shift || true

find_gson_jar() {
    local jar
    jar="$(find "$HOME/.gradle/caches" -name "gson-*.jar" 2>/dev/null | grep -v sources | grep -v javadoc | head -n 1 || true)"
    if [ -z "$jar" ]; then
        echo "ERROR: Could not locate gson-*.jar in $HOME/.gradle/caches. Run gradle compile first." >&2
        exit 1
    fi
    echo "$jar"
}

build_native_lib() {
    mkdir -p "$WORK_DIR/obj" "$WORK_DIR/res" "$WORK_DIR/classes" "$WORK_DIR/android"
    cp "$SCRIPT_DIR/stubs/android/log.h" "$WORK_DIR/android/log.h"

    if [ ! -f "$WORK_DIR/res/cards.cdb" ]; then
        cp "$REPO_ROOT/mobile/assets/data/cards.cdb" "$WORK_DIR/res/cards.cdb"
    fi
    if [ ! -f "$WORK_DIR/res/scripts.zip" ]; then
        cp "$REPO_ROOT/mobile/assets/data/scripts.zip" "$WORK_DIR/res/scripts.zip"
    fi

    if [ -f "$WORK_DIR/libygoengine.so" ]; then
        echo "[ocg-audit] Using existing $WORK_DIR/libygoengine.so"
        return
    fi

    echo "[ocg-audit] Building Linux x86_64 $WORK_DIR/libygoengine.so ..."
    local JAVA_HOME_DIR
    JAVA_HOME_DIR="$(dirname "$(dirname "$(readlink -f "$(which javac)")")")"
    local JNI_INC="-I$JAVA_HOME_DIR/include -I$JAVA_HOME_DIR/include/linux"

    # 1) Lua C sources
    for f in "$REPO_ROOT"/Classes/lua/*.c; do
        local base
        base="$(basename "$f")"
        [ "$base" = "lua.c" ] || [ "$base" = "luac.c" ] && continue
        gcc -O2 -fPIC -DLUA_USE_LINUX -c "$f" -o "$WORK_DIR/obj/${base}.o"
    done

    # 2) SQLite3 C source
    gcc -O2 -fPIC -c "$REPO_ROOT/Classes/sqlite3/sqlite3.c" -o "$WORK_DIR/obj/sqlite3.c.o"

    # 3) ocgcore C++ sources
    for f in "$REPO_ROOT"/Classes/ocgcore/*.cpp; do
        local base
        base="$(basename "$f")"
        g++ -O2 -std=c++17 -fPIC -I"$REPO_ROOT/Classes/lua" -I"$REPO_ROOT/Classes/ocgcore" \
            -c "$f" -o "$WORK_DIR/obj/${base}.o"
    done

    # 4) JNI bridge (libcore/jni/ygo_engine_jni.cpp)
    g++ -O2 -std=c++17 -fPIC $JNI_INC \
        -I"$WORK_DIR" \
        -I"$REPO_ROOT/Classes/ocgcore" \
        -I"$REPO_ROOT/Classes/lua" \
        -I"$REPO_ROOT/Classes/sqlite3" \
        -c "$REPO_ROOT/libcore/jni/ygo_engine_jni.cpp" \
        -o "$WORK_DIR/obj/ygo_engine_jni.cpp.o"

    # 5) Link shared library
    g++ -shared -o "$WORK_DIR/libygoengine.so" "$WORK_DIR"/obj/*.o -lz -ldl -lpthread -lm
    echo "[ocg-audit] Built $WORK_DIR/libygoengine.so"
}

compile_java_runners() {
    echo "[ocg-audit] Compiling :rpg-mode:compileDebugJavaWithJavac ..."
    (cd "$REPO_ROOT" && bash ./gradlew $GRADLE_INIT :rpg-mode:compileDebugJavaWithJavac --no-daemon --no-configuration-cache)

    local GSON_JAR
    GSON_JAR="$(find_gson_jar)"
    local RPG_CLASSES="$REPO_ROOT/rpg-mode/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes"

    echo "[ocg-audit] Compiling Java audit & benchmark runners ..."
    mkdir -p "$WORK_DIR/classes"
    javac -cp "$WORK_DIR/classes:$RPG_CLASSES:$GSON_JAR" -d "$WORK_DIR/classes" \
        "$SCRIPT_DIR/stubs/android/util/Log.java" \
        "$REPO_ROOT/mobile/src/main/java/cn/garymb/ygomobile/engine/OcgDuelEngine.java" \
        "$REPO_ROOT/mobile/src/main/java/cn/garymb/ygomobile/game/replay/ReplayMessageSlicer.java" \
        "$SCRIPT_DIR/RpgRoundRobinAudit.java" \
        "$SCRIPT_DIR/RpgCanonDuelAudit.java" \
        "$SCRIPT_DIR/RpgCanonBenchmark.java"
}

get_cp() {
    local GSON_JAR
    GSON_JAR="$(find_gson_jar)"
    local RPG_CLASSES="$REPO_ROOT/rpg-mode/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes"
    echo "$WORK_DIR/classes:$RPG_CLASSES:$GSON_JAR"
}

scan_card_usage() {
    local LOG_DIR="${1:-$WORK_DIR/canon_logs}"
    python3 - "$LOG_DIR" << 'EOF'
import sys, re, glob
from collections import Counter

log_dir = sys.argv[1]
drawn, activated, set_cnt, summoned = Counter(), Counter(), Counter(), Counter()
files = glob.glob(f"{log_dir}/**/*.txt", recursive=True)
for path in files:
    with open(path, 'r', encoding='utf-8') as f:
        for line in f:
            m = re.search(r'抽卡\(\d+\): (.+)', line)
            if m:
                for c in m.group(1).split(', '): drawn[c.strip()] += 1
            m = re.search(r'发动「([^」]+)」', line)
            if m: activated[m.group(1)] += 1
            m = re.search(r'盖放「([^」]+)」', line)
            if m: set_cnt[m.group(1)] += 1
            m = re.search(r'(?:通常召唤|特殊召唤|反转召唤)「([^」]+)」', line)
            if m: summoned[m.group(1)] += 1

print(f"Scanned {len(files)} duel logs in {log_dir}")
print("\n--- Cards drawn >= 15 times with 0 activations AND 0 summons AND 0 sets ---")
for c, d in drawn.most_common():
    if d >= 15 and activated[c] == 0 and summoned[c] == 0 and set_cnt[c] == 0:
        print(f"  {c:<22} drawn={d:>4} (NEVER PLAYED/SET)")

print("\n--- Cards Set >= 15 times with 0 activations AND 0 summons ---")
for c, s in set_cnt.most_common():
    if s >= 15 and activated[c] == 0 and summoned[c] == 0:
        print(f"  {c:<22} drawn={drawn[c]:>4} set={s:>4} act=0")
EOF
}

inject_benchmark() {
    python3 - "$REPO_ROOT" "$WORK_DIR/canon_benchmark_results.json" << 'EOF'
import sys, json

repo_root, bench_path = sys.argv[1], sys.argv[2]
with open(bench_path, 'r', encoding='utf-8') as f:
    bench = {r['id']: r for r in json.load(f)}

canon_path = f"{repo_root}/rpg-mode/src/main/assets/rpg/ocg_canon_duels.json"
with open(canon_path, 'r', encoding='utf-8') as f:
    data = json.load(f)

updated = 0
for cd in data['canonDuels']:
    b = bench.get(cd['id'])
    if not b:
        raise RuntimeError(f"Missing benchmark result for {cd['id']}")
    cd['sideA']['headToHeadWinRate'] = b['h2hWinRateA']
    cd['sideA']['eraBenchmarkElo'] = b['eloA']
    cd['sideA']['eraBenchmarkTier'] = b['tierA']
    cd['sideB']['headToHeadWinRate'] = b['h2hWinRateB']
    cd['sideB']['eraBenchmarkElo'] = b['eloB']
    cd['sideB']['eraBenchmarkTier'] = b['tierB']
    updated += 1

with open(canon_path, 'w', encoding='utf-8') as f:
    json.dump(data, f, ensure_ascii=False, indent=2)
    f.write('\n')

print(f"Injected benchmark stats for {updated} canon duels into {canon_path}")
EOF
}

inject_calibration() {
    python3 - "$REPO_ROOT" "$WORK_DIR/era_calibration_results.json" << 'EOF'
import sys, json, re

repo_root, cal_path = sys.argv[1], sys.argv[2]
with open(cal_path, 'r', encoding='utf-8') as f:
    data = json.load(f)

java_path = f"{repo_root}/rpg-mode/src/main/java/cn/garymb/ygomobile/rpg/engine/EraBountyCalibrator.java"
with open(java_path, 'r', encoding='utf-8') as f:
    src = f.read()

# Preserve existing (floor, ceiling) bounds per date when present; default new dates to nearest preceding ceiling (max 300)
existing_bounds = {}
for m in re.finditer(r'new EraSnapshot\("(\d{4}-\d{2}-\d{2})",\s*(\d+),\s*(\d+),', src):
    existing_bounds[m.group(1)] = (int(m.group(2)), int(m.group(3)))
sorted_existing = sorted(existing_bounds.items())

def resolve_bounds(dt):
    if dt in existing_bounds:
        return existing_bounds[dt]
    floor_w, ceil_w = 120, 300
    for k, v in sorted_existing:
        if k <= dt:
            floor_w, ceil_w = v
    return floor_w, ceil_w

total_duels = sum(d['totalDuels'] for d in data)
blocks = []
for snap in data:
    dt = snap['date']
    floor_w, ceil_w = resolve_bounds(dt)
    lines = [f'        // {dt}: Empirical calibration (N={snap["participants"]}, {snap["gamesPerPair"]} gpp, {snap["totalDuels"]} games)']
    lines.append(f'        list.add(new EraSnapshot("{dt}", {floor_w}, {ceil_w}, era(')
    st = snap['standings']
    for idx, p in enumerate(st):
        comma = "," if idx + 1 < len(st) else ""
        lines.append(f'                "{p["id"]}", {p["elo"]}, {p["winRate"]:.1f}{comma}')
    lines.append('        )));')
    blocks.append("\n".join(lines))

body = "\n\n".join(blocks)
src = re.sub(
    r'across all \d+ [^\n(]+ \([\d,]+ real duels,',
    f'across all {len(data)} distinct meta-change milestones ({total_duels:,} real duels,',
    src
)
src = re.sub(
    r'private static List<EraSnapshot> buildSnapshots\(\) \{.*?return Collections\.unmodifiableList\(list\);\n    \}',
    'private static List<EraSnapshot> buildSnapshots() {\n        List<EraSnapshot> list = new ArrayList<>();\n\n' + body + '\n\n        return Collections.unmodifiableList(list);\n    }',
    src,
    flags=re.S
)
src = re.sub(
    r'/\*\* Returns all \d+ calibrated milestone dates in chronological order\. \*/',
    f'/** Returns all {len(data)} calibrated milestone dates in chronological order. */',
    src
)

with open(java_path, 'w', encoding='utf-8') as f:
    f.write(src)

print(f"Injected {len(data)} calibrated era snapshots ({total_duels:,} duels) into {java_path}")
EOF
}

case "$CMD" in
    build)
        build_native_lib
        compile_java_runners
        ;;
    roundrobin)
        build_native_lib
        compile_java_runners
        java -Djava.library.path="$WORK_DIR" -cp "$(get_cp)" RpgRoundRobinAudit "$REPO_ROOT" "${1:-2}" "${2:-20261130}" "${3:-}"
        ;;
    calibrate)
        build_native_lib
        compile_java_runners
        java -Djava.library.path="$WORK_DIR" -cp "$(get_cp)" RpgRoundRobinAudit "$REPO_ROOT" "${1:-24}" "${2:-20261206}" calibrate
        ;;
    inject_calibration)
        inject_calibration
        ;;
    canon100)
        build_native_lib
        compile_java_runners
        java -Djava.library.path="$WORK_DIR" -cp "$(get_cp)" RpgCanonDuelAudit "$REPO_ROOT" canon100 "${1:-100}" "${2:-20261130}"
        ;;
    canon_vs_era)
        build_native_lib
        compile_java_runners
        java -Djava.library.path="$WORK_DIR" -cp "$(get_cp)" RpgCanonDuelAudit "$REPO_ROOT" canon_vs_era "${1:-2}" "${2:-20261130}"
        ;;
    card_usage)
        scan_card_usage "${1:-$WORK_DIR/canon_logs}"
        ;;
    benchmark)
        build_native_lib
        compile_java_runners
        java -Djava.library.path="$WORK_DIR" -cp "$(get_cp)" RpgCanonBenchmark "$REPO_ROOT" "${1:-100}" "${2:-6}" "${3:-20261130}" "${4:-}"
        ;;
    inject_benchmark)
        inject_benchmark
        ;;
    all)
        build_native_lib
        compile_java_runners
        CP="$(get_cp)"
        java -Djava.library.path="$WORK_DIR" -cp "$CP" RpgRoundRobinAudit "$REPO_ROOT" 2 20261130
        java -Djava.library.path="$WORK_DIR" -cp "$CP" RpgCanonDuelAudit "$REPO_ROOT" canon100 100 20261130
        scan_card_usage "$WORK_DIR/canon_logs"
        java -Djava.library.path="$WORK_DIR" -cp "$CP" RpgCanonDuelAudit "$REPO_ROOT" canon100 100 20261201
        java -Djava.library.path="$WORK_DIR" -cp "$CP" RpgCanonDuelAudit "$REPO_ROOT" canon_vs_era 2 20261130
        java -Djava.library.path="$WORK_DIR" -cp "$CP" RpgCanonDuelAudit "$REPO_ROOT" canon_vs_era 2 20261201
        ;;
    *)
        sed -n '3,22p' "$0"
        ;;
esac
