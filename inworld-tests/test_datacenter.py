#!/usr/bin/env python3
"""
In-world test: the AI Data Center, the LuV facility (design document, section 6.4; M7).

The shortest hall (Note [The Data Center]): a front wall with the controller, an aisle, five slices of three rack
rows, an aisle and a back wall, 17 x 8 x 9.  Its 135 Accelerator Racks each hold one Accelerator Card: 135 x 0.128 =
17.28 synthetic FTE.  The front wall has a debug energy hatch, a maintenance hatch, an input hatch for water and an
input bus; a muffler sits in the roof.

  Coolant:   without water the hall throttles to the floor: 17.28 x 4 x 0.25 steps/s while idle.
  Cooled:    with water and no training, output is 25 %: the same 17.28 steps/s.
  Training:  512 Work Logs take the model to T = 0.5, output 62.5 %: 43.2 steps/s.
  Walls:     half the side wall blocks may be anything (mgomezch/AppliedBureaucratics#4): a door and windows, then the
             whole east wall glass (35 of 70), and the hall still works; one more, in the west wall, and it stops; that
             block back, and switched on again, it works again.
"""

import os
import re
import sys
import time

from nhdev import NH_DEV_ROOT as REPO_ROOT  # noqa: F401 (puts the workspace on sys.path)

from tools.agentharness import HarnessClient
from tools.inworld_test_driver import InWorldTestDriver

from abtest import DATA_CENTER_ID, Chat

TAG = "ab_datacenter"
CASING = "appliedbureaucratics:appliedbureaucratics.casing"
XC, YC, ZC = 70, 8, 420
NORTH = 2
CONTROLLER = (XC, YC, ZC)
INPUT_HATCH = (XC - 2, YC, ZC)
INPUT_BUS = (XC + 2, YC, ZC)
# MTEDataCenter's shapes, top row first: W casing, S side wall (casing here), F raised floor, A rack, - air.
RACKS = ["W" * 17, "S" + "-" * 15 + "S", "S" + "-" * 15 + "S"] + ["S-AA-AA-A-AA-AA-S"] * 3 + ["F" * 17, "W" * 17]
AISLE = [row.replace("A", "-") for row in RACKS]
END = ["W" * 17] * 8
SLICES = 5
LENGTH = SLICES + 4
TOP = YC + 4  # The controller is in the fifth row, the middle rack row.
SIDE_ROWS = range(TOP - 5, TOP)  # The rows with side wall blocks.
STANDING_ON = (XC + 0.5, YC - 3, ZC - 3.5)


def shape(z: int) -> list:
    """The rows of the hall's layer `z` blocks behind the front wall."""
    if z in (0, LENGTH - 1):
        return END
    return AISLE if z in (1, LENGTH - 2) else RACKS


def west() -> int:
    """The hall's west side wall.  A function, not a constant: build_showcase moves the hall."""
    return XC - 8


def build(client: HarnessClient):
    client.fill_area(55, YC - 5, 410, 85, YC - 5, 435, "minecraft:stone")
    client.fill_area(55, YC - 4, 410, 85, YC - 4, 435, "minecraft:stone")
    blocks = {"W": (CASING, 4), "S": (CASING, 4), "F": (CASING, 5), "A": ("appliedbureaucratics:accelerator_rack", 0),
              "-": ("minecraft:air", 0)}
    for dz in range(LENGTH):
        for r, row in enumerate(shape(dz)):
            for i, c in enumerate(row):
                client.set_block(west() + i, TOP - r, ZC + dz, *blocks[c])
    client.set_gt_machine(*CONTROLLER, DATA_CENTER_ID, NORTH)
    client.set_gt_machine(XC - 1, YC, ZC, 11304, NORTH)
    client.set_gt_machine(XC + 1, YC, ZC, 90, NORTH)
    client.set_gt_machine(*INPUT_HATCH, 54, NORTH)
    client.set_gt_machine(*INPUT_BUS, 74, NORTH)
    client.set_gt_machine(XC, TOP, ZC + LENGTH // 2, 91, 1)
    # One card in every rack.
    for dz in range(2, 2 + SLICES):
        client.teleport(XC + 0.5, YC + 2, ZC + dz + 0.5)
        for r, row in enumerate(RACKS):
            for i, c in enumerate(row):
                if c == "A":
                    client.set_container_slot(west() + i, TOP - r, ZC + dz, 0, "appliedbureaucratics:component", 1,
                                              damage=6)
    client.teleport(*STANDING_ON)
    # The ME network: a creative controller beside the front wall, touching the Data Center's controller.
    client.set_block(XC, YC, ZC - 1, "appliedenergistics2:tile.BlockCreativeEnergyController")
    time.sleep(1)


def status(client: HarnessClient, chat: Chat) -> str:
    chat.skip()
    client.chat("/ab status %d %d %d" % CONTROLLER)
    lines = [chat.wait_for(r" at \d+ \d+ \d+:")]
    for _ in range(3):
        lines.append(chat.wait_for(r"^  ", 2))
    return " | ".join(l for l in lines if l)


def planning(text: str) -> float:
    m = re.search(r"Center at .*?planning ([\d.]+) steps/s", text)
    return float(m.group(1)) if m else -1


def wait(client, chat, test, seconds=40) -> str:
    deadline = time.time() + seconds
    s = status(client, chat)
    while not test(s) and time.time() < deadline:
        time.sleep(2)
        s = status(client, chat)
    return s


FTE = 135 * 0.128


def check_coolant(client: HarnessClient, chat: Chat):
    print("[*] Coolant")
    client.fix_maintenance(*CONTROLLER)
    s = wait(client, chat, lambda s: "cooled no" in s and planning(s) > 0)
    print("    " + s)
    assert "135 racks, 135 cards" in s, s
    assert abs(planning(s) - FTE * 4 * 0.25) < 0.3, f"Expected {FTE:.2f} steps/s at the floor, got {s}"
    print(f"[✓] Without water: {planning(s)} steps/s, the floor")


def check_cooled(client: HarnessClient, chat: Chat):
    print("[*] Cooled, untrained")
    client.fill_fluid(*INPUT_HATCH, "water", 16000)
    s = wait(client, chat, lambda s: "cooled yes" in s)
    print("    " + s)
    assert abs(planning(s) - FTE * 4 * 0.25) < 0.3, f"Expected {FTE:.2f} steps/s untrained, got {s}"
    print(f"[✓] Cooled, untrained: {planning(s)} steps/s")


def check_training(client: HarnessClient, chat: Chat):
    print("[*] Training")
    for slot in range(8):
        client.set_container_slot(*INPUT_BUS, slot, "appliedbureaucratics:component", 64, damage=5)
    client.fill_fluid(*INPUT_HATCH, "water", 16000)
    s = wait(client, chat, lambda s: "training 0.500" in s and "cooled yes" in s, 60)
    print("    " + s)
    assert "training 0.500" in s, s
    assert abs(planning(s) - FTE * 4 * 0.625) < 0.5, f"Expected {FTE * 2.5:.2f} steps/s at T = 0.5, got {s}"
    print(f"[✓] 512 Work Logs: T = 0.5, planning at {planning(s)} steps/s")


def check_walls(client: HarnessClient, chat: Chat):
    print("[*] Walls")
    east = west() + 16
    # A door and windows in the east wall first, then the rest of it glass: 7 slices x 5 rows = 35, half of 70.
    door = ((YC - 1, ZC + 1), (YC, ZC + 1))  # On the raised floor, in the front aisle.
    client.set_block(east, YC - 1, ZC + 1, "minecraft:wooden_door", 0)
    client.set_block(east, YC, ZC + 1, "minecraft:wooden_door", 8)
    for z in range(ZC + 1, ZC + LENGTH - 1):
        for y in SIDE_ROWS:
            if (y, z) not in door:
                client.set_block(east, y, z, "minecraft:glass")
    s = wait(client, chat, lambda s: "side walls 35 other" in s)
    print("    " + s)
    assert "side walls 35 other" in s and planning(s) > 0, f"Expected the hall to work with half its side walls glass: {s}"
    client.set_block(west(), YC, ZC + 4, "minecraft:glass")
    s = wait(client, chat, lambda s: "incomplete" in s)
    print("    " + s)
    assert "incomplete" in s, f"Expected the hall to stop with more than half its side walls glass: {s}"
    client.set_block(west(), YC, ZC + 4, CASING, 4)
    # GregTech switches a multiblock off when its structure breaks: switched on again, as with a soft mallet.
    s = wait(client, chat, lambda s: "side walls 35 other" in s)
    if planning(s) <= 0:
        client.enable_working(*CONTROLLER)
    s = wait(client, chat, lambda s: "side walls 35 other" in s and planning(s) > 0)
    assert "side walls 35 other" in s and planning(s) > 0, f"Expected the hall back at work: {s}"
    print("[✓] Half the side walls a door and windows: the hall works; one block more and it stops")


def main(port: int) -> bool:
    driver = InWorldTestDriver(tag=TAG, port=port)

    def test(client: HarnessClient):
        client.teleport(*STANDING_ON)
        chat = Chat(client)
        check_coolant(client, chat)
        check_cooled(client, chat)
        check_training(client, chat)
        check_walls(client, chat)

    return driver.run(build_fn=build, test_fn=test)


if __name__ == "__main__":
    import argparse
    parser = argparse.ArgumentParser(description="The Data Center: coolant, training")
    parser.add_argument("--port", type=int, default=int(os.environ.get("MCFLEET_HARNESS_PORT", 25571)))
    args = parser.parse_args()
    sys.exit(0 if main(args.port) else 1)
