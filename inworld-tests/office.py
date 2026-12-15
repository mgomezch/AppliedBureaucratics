"""The showcase's office building around the Mainframe: designed in office.mjs with GTNH Blueprint, placed here."""

import json
import os
import subprocess
import tempfile
from itertools import groupby
from pathlib import Path

from tools.agentharness import HarnessClient

# Note [The showcase office building] (generated)
# ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~
# The showcase's Mainframe office (test_mainframe's five workstations, its manager's desk, and the break room's
# kitchen) sits inside a two-storey office building, x 51..67, z 413..438: a white-columned glass curtain wall, a
# server room around the Mainframe itself, the workstations as cubicles with grey glass partitions, the manager in a
# glass office, a break area by the kitchen, and up a flight of stairs a second floor of empty cubicles and a
# meeting room.
#
# Design.  office.mjs draws it with the core library of GTNH Blueprint (https://github.com/philipxjm/gtnh-blueprint),
# the same Structure class its Claude Design components export through.  The repository has no licence, so it isn't
# copied here: office.mjs imports it from a checkout, ~/stuff/dev/gtnh-blueprint or $GTNH_BLUEPRINT.  Only its core,
# plain JavaScript with no dependencies, is used, so node alone runs it.  build() runs office.mjs with the site
# (where the workstations, the manager and the kitchen are, from test_mainframe and build_showcase), reads the blocks
# it prints, and places them with fill_area, one run of equal blocks along x at a time.  `node office.mjs site.json
# out.schematic` also writes a Schematica schematic of it.
#
# Wrinkles:
#   (W1) build_showcase places the building last, after the staff are hired and seated: test_mainframe's hiring
#        summons villagers and the Enderman where the manager's office walls now stand, and leads them about.
#   (W2) Every block goes only where there is air or stone (fill_area's replace), so the building never displaces
#        what the showcase already put there: machines, seats, cables and the mobs' furniture stay, cables pass
#        through the walls, and the floor's glowstone lights stay in the new floor.  Stone is replaced so that the
#        old ground and test_mainframe's three-block roof over the manager become the building's floor and ceiling.
#   (W3) The ground floor's ceiling is five blocks up, as test_mainframe's roof is: a seated Enderman's head needs
#        the room.
#   (W4) The chairs upstairs and in the break area are stairs, not BiblioCraft seats: a free BiblioCraft seat pulls
#        in any named mob that is not a worker, such as a tagged pet (Note [BiblioCraft seats pull in named mobs]),
#        and an empty office should stay empty.

HERE = Path(__file__).resolve().parent


def blueprint(site: dict, schematic: Path | None = None) -> dict:
    """The building's blocks, from office.mjs, for the given site."""
    with tempfile.NamedTemporaryFile("w", suffix=".json", delete=False) as f:
        json.dump(site, f)
    try:
        args = ["node", str(HERE / "office.mjs"), f.name] + ([str(schematic)] if schematic else [])
        out = subprocess.run(args, check=True, capture_output=True, text=True, env=os.environ).stdout
    finally:
        os.unlink(f.name)
    return json.loads(out)


def check_names(client: HarnessClient, names: set, probe: tuple):
    """Fails on a block name the game doesn't have.  fill_area would quietly place stone for it; set_block refuses."""
    missing = []
    for name in sorted(names):
        try:
            client.set_block(*probe, name)
        except Exception:
            missing.append(name)
    client.set_block(*probe, "minecraft:air")
    assert not missing, f"Blocks this pack doesn't have: {missing}"


def build(client: HarnessClient, site: dict):
    """Places the building around what is already there.  See wrinkles (W1) and (W2)."""
    plan = blueprint(site)
    ox, oy, oz = plan["origin"]
    check_names(client, {b[3] for b in plan["blocks"]}, (ox, oy + plan["size"][1] + 4, oz))
    rows = sorted(plan["blocks"], key=lambda b: (b[1], b[2], b[0]))
    runs = 0
    for (y, z), row in groupby(rows, key=lambda b: (b[1], b[2])):
        row = list(row)
        start = 0
        for i in range(1, len(row) + 1):
            if i == len(row) or row[i][0] != row[i - 1][0] + 1 or row[i][3:] != row[start][3:]:
                x1, x2 = row[start][0], row[i - 1][0]
                name, meta = row[start][3], row[start][4]
                for under in ("minecraft:air", "minecraft:stone"):
                    client.fill_area(ox + x1, oy + y, oz + z, ox + x2, oy + y, oz + z, name, meta, replace=under)
                runs += 1
                start = i
    print(f"[✓] Office building: {len(rows)} blocks in {runs} runs")
