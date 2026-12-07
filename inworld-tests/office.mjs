// The showcase's office building around the Mainframe, drawn with GTNH Blueprint's core library.
// office.py runs it.  See Note [The showcase office building].
//
// Usage: node office.mjs <site.json> [<out.schematic>]
// Prints the blueprint as JSON: { origin, size, blocks: [[x, y, z, name, meta], ...] }, positions relative to origin.

import { readFileSync, writeFileSync } from "node:fs";
import { gzipSync } from "node:zlib";
import { homedir } from "node:os";

const BLUEPRINT = process.env.GTNH_BLUEPRINT ?? `${homedir()}/stuff/dev/gtnh-blueprint`;
const { Structure } = await import(`${BLUEPRINT}/library/src/core/schematic.js`);
const { stairs, slab, STONE_SLAB } = await import(`${BLUEPRINT}/library/src/core/blocks.js`);

const site = JSON.parse(readFileSync(process.argv[2], "utf8"));

// The walls' box, and the floor levels, in world coordinates.
const X0 = 51, X1 = 67, Z0 = 413, Z1 = 438;
const FLOOR = site.y - 1;          // the ground floor's floor
const CEILING = site.y + 5;        // the second floor's floor: five blocks up, for the Enderman manager
const ROOF = CEILING + 5;
const PARAPET = ROOF + 1;
const SERVER_Z = 423;              // north of this, the server room

// The structure's box: the entrance steps reach two blocks west of the walls, the antenna above the roof.
const O = [X0 - 2, FLOOR - 1, Z0];
const s = new Structure(X1 - O[0] + 1, PARAPET + 5 - O[1] + 1, Z1 - O[2] + 1);
const put = (x, y, z, b) => s.set(x - O[0], y - O[1], z - O[2], b);
const fill = (x0, y0, z0, x1, y1, z1, b) => s.fill([x0 - O[0], y0 - O[1], z0 - O[2]], [x1 - O[0], y1 - O[1], z1 - O[2]], b);

// Et Futurum Requiem's concrete: GTNH 2.10 has it in place of VillageNames', which the catalog (2.9.0) still lists.
const concrete = colour => ({ name: "etfuturum:concrete", meta: colour });
const WHITE = concrete(0), GREY = concrete(7), LIGHT_GREY = concrete(8), BLACK = concrete(15);
const GLASS = { name: "TConstruct:GlassPaneClearStained", meta: 3 };  // light blue, clear
const PARTITION = { name: "minecraft:stained_glass_pane", meta: 8 };  // light grey
const CLEAR = "minecraft:glass_pane";
const LAMP = "Botania:seaLamp";
const CARPET = colour => ({ name: "minecraft:carpet", meta: colour });
const DESK = slab("minecraft:stone_slab", { type: STONE_SLAB.quartz, top: true });
const TABLE = slab("minecraft:wooden_slab", { type: 1, top: true });
const chair = facing => stairs("minecraft:dark_oak_stairs", { facing });

// The facade: white columns, and between them glass, a black spandrel under each floor and a grey band at it.
const columnsX = [51, 55, 59, 63, 67], columnsZ = [413, 418, 423, 428, 433, 438];
for (let x = X0; x <= X1; x++) {
  for (let z = Z0; z <= Z1; z++) {
    if (x !== X0 && x !== X1 && z !== Z0 && z !== Z1) continue;
    const column = (z === Z0 || z === Z1) ? columnsX.includes(x) : columnsZ.includes(z);
    for (let y = FLOOR; y <= PARAPET; y++) {
      let b;
      if (column || y === PARAPET) b = WHITE;
      else if (y === FLOOR) b = GREY;
      else if (y === CEILING - 1 || y === ROOF - 1) b = BLACK;
      else if (y === CEILING || y === ROOF) b = LIGHT_GREY;
      else b = GLASS;
      put(x, y, z, b);
    }
  }
}

// The entrance, in the west wall at the aisle behind the workstations: an opening with glass above, a canopy, steps.
const door = [site.seatZ - 2, site.seatZ - 1];
for (const z of door) for (let y = site.y; y <= site.y + 2; y++) put(X0, y, z, "minecraft:air");
for (let z = door[0] - 1; z <= door[1] + 1; z++) {
  put(X0 - 1, CEILING - 1, z, slab("minecraft:stone_slab", { type: STONE_SLAB.quartz, top: true }));
  put(X0 - 2, CEILING - 1, z, slab("minecraft:stone_slab", { type: STONE_SLAB.quartz, top: true }));
}
for (const z of door) {
  put(X0 - 1, FLOOR, z, stairs("minecraft:quartz_stairs", { facing: "east" }));
  put(X0 - 2, FLOOR - 1, z, stairs("minecraft:quartz_stairs", { facing: "east" }));
}

// Floors.  The server room's is darker; the office's has a grey carpet, the break area none.
fill(X0 + 1, FLOOR, Z0 + 1, X1 - 1, FLOOR, SERVER_Z, GREY);
fill(X0 + 1, FLOOR, SERVER_Z + 1, X1 - 1, FLOOR, Z1 - 1, LIGHT_GREY);
fill(X0 + 1, site.y, SERVER_Z + 1, X1 - 1, site.y, site.kitchenZ - 1, CARPET(7));
fill(X0 + 1, CEILING, Z0 + 1, X1 - 1, CEILING, Z1 - 1, LIGHT_GREY);
fill(X0 + 1, CEILING + 1, Z0 + 1, X1 - 1, CEILING + 1, Z1 - 1, CARPET(11));
fill(X0 + 1, ROOF, Z0 + 1, X1 - 1, ROOF, Z1 - 1, LIGHT_GREY);

// Lights in the ceilings, every four blocks.
for (let x = X0 + 2; x < X1; x += 4) {
  for (let z = Z0 + 2; z < Z1; z += 4) {
    put(x, CEILING, z, LAMP);
    put(x, ROOF, z, LAMP);
  }
}

// Cubicles: a partition between each two workstations and at both ends, from the screen to the seat.
const partitions = [site.screensX[0] - 1, ...site.screensX.map(x => x + 1)];
for (const x of partitions) {
  for (let z = site.screenZ; z <= site.seatZ; z++) {
    put(x, site.y, z, PARTITION);
    put(x, site.y + 1, z, PARTITION);
  }
}

// The manager's office: glass walls around the manager's seat, desk and bell, white posts, a doorway north.
const [mx, , mz] = site.managerSeat;
const ox0 = mx - 3, ox1 = mx + 3, oz0 = mz - 1, oz1 = mz + 2;
for (let y = site.y; y < CEILING; y++) {
  for (let x = ox0; x <= ox1; x++) {
    for (let z = oz0; z <= oz1; z++) {
      if (x !== ox0 && x !== ox1 && z !== oz0 && z !== oz1) continue;
      const post = (x === ox0 || x === ox1) && (z === oz0 || z === oz1);
      put(x, y, z, post ? WHITE : CLEAR);
    }
  }
}
for (let y = site.y; y <= site.y + 1; y++) put(mx, y, oz0, "minecraft:air");
for (let x = ox0 + 1; x < ox1; x++) for (let z = oz0 + 1; z < oz1; z++) put(x, site.y, z, CARPET(14));

// The break area, south of the kitchen: two tables with chairs.
for (const tx of [54, 62]) {
  const tz = site.kitchenZ + 2;
  put(tx, site.y, tz, "minecraft:fence");
  put(tx, site.y + 1, tz, "minecraft:wooden_pressure_plate");
  put(tx - 1, site.y, tz, chair("west"));
  put(tx + 1, site.y, tz, chair("east"));
}

// Stairs to the second floor along the west wall, north of the cubicles, climbing north to a landing.
for (let i = 0; i <= 5; i++) {
  const z = SERVER_Z - i, y = site.y + i;
  for (const x of [X0 + 1, X0 + 2]) {
    put(x, y, z, stairs("minecraft:quartz_stairs", { facing: "north" }));
    if (i < 5) put(x, CEILING, z, "minecraft:air");
  }
}
for (let z = SERVER_Z - 4; z <= SERVER_Z; z++) put(X0 + 3, CEILING + 1, z, CLEAR);
for (const x of [X0 + 1, X0 + 2, X0 + 3]) put(x, CEILING + 1, SERVER_Z + 1, CLEAR);

// The second floor: rows of two-desk cubicles facing north, and a glass meeting room in the south-east.
const upper = CEILING + 1;
for (const rowZ of [417, 422, 427]) {
  for (const x of [56, 57, 59, 60, 62, 63, 65, 66]) {
    put(x, upper, rowZ, DESK);
    put(x, upper, rowZ + 1, chair("south"));
  }
  for (const x of [55, 58, 61, 64]) {
    for (let z = rowZ - 1; z <= rowZ + 1; z++) {
      put(x, upper, z, PARTITION);
      put(x, upper + 1, z, PARTITION);
    }
  }
}
const [rx0, rx1, rz0, rz1] = [59, X1 - 1, 431, Z1 - 1];
for (let y = upper; y < ROOF; y++) {
  for (let x = rx0; x <= rx1; x++) put(x, y, rz0, x === rx0 ? WHITE : CLEAR);
  for (let z = rz0; z <= rz1; z++) put(rx0, y, z, z === rz0 ? WHITE : CLEAR);
}
for (let y = upper; y <= upper + 1; y++) put(rx0, y, rz0 + 3, "minecraft:air");
for (let x = 61; x <= 65; x++) {
  put(x, upper, 434, TABLE);
  put(x, upper, 435, TABLE);
  put(x, upper, 433, chair("north"));
  put(x, upper, 436, chair("south"));
}

// The roof: an air-conditioning unit and an antenna.
fill(61, PARAPET, 416, 64, PARAPET + 1, 418, { name: "chisel:factoryblock", meta: 0 });
for (let y = PARAPET; y <= PARAPET + 3; y++) put(54, y, 416, "minecraft:iron_bars");
put(54, PARAPET + 4, 416, "minecraft:glowstone");

if (process.argv[3]) writeFileSync(process.argv[3], gzipSync(s.toNBT()));
const blocks = [];
for (let y = 0; y < s.height; y++) {
  for (let z = 0; z < s.length; z++) {
    for (let x = 0; x < s.width; x++) {
      const { name, meta } = s.get(x, y, z);
      if (name !== "minecraft:air") blocks.push([x, y, z, name, meta]);
    }
  }
}
process.stdout.write(JSON.stringify({ origin: O, size: [s.width, s.height, s.length], blocks }));
