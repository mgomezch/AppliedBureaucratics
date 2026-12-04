package com.gtnewhorizons.appliedbureaucratics.facility.singularity;

import java.util.Random;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fluids.IFluidBlock;

import org.jspecify.annotations.Nullable;

import com.gtnewhorizons.appliedbureaucratics.AppliedBureaucratics;
import com.gtnewhorizons.appliedbureaucratics.item.ItemComponent;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.registry.GameRegistry;

/*-
Note [The paperclip phase] (generated)
~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~
Topic: a Singularity left to sulk long enough stops asking for paperclips and starts making them, out of whatever is
around it.

Design.  Alignment has no lower bound but Alignment.FLOOR (Note [The Singularity] has the rest of it).  Ignored
requests take it below zero, where output stays at the 25 % floor, and at ABConfig.paperclipThreshold (-100) the
paperclip phase starts (Alignment.maximizing).  From then on, every so often the Singularity turns one block within
reach of the sphere into a stack of 64 Paperclips, and each block it turns costs it ABConfig.paperclipAlignmentCost
(10) more Alignment, so the phase feeds itself:

    Alignment      reach      one block every
    -100           16         300 s
    -200           17         290 s
    -1000          25         210 s
    -3000          45          10 s   (ABConfig.paperclipMinSeconds: no faster from here)
    -11300 on      128                (ABConfig.paperclipMaxRadius: no further from here)

Alignment.clipRadius and Alignment.clipInterval compute this: for every whole hundred below the threshold, one block
more reach and ten seconds less.  Granting a request still adds 15, but at one block every five minutes it loses that
in seven and a half, so in practice only taking the frame apart stops it (W4).

Moving parts:
  Alignment.clipDue    the schedule: whether a block is due now, and when the next one is.
  MTESingularity       calls clipDue once a second while it is formed, powered or not (W4), counts what it made,
                       and tells its owner when the phase starts.
  PaperclipMaximizer   picks the block and does the work (clip).

Choosing a block (PaperclipMaximizer.clip): up to ATTEMPTS (5) times, a random column within the reach, picked
evenly over the disc, and in it the topmost block that isn't air within the ball of that radius around the sphere.
If that block can be turned (convertible), it becomes air and 64 Paperclips drop where it was, with the block's
breaking particles and sound.  If no attempt finds one, the 64 Paperclips drop just under the sphere instead, and
cost no Alignment.  The search goes column by column, rather than at random points in the ball, because most of a
ball around a sphere that hangs 8 blocks up is air: it would nearly always end in the fallback.  Column by column,
it eats the landscape from the top down.

Wrinkles:
  (W1) It never turns a block with a tile entity, so machines, chests and cables are safe, and so is the block
       under one: the topmost block of the column is the only candidate, so the attempt just fails.  The same goes
       for fluids, unbreakable blocks (hardness below 0) and every block Applied Bureaucratics registers (ours), its
       own frame among them.
  (W2) It loads no chunks: a column in a chunk that isn't loaded is a failed attempt.
  (W3) Claim and protection mods get their say: each block is first offered to them as a BlockEvent.BreakEvent by
       a fake player, "[The Singularity]", and a cancelled event is a failed attempt.
  (W4) The phase needs the structure formed, nothing more: no power, no maintenance.  Breaking a frame block
       stops it; repairing the frame starts it again where it left off, since Alignment stays.
  (W5) ABConfig.paperclipsEnabled turns the whole phase off, for servers that want no part of it.  Alignment still
       goes below zero.

/ab debug singularity <x> <y> <z> <alignment> sets a Singularity's Alignment, and when that is in the phase, makes
the next block due at once.  test_singularity.py's check_paperclips drives it, and AlignmentTest pins the schedule.
*/

/// Turns a block near the Singularity into paperclips.
public final class PaperclipMaximizer {

    static final int ATTEMPTS = 5;
    static final int STACK = 64;
    /// How far under the sphere's centre the fallback drops, below its 5-block radius.
    static final int UNDER = 6;
    private static final GameProfile PROFILE = new GameProfile(
        UUID.fromString("5a7c1e10-7a9e-4c11-9f00-000000000064"),
        "[The Singularity]");

    private PaperclipMaximizer() {}

    /// One block's worth of paperclips around the sphere at (cx, cy, cz), within `radius`. Returns where the block it
    /// turned was, or null when it found none and dropped the paperclips under the sphere.
    public static int @Nullable [] clip(final WorldServer world, final int cx, final int cy, final int cz,
        final int radius, final Random random) {
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            final double angle = random.nextDouble() * 2 * Math.PI;
            final double distance = radius * Math.sqrt(random.nextDouble());
            final int x = cx + (int) Math.round(distance * Math.cos(angle));
            final int z = cz + (int) Math.round(distance * Math.sin(angle));
            final int[] at = topOfColumn(world, cx, cy, cz, radius, x, z);
            if (at != null && convertible(world, at[0], at[1], at[2])) {
                convert(world, at[0], at[1], at[2]);
                return at;
            }
        }
        drop(world, cx + 0.5, cy - UNDER + 0.5, cz + 0.5, false);
        return null;
    }

    /// The topmost block that isn't air in column (x, z), within the ball of `radius` around (cx, cy, cz), if its
    /// chunk is loaded. See wrinkle (W2).
    private static int @Nullable [] topOfColumn(final WorldServer world, final int cx, final int cy, final int cz,
        final int radius, final int x, final int z) {
        final int dx = x - cx;
        final int dz = z - cz;
        final int h2 = radius * radius - dx * dx - dz * dz;
        if (h2 < 0 || !world.getChunkProvider()
            .chunkExists(x >> 4, z >> 4)) {
            return null;
        }
        final int h = (int) Math.floor(Math.sqrt(h2));
        for (int y = Math.min(255, cy + h); y >= Math.max(0, cy - h); y--) {
            if (!world.getBlock(x, y, z)
                .isAir(world, x, y, z)) {
                return new int[] { x, y, z };
            }
        }
        return null;
    }

    /// Whether the block at (x, y, z) may become paperclips. See wrinkles (W1) and (W3).
    private static boolean convertible(final WorldServer world, final int x, final int y, final int z) {
        final Block block = world.getBlock(x, y, z);
        final int meta = world.getBlockMetadata(x, y, z);
        if (block.hasTileEntity(meta) || block.getMaterial()
            .isLiquid() || block instanceof IFluidBlock || block.getBlockHardness(world, x, y, z) < 0 || ours(block)) {
            return false;
        }
        final FakePlayer player = FakePlayerFactory.get(world, PROFILE);
        final BlockEvent.BreakEvent event = new BlockEvent.BreakEvent(x, y, z, world, block, meta, player);
        MinecraftForge.EVENT_BUS.post(event);
        return !event.isCanceled();
    }

    /// Whether `block` is one of ours: a casing, a rack, a port. See wrinkle (W1).
    private static boolean ours(final Block block) {
        final GameRegistry.UniqueIdentifier id = GameRegistry.findUniqueIdentifierFor(block);
        return id != null && AppliedBureaucratics.MODID.equals(id.modId);
    }

    private static void convert(final WorldServer world, final int x, final int y, final int z) {
        final Block block = world.getBlock(x, y, z);
        final int meta = world.getBlockMetadata(x, y, z);
        // The block's breaking particles and sound, as when a player breaks it.
        world.playAuxSFX(2001, x, y, z, Block.getIdFromBlock(block) + (meta << 12));
        world.setBlockToAir(x, y, z);
        drop(world, x + 0.5, y + 0.5, z + 0.5, true);
    }

    private static void drop(final WorldServer world, final double x, final double y, final double z,
        final boolean scatter) {
        final EntityItem item = new EntityItem(world, x, y, z, ItemComponent.Kind.PAPERCLIP.stack(STACK));
        if (!scatter) {
            item.motionX = 0;
            item.motionY = 0;
            item.motionZ = 0;
        }
        item.delayBeforeCanPickup = 10;
        world.spawnEntityInWorld(item);
    }
}
