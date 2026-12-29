"""Run two real clients in isolated X servers with a new loopback Fabric world."""
import json
import os
import signal
import socket
import subprocess
import sys
import time
from pathlib import Path

root = Path(sys.argv[1]).resolve()
root.mkdir(mode=0o700)
server_dir = root / "server"
server_dir.mkdir()
with socket.socket() as probe:
    probe.bind(("127.0.0.1", 0))
    port = probe.getsockname()[1]
(server_dir / "server.properties").write_text(
    f"server-ip=127.0.0.1\nserver-port={port}\nlevel-name=test\nonline-mode=false\n"
    "enforce-secure-profile=false\nview-distance=4\nsimulation-distance=4\n"
    "spawn-protection=0\npause-when-empty-seconds=-1\nlevel-type=waterbucket_liminal:standalone\n")
(server_dir / "eula.txt").write_text("eula=true\n")
gradle = ["./gradlew", "--offline", "--no-daemon", "--max-workers=2"]
if len(sys.argv) > 2:
    resources = Path(sys.argv[2]).resolve(strict=True)
    gradle.append(f"-PmeridianResources={resources}")
subprocess.run([*gradle, "-PequipmentLaunchDir=" + str(root), "prepareEquipmentSmoke",
                "-x", "downloadAssets"], check=True)
repo = Path.cwd()


def launch(side, props, args):
    return ["java", "-XX:ActiveProcessorCount=2", "-Xmx1536m", "-Dfabric.dli.env=" + side,
            "-Dfabric.dli.config=" + str(repo / ".gradle/loom-cache/launch.cfg"),
            "-Dfabric.dli.main=net.fabricmc.loader.impl.launch.knot.Knot" + side.title(),
            "@" + str(root / (side + ".args")), *props, "net.fabricmc.devlaunchinjector.Main", *args]


processes = []
os.environ.update(LIBGL_ALWAYS_SOFTWARE="1", LP_NUM_THREADS="2", ALSOFT_DRIVERS="null")


def start(label, directory, args):
    with (root / (label + ".log")).open("w") as log:
        process = subprocess.Popen(args, cwd=directory, stdin=subprocess.PIPE, stdout=log, stderr=subprocess.STDOUT,
                                   text=True, start_new_session=True)
    processes.append(process)
    return process


def wait_for(check, label, seconds=480):
    deadline = time.monotonic() + seconds
    while not check():
        log = root / "dedicated.log"
        if log.exists() and "Liminal workshop failed at" in log.read_text(errors="replace"):
            raise RuntimeError("Workshop failed during " + label + ", see " + str(log))
        if time.monotonic() >= deadline or any(p.poll() not in (None, 0) for p in processes):
            raise RuntimeError("Failed waiting for " + label)
        time.sleep(.3)
    print(label, flush=True)


def command(text):
    server.stdin.write(text + "\n")
    server.stdin.flush()


def both(stage):
    wait_for(lambda: all((root / (role + stage)).exists() for role in roles), stage)


def drawer_race():
    command("execute as LiminalLeader run liminal dev office 722")
    wait_for(lambda: server_log.read_text().count("entered depth 0") >= 3, "print office")
    command("execute as LiminalLeader run liminal invite LiminalGuest")
    command("execute as LiminalGuest run liminal join LiminalLeader")
    both("print")

    def coords(role, marker):
        lines = (root / (role + "-client.log")).read_text().splitlines()
        line = next(line for line in lines if marker in line)
        return [float(n) for n in line.split(marker)[-1].split()]

    both("door-coordinates")
    for role in roles:
        x, y, z = coords(role, "DOOR_STAND")
        command(f"execute in waterbucket_liminal:complex run tp Liminal{role} {x} {y} {z}")
    both("door-open")
    print("Verified matching closed and sprint-open door collision on both clients", flush=True)
    x, y, z = coords("Leader", "PRINT_ANCHOR")
    for i, role in enumerate(roles):
        command(f"execute in waterbucket_liminal:complex run tp Liminal{role} {x+i} {y} {z+3}")
    both("stocked")
    journal = next(server_dir.rglob("physical-equipment.json"))

    def ownership():
        state = json.loads(journal.read_text())
        assert not state["drops"]
        players = [item["id"] for kit in state["kits"].values() for item in kit["slots"] if item]
        trays = [item["id"] for cabinets in state["trays"].values() for kit in cabinets.values()
                 for item in kit["slots"] if item]
        assert len(players + trays) == len(set(players + trays))
        return set(players), set(trays)

    before, stock = ownership()
    for role in roles:
        x, y, z = coords(role, "DRAWER_STAND")
        command(f"execute in waterbucket_liminal:complex run tp Liminal{role} {x} {y} {z}")
    both("replayed")
    after, remaining = ownership()
    assert len(stock - remaining) == 1 and remaining < stock
    assert after == before | (stock - remaining)
    (root / "checked").touch()
    for client in clients:
        if client.wait(timeout=60) != 0:
            raise RuntimeError("Drawer client failed")
    assert ownership() == (after, remaining)
    print("Verified one tray transfer after competing pulls, pickup, replay and disconnect", flush=True)


race = os.environ.get("LIMINAL_DRAWER_RACE") == "true"
public_party = os.environ.get("LIMINAL_PUBLIC_PARTY") == "true"
roles = ["Leader", "Guest"]
server = start("dedicated", server_dir, launch("server", [
    "-Dwaterbucket_liminal.foundry=true", "-Dwaterbucket_liminal.trace_director=true",
    "-Dwaterbucket_liminal.transfer_ticks=24"], ["nogui"]))
try:
    wait_for(lambda: "complex initialized" in (root / "dedicated.log").read_text(), "ready for clients")
    clients = []
    for role in roles:
        directory = root / role
        directory.mkdir()
        (directory / "options.txt").write_text("onboardAccessibility:false\nrenderDistance:4\nmaxFps:45\npauseOnLostFocus:false\n")
        clients.append(start(role + "-client", directory, ["xvfb-run", "-a", "-s", "-screen 0 1024x640x24",
            "bash", "-c", """
            date +%s.%N > "$2"
            ffmpeg -nostdin -loglevel error -f x11grab -framerate 15 -video_size 1024x640 -i "$DISPLAY" \
              -c:v libx264 -preset ultrafast -threads 2 -crf 22 -movflags +frag_keyframe+empty_moov "$1" &
            recorder=$!
            shift 2
            trap 'kill -INT "$recorder"; wait "$recorder" || true' EXIT
            "$@"
            """, "capture", str(root / (role + ".mp4")), str(root / (role + "-recording-start")), *launch("client", [
            "-Dwaterbucket_liminal.drawer_race=" + str(race).lower(),
            "-Dwaterbucket_liminal.public_party_test=" + str(public_party).lower(),
            "-Dwaterbucket_liminal.skip_carry_demo=" + os.environ.get("LIMINAL_SKIP_CARRY_DEMO", "false"),
            "-Dfabric.client.gametest", "-Dfabric.client.gametest.disableNetworkSynchronizer",
            "-Dfabric.client.gametest.testModResourcesPath="+str(repo/"src/gametest/resources"),
            "-Dwaterbucket_liminal.physical_tour="+str(root), "-Dwaterbucket_liminal.group_role="+role,
            f"-Dwaterbucket_liminal.smoke_address=127.0.0.1:{port}"], ["--username","Liminal"+role])]))
    both("online")
    # Wait for both solo arrivals before forming a party.
    server_log = root / "dedicated.log"
    wait_for(lambda: server_log.read_text().count("entered depth 0") >= 2, "solo arrivals")
    snapshot = next(server_dir.rglob("expeditions.json"))

    def roster_size():
        runs = json.loads(snapshot.read_text())["runs"]
        return len(runs[0]["roster"]["members"]) if len(runs) == 1 else 0

    command("execute as LiminalLeader run liminal invite LiminalGuest")
    command("execute as LiminalGuest run liminal join LiminalLeader")
    wait_for(lambda: roster_size() == 2, "party formed")
    original = json.loads(snapshot.read_text())["runs"][0]
    command("execute as LiminalLeader run liminal leave")
    wait_for(lambda: roster_size() == 1, "leader withdrew")
    remaining = json.loads(snapshot.read_text())["runs"][0]
    assert remaining["id"] == original["id"] and remaining["pocket"] == original["pocket"]
    assert remaining["roster"]["leader"] != original["roster"]["leader"]
    command("execute as LiminalGuest run liminal invite LiminalLeader")
    command("execute as LiminalLeader run liminal join LiminalGuest")
    wait_for(lambda: roster_size() == 2, "former leader rejoined")
    command("execute as LiminalGuest run liminal end")
    if public_party:
        wait_for(lambda: not json.loads(snapshot.read_text())["runs"], "party cleared")
        (root / "party-finished").touch()
        for client in clients:
            if client.wait(timeout=60) != 0:
                raise RuntimeError("Public party client failed")
        print("Verified public arrival, party formation, leadership transfer, rejoin and expedition end", flush=True)
        sys.exit(0)
    wait_for(lambda: server_log.read_text().count("clear=true chunks=") >= 2, "solo retirement")
    if race:
        drawer_race()
        sys.exit(0)
    command("execute as LiminalLeader run liminal dev foundry env_002 719 @a")
    both("ready")
    command("execute in waterbucket_liminal:complex run tp LiminalLeader 1040.5 49 1040.5 180 0")
    command("execute in waterbucket_liminal:complex run tp LiminalGuest 1040.5 49 1037.3 0 11")
    time.sleep(1)
    (root / "placed").touch()
    wait_for(lambda: (root / "Leadercollision-start").exists(), "carry collision setup")
    for x, y, z in [(1039, 50, 1040), (1040, 50, 1041), (1040, 51, 1040)]:
        command(f"execute in waterbucket_liminal:complex run setblock {x} {y} {z} magenta_concrete keep")
    time.sleep(1)
    (root / "carry-barriers").touch()
    wait_for(lambda: (root / "Leadercollision-end").exists(), "carry collision checks")
    command("execute in waterbucket_liminal:complex run fill 1039 50 1040 1040 51 1041 air replace magenta_concrete")
    time.sleep(1)
    (root / "carry-clear").touch()
    wait_for(lambda: (root / "Leaderdamage-ready").exists(), "carry damage setup")
    command("damage LiminalLeader 1 minecraft:generic")
    wait_for(lambda: (root / "Leaderdamage-closed").exists(), "carry restored after damage")
    both("lift")
    command("execute in waterbucket_liminal:complex run tp LiminalLeader 1037.5 49 1041.7 0 0")
    command("execute in waterbucket_liminal:complex run tp LiminalGuest 1040.45 49 1041.7 0 0")
    time.sleep(1)
    (root / "stand").touch()
    both("redistribute")
    command("execute in waterbucket_liminal:complex run tp LiminalLeader 1040.5 49 2064.5 180 0")
    command("execute in waterbucket_liminal:complex run tp LiminalGuest 1040.5 49 2062.7 0 11")
    time.sleep(1)
    (root / "reset").touch()
    both("claimed")
    journal = next(server_dir.rglob("physical-equipment.json"))
    state = json.loads(journal.read_text())
    items = [item for kit in state["kits"].values() for item in kit["slots"] if item]
    assert not state["drops"] and len(items) == len({item["id"] for item in items}) == 7
    command("kill LiminalGuest")
    (root / "death").touch()
    both("verified")
    state = json.loads(journal.read_text())
    recovered = [item for kit in state["kits"].values() for item in kit["slots"] if item]
    assert not state["drops"] and sorted(i["id"] for i in recovered) == sorted(i["id"] for i in items)
    for client in clients:
        if client.wait(timeout=60) != 0:
            raise RuntimeError("Client failed")
    state = json.loads(journal.read_text())
    assert not state["drops"]
    retained = [item for kit in state["kits"].values() for item in kit["slots"] if item]
    assert sorted(i["id"] for i in retained) == sorted(i["id"] for i in items)
    packs = [kit["slots"] for kit in state["kits"].values() if kit["slots"][5]]
    assert len(packs) == 1 and packs[0][5]["type"] == 4 and packs[0][6]["type"] == 3
    print("Verified loaded backpack retained on disconnect", flush=True)
finally:
    if server.poll() is None:
        command("stop")
        try:
            server.wait(timeout=30)
        except subprocess.TimeoutExpired:
            pass
    for process in processes:
        if process.poll() is None:
            os.killpg(process.pid, signal.SIGTERM)
