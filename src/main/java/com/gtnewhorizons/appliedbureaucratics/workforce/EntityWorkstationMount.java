package com.gtnewhorizons.appliedbureaucratics.workforce;

import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

import com.gtnewhorizons.appliedbureaucratics.integration.bibliocraft.Furniture;
import com.gtnewhorizons.appliedbureaucratics.util.Cadence;

/*-
Note [Seated workers sit] (generated)
~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~
A worker rides an EntityWorkstationMount, and shouldRiderSit says it sits, but a villager's model has no sitting
pose: ModelVillager ignores ModelBase.isRiding, and so does VillageNames' ModelVillagerModern, which GTNH uses and
which extends it.  Left alone, a villager stands upright on its stool, its feet on the cushion.

Two pieces make it sit instead:

  The pose.     MixinModelVillager_Seated, on the client, bends both legs forward by LEG_PITCH (72 degrees, as a
                player's riding pose does) and spreads them by LEG_SPREAD, for any villager whose ridingEntity is a
                workstation mount.  The angles replace whatever the walk cycle set, so the legs hold still too.
  The height.   getMountedYOffset lowers a villager rider by VILLAGER_DROP, so that its hips, which are 12 pixels
                above its feet in the model, rest just above the cushion (SEAT_HEIGHT is where standing feet go).
                Its robe reaches 6 pixels below the hips and dips into the cushion; that reads as sitting.  The
                offset applies on both sides, so the hitbox follows the model.

Other riders keep their own pose and height: an Enderman manager already sits by ModelBiped's riding pose (its
model holds its legs nearly straight), and lowering it would only sink it into the seat.
*/

/// The invisible seat a contracted mob rides at its workstation, placed on a BiblioCraft seat. Riding one is what
/// puts a worker on shift: see Note [Contracted mobs are held by mixins].
///
/// It keeps its rider turned towards its workstation (see Note [Facing the workstation]), and removes itself when it
/// has had no rider for a second or when the
/// seat block under it is gone.
public class EntityWorkstationMount extends Entity {

    /// Where the rider's feet are, above the seat block's base.
    private static final double SEAT_HEIGHT = 0.35;
    /// How far a seated villager drops below SEAT_HEIGHT: from its feet to 3 pixels below its hips.
    private static final double VILLAGER_DROP = (12 - 3) / 16.0;
    /// A seated villager's legs: pitched forward, and spread a little.
    public static final float LEG_PITCH = -(float) Math.PI * 2 / 5;
    public static final float LEG_SPREAD = (float) Math.PI / 10;
    /// The DataWatcher slot of the yaw the rider faces.
    private static final int FACING = 20;

    private int seatX;
    private int seatY;
    private int seatZ;
    /// When to look at the seat and its workstation again. See Note [Spatial checks are staggered].
    private final Cadence seatCheck = new Cadence(Cadence.SMALL);
    /// Ticks until a manager on this seat next makes its noise.
    private int untilNoise = nextNoise();

    public EntityWorkstationMount(final World world) {
        super(world);
        this.setSize(0.25F, 0.25F);
        this.noClip = true;
        this.isImmuneToFire = true;
    }

    public EntityWorkstationMount(final World world, final int x, final int y, final int z, final float facing) {
        this(world);
        this.seatX = x;
        this.seatY = y;
        this.seatZ = z;
        this.setFacing(facing);
        this.setLocationAndAngles(x + 0.5, y + SEAT_HEIGHT, z + 0.5, facing, 0);
    }

    public int getSeatX() {
        return this.seatX;
    }

    public int getSeatY() {
        return this.seatY;
    }

    public int getSeatZ() {
        return this.seatZ;
    }

    public boolean isAt(final int x, final int y, final int z) {
        return this.seatX == x && this.seatY == y && this.seatZ == z;
    }

    public float getFacing() {
        return this.dataWatcher.getWatchableObjectFloat(FACING);
    }

    private void setFacing(final float facing) {
        this.dataWatcher.updateObject(FACING, facing);
    }

    @Override
    protected void entityInit() {
        this.dataWatcher.addObject(FACING, 0F);
    }

    @Override
    public void onUpdate() {
        this.prevPosX = this.posX;
        this.prevPosY = this.posY;
        this.prevPosZ = this.posZ;
        this.motionX = this.motionY = this.motionZ = 0;
        if (this.riddenByEntity instanceof EntityLivingBase rider) {
            final float facing = this.getFacing();
            rider.rotationYaw = rider.prevRotationYaw = facing;
            rider.rotationYawHead = rider.prevRotationYawHead = facing;
            rider.renderYawOffset = rider.prevRenderYawOffset = facing;
        }
        if (this.worldObj.isRemote) {
            return;
        }
        this.ticksExisted++;
        if (this.riddenByEntity == null && this.ticksExisted > 20) {
            this.setDead();
            return;
        }
        // See Note [Break rooms].
        if (this.riddenByEntity instanceof EntityLiving worker) {
            final Employment employment = Employment.of(worker);
            if (employment != null) {
                Breaks.whileSeated(this, worker, employment);
            }
        }
        if (this.riddenByEntity instanceof EntityLivingBase rider && --this.untilNoise <= 0) {
            this.untilNoise = nextNoise();
            final Employment employment = Employment.of(rider);
            final ManagerKind kind = ManagerKind.of(rider);
            if (employment != null && employment.getRole() == Employment.Role.MANAGER && kind != null) {
                kind.intimidate(rider);
            }
        }
        if (this.seatCheck.tick()) {
            if (!Furniture.SEAT.matches(this.worldObj.getBlock(this.seatX, this.seatY, this.seatZ))) {
                if (this.riddenByEntity != null) {
                    this.riddenByEntity.mountEntity(null);
                }
                this.setDead();
                return;
            }
            final Float facing = Workplace.facing(this.worldObj, this.seatX, this.seatY, this.seatZ);
            if (facing != null && facing != this.getFacing()) {
                this.setFacing(facing);
            }
        }
    }

    /// 30 to 90 s.
    private static int nextNoise() {
        return 600 + ThreadLocalRandom.current()
            .nextInt(1200);
    }

    @Override
    public double getMountedYOffset() {
        return this.riddenByEntity instanceof EntityVillager ? -VILLAGER_DROP : 0;
    }

    @Override
    public boolean shouldRiderSit() {
        return true;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean canBePushed() {
        return false;
    }

    @Override
    public boolean isEntityInvulnerable() {
        return true;
    }

    @Override
    protected void readEntityFromNBT(final NBTTagCompound tag) {
        this.seatX = tag.getInteger("seatX");
        this.seatY = tag.getInteger("seatY");
        this.seatZ = tag.getInteger("seatZ");
        this.setFacing(tag.getFloat("facing"));
    }

    @Override
    protected void writeEntityToNBT(final NBTTagCompound tag) {
        tag.setInteger("seatX", this.seatX);
        tag.setInteger("seatY", this.seatY);
        tag.setInteger("seatZ", this.seatZ);
        tag.setFloat("facing", this.getFacing());
    }
}
