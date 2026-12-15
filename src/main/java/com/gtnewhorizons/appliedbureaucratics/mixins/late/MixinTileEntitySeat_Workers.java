package com.gtnewhorizons.appliedbureaucratics.mixins.late;

import net.minecraft.entity.EntityLiving;
import net.minecraft.tileentity.TileEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnewhorizons.appliedbureaucratics.workforce.Breaks;
import com.gtnewhorizons.appliedbureaucratics.workforce.Employment;
import com.gtnewhorizons.appliedbureaucratics.workforce.WorkforceActions;

/*-
Note [BiblioCraft seats pull in named mobs] (generated)
~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~
A BiblioCraft seat sits mobs down by itself.  Every 100 ticks, a seat whose TileEntitySeat.hasSitter is false runs
scaneForEntityes on the server: it looks for an EntityCreature with a custom name that rides nothing, anywhere from
2 blocks west and north of the seat to 2 blocks east and south and 1 below to 1 above, and seats it with
sitDown(EntityLiving), on a new BiblioCraft EntitySeat.  Every worker we hire has a custom name (its name and title,
WorkforceActions.hire), so every worker within 2 blocks of a seat is fair game.

Our workers sit on our own EntityWorkstationMount, which BiblioCraft knows nothing of: a seat with a worker on it
still has hasSitter false, and keeps looking.  Left alone, this put workers on the wrong chairs, and two mobs on one
(mgomezch/AppliedBureaucratics#1):

  - a worker walking to or from its break, past other desks, was pulled onto a free seat, or onto a seat where
    another worker or a manager already sat;
  - a seat whose worker was away on a break pulled in whoever passed, and its worker came back to find it taken.

MixinTileEntitySeat_Workers stops both, on the seat's side:

  A seat that is ours does not look.  scaneForEntityes returns at once when an EntityWorkstationMount is on the
  seat (WorkforceActions.mountAt), or when the seat's worker is away on a break (Breaks.isAway), which keeps the
  seat for it.
  Workers are not seated.  sitDown(EntityLiving) does nothing for a contracted mob (Employment.of): only
  WorkforceActions puts a worker on a seat, and only on its own.

A free seat still seats a named mob that is not a worker, as BiblioCraft means it to.  Breaks.drive keeps getting a
worker on a break off anything it rides (wrinkle (W7) of Note [Break rooms]), for any other way onto a seat.

BiblioCraft is closed source, so the mixin names its class and methods as strings (@Pseudo, remap = false): they
are BiblioCraft's own names, not Minecraft's, and so are the same in development and in the pack.  LateMixins
loads it only when BiblioCraft is installed.
*/
@Pseudo
@Mixin(targets = "jds.bibliocraft.tileentities.TileEntitySeat", remap = false)
public abstract class MixinTileEntitySeat_Workers {

    @Inject(method = "scaneForEntityes", at = @At("HEAD"), cancellable = true, remap = false)
    private void ab$keepOurSeats(final CallbackInfo ci) {
        final TileEntity seat = (TileEntity) (Object) this;
        if (seat.getWorldObj() == null) {
            return;
        }
        if (WorkforceActions.mountAt(seat.getWorldObj(), seat.xCoord, seat.yCoord, seat.zCoord) != null
            || Breaks.isAway(seat.getWorldObj(), seat.xCoord, seat.yCoord, seat.zCoord)) {
            ci.cancel();
        }
    }

    @Inject(
        method = "sitDown(Lnet/minecraft/entity/EntityLiving;)V",
        at = @At("HEAD"),
        cancellable = true,
        remap = false)
    private void ab$leaveWorkers(final EntityLiving mob, final CallbackInfo ci) {
        if (Employment.of(mob) != null) {
            ci.cancel();
        }
    }
}
