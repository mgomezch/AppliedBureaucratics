package com.gtnewhorizons.appliedbureaucratics.facility;

import net.minecraft.item.ItemStack;

import com.gtnewhorizons.appliedbureaucratics.facility.breakroom.BreakRoomKind;
import com.gtnewhorizons.appliedbureaucratics.facility.breakroom.MTEBreakRoom;
import com.gtnewhorizons.appliedbureaucratics.facility.datacenter.MTEDataCenter;
import com.gtnewhorizons.appliedbureaucratics.facility.internet.MTEInternet;
import com.gtnewhorizons.appliedbureaucratics.facility.mainframe.MTEMainframe;
import com.gtnewhorizons.appliedbureaucratics.facility.singularity.MTESingularity;

/*-
Note [GregTech machine IDs] (generated)
~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~
Every GregTech machine has a number, its MetaTileEntity ID, fixed in code.  GregTech keeps the machines in one array,
GregTechAPI.METATILEENTITIES, indexed by ID, and a world stores the ID itself: as the damage of the
gregtech:gt.blockmachines item, and as "mID" in the machine's tile entity.  Forge's registry remaps block and item
IDs per world, but has no part in these, so nothing hands IDs out: each mod picks its own, and two mods that pick the
same one can't run together.  The second to register throws "MetaTileEntity id N is already occupied!" from
CommonMetaTileEntity's constructor, and the game stops at init.

Applied Bureaucratics takes 32300 to 32349:

    32300 to 32303   ID_MAINFRAME, ID_INTERNET, ID_DATA_CENTER, ID_SINGULARITY
    32310 to 32312   BreakRoomKind: the Water Cooler, the Coffee Machine, the Snack Vending Machine

The neighbours, as of GTNH 2.10 daily 850:

    GT5-Unofficial   the IDs in gregtech.api.enums.MetaTileEntityIDs, and more besides.  It leaves 32053 to 32736
                     free.  -Dgt.debug=true on the game's command line logs every ID in use.
    ModularNuclear   32100 to 32234.  Its compact loop machines (CompactLoopMachines.Kind) take 32200 to 32234.

Before taking a new ID, check it against both, and keep the in-world tests' copies in inworld-tests/abtest.py in
step.  Never move an ID a released build has used: machines already placed with it vanish from the world.

Historical note: these machines first had 32200 to 32212, which ModularNuclear's compact loop machines also took.
The two mods then could not load together.
*/
// Our GregTech machines. See Note [GregTech machine IDs].
public final class ModMetaTileEntities {

    public static final int ID_MAINFRAME = 32300;
    public static final int ID_INTERNET = 32301;
    public static final int ID_DATA_CENTER = 32302;
    public static final int ID_SINGULARITY = 32303;

    public static ItemStack mainframe;
    public static ItemStack internet;
    public static ItemStack dataCenter;
    public static ItemStack singularity;
    /// By [BreakRoomKind], IDs 32310 to 32312.
    public static final java.util.EnumMap<BreakRoomKind, ItemStack> breakRooms = new java.util.EnumMap<>(
        BreakRoomKind.class);

    private ModMetaTileEntities() {}

    public static void init() {
        mainframe = new MTEMainframe(ID_MAINFRAME, "multimachine.ab.mainframe", "Mainframe").getStackForm(1);
        internet = new MTEInternet(ID_INTERNET, "multimachine.ab.internet", "The Internet").getStackForm(1);
        singularity = new MTESingularity(ID_SINGULARITY, "multimachine.ab.singularity", "The Singularity")
            .getStackForm(1);
        for (final BreakRoomKind kind : BreakRoomKind.values()) {
            breakRooms.put(kind, new MTEBreakRoom(kind).getStackForm(1));
        }
        dataCenter = new MTEDataCenter(ID_DATA_CENTER, "multimachine.ab.datacenter", "AI Data Center").getStackForm(1);
    }
}
