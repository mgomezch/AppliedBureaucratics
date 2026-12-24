package com.gtnewhorizons.appliedbureaucratics.facility.datacenter;

import static gregtech.api.enums.HatchElement.Energy;
import static gregtech.api.enums.HatchElement.InputBus;
import static gregtech.api.enums.HatchElement.InputHatch;
import static gregtech.api.enums.HatchElement.Maintenance;
import static gregtech.api.enums.HatchElement.Muffler;
import static gregtech.api.enums.HatchElement.OutputBus;
import static gregtech.api.enums.HatchElement.OutputHatch;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.jspecify.annotations.Nullable;

import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import com.gtnewhorizons.appliedbureaucratics.block.ABTextures;
import com.gtnewhorizons.appliedbureaucratics.block.BlockABCasing.Casing;
import com.gtnewhorizons.appliedbureaucratics.block.ModBlocks;
import com.gtnewhorizons.appliedbureaucratics.compute.ComputeSettings;
import com.gtnewhorizons.appliedbureaucratics.compute.FacilityOutput;
import com.gtnewhorizons.appliedbureaucratics.compute.OrgUnit;
import com.gtnewhorizons.appliedbureaucratics.compute.Training;
import com.gtnewhorizons.appliedbureaucratics.compute.Workforce;
import com.gtnewhorizons.appliedbureaucratics.config.ABConfig;
import com.gtnewhorizons.appliedbureaucratics.facility.Bottleneck;
import com.gtnewhorizons.appliedbureaucratics.facility.MTEComputeFacility;
import com.gtnewhorizons.appliedbureaucratics.item.ItemComponent;

import appeng.me.cluster.implementations.HostedCraftingCPUCluster;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrors;
import gregtech.api.structure.error.TranslatableText;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.common.pollution.Pollution;

/*-
Note [The Data Center] (partially generated)
~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~
The LuV facility (design document, section 6.4): "We are pleased to announce a reduction in headcount."  One hall,
17 wide and 8 high, between two end walls, 9 to 33 long (ABConfig.dataCenterMaxLength); the controller is in the
middle of the front end wall, at the height of the middle rack.  Each slice of the hall is

    W W W W W W W W W W W W W W W W W        W  Data Hall Casing, or a hatch
    S . . . . . . . . . . . . . . . S        S  side wall: Data Hall Casing, a hatch, or anything (see below)
    S . . . . . . . . . . . . . . . S        A  Accelerator Rack (TileAcceleratorRack, 4 card slots)
    S . A A . A A . A . A A . A A . S        .  air: the aisles
    S . A A . A A . A . A A . A A . S        F  Raised Floor Casing; coolant runs under it
    S . A A . A A . A . A A . A A . S
    F F F F F F F F F F F F F F F F F
    W W W W W W W W W W W W W W W W W

with an aisle along each side wall and two blocks over the racks (mgomezch/AppliedBureaucratics#3).  Inside each end
wall is one empty slice, the same but with no racks, so an aisle runs round the racks.  The FRONT piece is the front
wall and its aisle slice, BACK the back aisle slice and the back wall, and SLICE a slice of racks: at least 5 of
them, up to ABConfig.dataCenterMaxLength - 4.  The rows are symmetric, so a hall reads the same whichever way it
faces.

Up to half of the side wall blocks (S, in the aisle slices too) may be anything at all, air included: doors and
windows, as in a GregTech cleanroom, but not strict about what (mgomezch/AppliedBureaucratics#4).  sideWall counts
them in sideOthers, and checkMachine fails a hall with more than SIDE_ROWS x 2 x slices / 2 of them.  The roof, the
floor and the end walls stay casing.

checkMachine reads the pieces one by one from the front, and after the fifth slice of racks tries BACK at each next
slice before SLICE.  A BACK tried where there is another slice of racks fails, but not before it has counted some of
its side wall blocks and added hatches from its roof, which the SLICE then counts and adds again: Mark records
everything a check adds to, and a failed BACK is rolled back to it.

Capacity is synthetic FTE: ABConfig.dataCenterFtePerCard per Accelerator Card in its racks (about 400 FTE for a full 33
long hall), with no staff, wages or morale; it plans without a committee penalty.  8 job slots and 64 M of Filing a hall.

Upkeep, each scaled by load (busy slots, or plans on the network):
  Power        4 A LuV at full load, a tenth of that idle.
  Coolant      1000 L/s of water from its input hatches, hot water out; distilled water counts double.  Short of
               it, the hall throttles to the floor.
  Pollution    2000 a second at full load, added with Pollution.addPollution; it needs a muffler.

Training (Training): output scales with T from 25 % to 100 %.  Work Logs from the input buses train it, 1/1024 each,
and it drifts back towards 0.6 by 2 % a day unless fed.  A plan the Data Center calculated most of is re-verified with
probability 20 % x (1 - T), charged as its steps again (ComputePolicy.planningEnded): the plan itself is always the
right one.  At T >= 0.95 the controller turns 16 Accelerator Cards and 256 Work Logs from its input buses into
Converged Model Weights over five minutes, the key to the Singularity.
*/

/// The AI Data Center. See Note [The Data Center].
public class MTEDataCenter extends MTEComputeFacility<MTEDataCenter> implements ISurvivalConstructable {

    private static final String FRONT = "front";
    private static final String SLICE = "slice";
    private static final String BACK = "back";
    private static IStructureDefinition<MTEDataCenter> STRUCTURE;

    private static final String END_ROW = "EEEEEEEEEEEEEEEEE";
    private static final String[] END_WALL = { END_ROW, END_ROW, END_ROW, END_ROW, END_ROW, END_ROW, END_ROW, END_ROW };
    private static final String[] FRONT_WALL = { END_ROW, END_ROW, END_ROW, END_ROW, "EEEEEEEE~EEEEEEEE", END_ROW,
        END_ROW, END_ROW };
    private static final String[] AISLE = { "WWWWWWWWWWWWWWWWW", "S---------------S", "S---------------S",
        "S---------------S", "S---------------S", "S---------------S", "FFFFFFFFFFFFFFFFF", "WWWWWWWWWWWWWWWWW" };
    private static final String[] RACKS = { "WWWWWWWWWWWWWWWWW", "S---------------S", "S---------------S",
        "S-AA-AA-A-AA-AA-S", "S-AA-AA-A-AA-AA-S", "S-AA-AA-A-AA-AA-S", "FFFFFFFFFFFFFFFFF", "WWWWWWWWWWWWWWWWW" };
    private static final String[][] FRONT_SHAPE = { FRONT_WALL, AISLE };
    private static final String[][] SLICE_SHAPE = { RACKS };
    private static final String[][] BACK_SHAPE = { AISLE, END_WALL };
    /// Where the controller is in FRONT: the middle column, the middle rack row.
    private static final int H_OFFSET = 8;
    private static final int V_OFFSET = 4;
    /// The rows of a slice with side wall blocks (S): between the roof and the floor.
    private static final int SIDE_ROWS = 5;

    private static final long EU_FULL = 4 * 32768;
    private static final int WATER_PER_SECOND = 1000;
    private static final int WEIGHTS_TICKS = 6000;

    private final List<TileAcceleratorRack> racks = new ArrayList<>();
    private int length;
    /// Side wall blocks that are not Data Hall Casing or a hatch. See Note [The Data Center].
    private int sideOthers;
    private final Training training = new Training();
    private int cards;
    private double load;
    private boolean cooled;
    private FacilityOutput output = FacilityOutput.OFF;
    private Bottleneck bottleneck = Bottleneck.NO_STRUCTURE;
    private int weightsProgress = -1;
    private long dayTicks;

    public MTEDataCenter(final int id, final String name, final String regionalName) {
        super(id, name, regionalName);
    }

    public MTEDataCenter(final String name) {
        super(name);
    }

    @Override
    public MetaTileEntity newMetaEntity(final IGregTechTileEntity tile) {
        return new MTEDataCenter(this.mName);
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        final MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        tt.addMachineType("Compute Facility, AI Data Center")
            .addInfo("We are pleased to announce a reduction in headcount.")
            .addInfo("8 AE2 job slots and 64 M of Filing; no staff")
            .addInfo("Synthetic FTE from the Accelerator Cards in its racks")
            .addInfo("Needs 1000 L/s of water (distilled counts double); pollutes 2000 a second at full load")
            .addInfo("Trained on Work Logs from the offices it replaces; the model drifts unless fed")
            .addInfo("Scheduled to be carbon neutral by a date.")
            .addSeparator()
            .beginVariableStructureBlock(17, 17, 8, 8, 9, ABConfig.dataCenterMaxLength, false)
            .addController("Front end wall, middle")
            .addCasingInfoMin("Data Hall Casing", 100, false)
            .addOtherStructurePart("Accelerator Rack", "The rack rows")
            .addOtherStructurePart("Raised Floor Casing", "The floor under the racks")
            .addEnergyHatch("Any Data Hall Casing", 1)
            .addMaintenanceHatch("Any Data Hall Casing", 1)
            .addInputHatch("Any Data Hall Casing: water", 1)
            .addOutputHatch("Any Data Hall Casing: hot water", 1)
            .addInputBus("Any Data Hall Casing: Work Logs", 1)
            .addMufflerHatch("Roof", 1)
            .addStructureInfo("Up to half the side wall blocks may be anything: doors, windows")
            .toolTipFinisher("Applied Bureaucratics");
        return tt;
    }

    @Override
    public ITexture[] getTexture(final IGregTechTileEntity tile, final ForgeDirection side, final ForgeDirection facing,
        final int colorIndex, final boolean active, final boolean redstone) {
        final ITexture casing = Textures.BlockIcons.getCasingTextureForId(Casing.DATA_HALL.textureIndex());
        if (side == facing) {
            return new ITexture[] { casing,
                TextureFactory.of(active ? ABTextures.MAINFRAME_FRONT_ACTIVE : ABTextures.MAINFRAME_FRONT) };
        }
        return new ITexture[] { casing };
    }

    private static <T> IStructureElement<MTEDataCenter> hallCasing(final Casing casing) {
        return buildHatchAdder(MTEDataCenter.class)
            .atLeast(Energy, Maintenance, InputHatch, OutputHatch, InputBus, OutputBus, Muffler)
            .casingIndex(Casing.DATA_HALL.textureIndex())
            .hint(1)
            .buildAndChain(StructureUtility.ofBlock(ModBlocks.casing, casing.meta()));
    }

    /// A side wall block: casing or a hatch, or anything else, counted. See Note [The Data Center].
    private static IStructureElement<MTEDataCenter> sideWall() {
        return StructureUtility.ofChain(
            hallCasing(Casing.DATA_HALL),
            StructureUtility.onElementPass(t -> t.sideOthers++, StructureUtility.ofHint(1)));
    }

    @Override
    public IStructureDefinition<MTEDataCenter> getStructureDefinition() {
        if (STRUCTURE == null) {
            STRUCTURE = StructureDefinition.<MTEDataCenter>builder()
                .addShape(FRONT, FRONT_SHAPE)
                .addShape(SLICE, SLICE_SHAPE)
                .addShape(BACK, BACK_SHAPE)
                .addElement('E', hallCasing(Casing.DATA_HALL))
                .addElement('W', hallCasing(Casing.DATA_HALL))
                .addElement('S', sideWall())
                .addElement('F', StructureUtility.ofBlock(ModBlocks.casing, Casing.RAISED_FLOOR.meta()))
                .addElement(
                    'A',
                    StructureUtility.ofChain(
                        StructureUtility.ofTileAdder(MTEDataCenter::addRack, ModBlocks.acceleratorRack, 0),
                        StructureUtility.ofBlock(ModBlocks.acceleratorRack, 0)))
                .addElement('-', StructureUtility.isAir())
                .build();
        }
        return STRUCTURE;
    }

    private boolean addRack(final @Nullable TileEntity tile) {
        if (tile instanceof TileAcceleratorRack rack) {
            this.racks.add(rack);
            return true;
        }
        return false;
    }

    @Override
    public void checkMachine(final IGregTechTileEntity tile, final ItemStack stack, final List<StructureError> errors) {
        this.mEnergyHatches.clear();
        this.mInputBusses.clear();
        this.mOutputBusses.clear();
        this.mInputHatches.clear();
        this.mOutputHatches.clear();
        this.mMaintenanceHatches.clear();
        this.mMufflerHatches.clear();
        this.racks.clear();
        this.length = 0;
        this.sideOthers = 0;
        if (!this.checkPiece(FRONT, H_OFFSET, V_OFFSET, 0, errors)) {
            return;
        }
        // Slices of racks behind the front aisle until the back aisle, at least 5 of them.
        final int maxSlices = maxRackSlices();
        int slices = 0;
        final List<StructureError> ignored = new ArrayList<>();
        while (true) {
            if (slices >= 5) {
                final Mark mark = this.mark();
                if (this.checkPiece(BACK, H_OFFSET, V_OFFSET, -(slices + 2), ignored)) {
                    break;
                }
                ignored.clear();
                this.rollBack(mark);
            }
            if (slices == maxSlices) {
                this.checkPiece(BACK, H_OFFSET, V_OFFSET, -(slices + 2), errors);
                return;
            }
            if (!this.checkPiece(SLICE, H_OFFSET, V_OFFSET, -(slices + 2), errors)) {
                return;
            }
            slices++;
        }
        this.length = slices + 4;
        final int sideWalls = SIDE_ROWS * 2 * (slices + 2);
        if (this.sideOthers * 2 > sideWalls) {
            errors.add(
                StructureErrors.of(
                    "appliedbureaucratics.structure_error.side_walls",
                    TranslatableText.literal(this.sideOthers),
                    TranslatableText.literal(sideWalls / 2)));
            return;
        }
        this.checkHasEnergyHatch(errors);
        this.checkOneMaintenanceHatch(errors);
        this.checkHasInputHatch(errors);
        this.checkHasInputBus(errors);
        if (this.mMufflerHatches.isEmpty()) {
            this.checkHasMufflerHatch(errors);
        }
        if (errors.isEmpty()) {
            this.checkMaintenance();
        }
    }

    private static int maxRackSlices() {
        return Math.max(5, ABConfig.dataCenterMaxLength - 4);
    }

    /// How many slices of racks a blueprint of `stack` builds: 5, and one more for each item past the first.
    private static int rackSlices(final ItemStack stack) {
        return Math.max(5, Math.min(maxRackSlices(), stack.stackSize + 4));
    }

    /// How far checkMachine had got: the size of everything a piece's check adds to.
    private record Mark(int energy, int inputBusses, int outputBusses, int inputHatches, int outputHatches,
        int maintenance, int mufflers, int racks, int sideOthers) {}

    private Mark mark() {
        return new Mark(
            this.mEnergyHatches.size(),
            this.mInputBusses.size(),
            this.mOutputBusses.size(),
            this.mInputHatches.size(),
            this.mOutputHatches.size(),
            this.mMaintenanceHatches.size(),
            this.mMufflerHatches.size(),
            this.racks.size(),
            this.sideOthers);
    }

    /// Undoes what the checks since `mark` added. See Note [The Data Center].
    private void rollBack(final Mark mark) {
        truncate(this.mEnergyHatches, mark.energy());
        truncate(this.mInputBusses, mark.inputBusses());
        truncate(this.mOutputBusses, mark.outputBusses());
        truncate(this.mInputHatches, mark.inputHatches());
        truncate(this.mOutputHatches, mark.outputHatches());
        truncate(this.mMaintenanceHatches, mark.maintenance());
        truncate(this.mMufflerHatches, mark.mufflers());
        truncate(this.racks, mark.racks());
        this.sideOthers = mark.sideOthers();
    }

    private static void truncate(final List<?> list, final int size) {
        if (list.size() > size) {
            list.subList(size, list.size())
                .clear();
        }
    }

    @Override
    public boolean checkMachine(final IGregTechTileEntity tile, final ItemStack stack) {
        return this.checkMachine_TT(tile);
    }

    @Override
    public void construct(final ItemStack stack, final boolean hintsOnly) {
        final int slices = rackSlices(stack);
        this.buildPiece(FRONT, stack, hintsOnly, H_OFFSET, V_OFFSET, 0);
        for (int i = 0; i < slices; i++) {
            this.buildPiece(SLICE, stack, hintsOnly, H_OFFSET, V_OFFSET, -(i + 2));
        }
        this.buildPiece(BACK, stack, hintsOnly, H_OFFSET, V_OFFSET, -(slices + 2));
    }

    @Override
    public int survivalConstruct(final ItemStack stack, final int budget, final ISurvivalBuildEnvironment env) {
        if (this.mMachine) {
            return -1;
        }
        final int slices = rackSlices(stack);
        int built = this.survivialBuildPiece(FRONT, stack, H_OFFSET, V_OFFSET, 0, budget, env, false, true);
        if (built >= 0) {
            return built;
        }
        for (int i = 0; i < slices; i++) {
            built = this.survivialBuildPiece(SLICE, stack, H_OFFSET, V_OFFSET, -(i + 2), budget, env, false, true);
            if (built >= 0) {
                return built;
            }
        }
        return this.survivialBuildPiece(BACK, stack, H_OFFSET, V_OFFSET, -(slices + 2), budget, env, false, true);
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        this.mMaxProgresstime = 20;
        this.mEfficiency = 10000 - (this.getIdealStatus() - this.getRepairStatus()) * 1000;
        this.mEfficiencyIncrease = 10000;
        this.mEUt = (int) -Math.max(EU_FULL / 10, EU_FULL * this.load);
        return CheckRecipeResultRegistry.SUCCESSFUL;
    }

    @Override
    protected int structureReach() {
        return ABConfig.dataCenterMaxLength + 1;
    }

    @Override
    protected void facilityTick() {
        this.slots.setSlotCount(this.mMachine ? ABConfig.dataCenterSlots : 0);
        if (this.ticks % 20 == 0) {
            this.recompute();
        }
        if (this.weightsProgress >= 0 && this.isRunning() && ++this.weightsProgress >= WEIGHTS_TICKS) {
            this.weightsProgress = -1;
            this.addOutputPartial(ItemComponent.Kind.CONVERGED_MODEL_WEIGHTS.stack(1));
        }
    }

    private void recompute() {
        this.cards = 0;
        for (final TileAcceleratorRack rack : this.racks) {
            if (!rack.isInvalid()) {
                this.cards += rack.cards();
            }
        }
        final boolean busy = this.slots.anyBusy() || this.computeGrid() != null && this.computeGrid()
            .hasPlansInProgress();
        this.load = busy ? 1 : 0.1;
        if (!this.mMachine) {
            this.setOff(Bottleneck.NO_STRUCTURE);
            return;
        }
        if (!this.isRunning()) {
            this.setOff(Bottleneck.NO_POWER);
            return;
        }
        this.train();
        this.cooled = this.cool();
        if (busy) {
            Pollution.addPollution(this.getBaseMetaTileEntity(), (int) (ABConfig.dataCenterPollution * this.load));
        }
        if (this.cards == 0) {
            this.setOff(Bottleneck.NO_HARDWARE);
            return;
        }
        final double fte = this.cards * ABConfig.dataCenterFtePerCard;
        final Workforce.Split split = Workforce.split(
            java.util.Collections
                .singletonList(OrgUnit.worker(fte, com.gtnewhorizons.appliedbureaucratics.compute.Affinity.NONE)),
            this.planningShare());
        final double factor = this.cooled ? this.training.outputFactor() : ComputeSettings.get().floor;
        this.output = FacilityOutput.compute(split, factor, true, false, 1, 1);
        this.slots.setFiling(ABConfig.dataCenterFiling);
        this.slots.setDispatchRate(this.output.dispatchRate());
        this.bottleneck = !this.cooled ? Bottleneck.NO_COOLANT
            : this.training.get() < 0.95 ? Bottleneck.UNTRAINED : Bottleneck.NONE;
    }

    private void setOff(final Bottleneck why) {
        this.output = FacilityOutput.OFF;
        this.slots.setDispatchRate(0);
        this.bottleneck = why;
    }

    /// Feeds Work Logs, lets the model drift once a day, and starts Converged Model Weights when it can.
    private void train() {
        this.training.feed(this.takeFromInputs(ItemComponent.Kind.WORK_LOG::is, 16));
        this.dayTicks += 20;
        if (this.dayTicks >= 24000) {
            this.dayTicks -= 24000;
            this.training.day();
        }
        if (this.weightsProgress < 0 && this.training.get() >= 0.95
            && this.countInputs(ItemComponent.Kind.ACCELERATOR_CARD::is, s -> 1) >= 16
            && this.countInputs(ItemComponent.Kind.WORK_LOG::is, s -> 1) >= 256) {
            this.takeFromInputs(ItemComponent.Kind.ACCELERATOR_CARD::is, 16);
            this.takeFromInputs(ItemComponent.Kind.WORK_LOG::is, 256);
            this.weightsProgress = 0;
        }
    }

    /// Drains a second of coolant, at the load, and returns it hot. Distilled water counts double.
    private boolean cool() {
        final int needed = (int) Math.ceil(WATER_PER_SECOND * this.load);
        final FluidStack distilled = FluidRegistry.getFluidStack("ic2distilledwater", (needed + 1) / 2);
        if (distilled != null && this.depleteInput(distilled)) {
            this.returnHot(needed);
            return true;
        }
        final FluidStack water = FluidRegistry.getFluidStack("water", needed);
        if (water != null && this.depleteInput(water)) {
            this.returnHot(needed);
            return true;
        }
        return false;
    }

    private void returnHot(final int amount) {
        final FluidStack hot = FluidRegistry.getFluidStack("ic2hotwater", amount);
        if (hot != null) {
            this.addOutput(hot);
        }
    }

    public Training getTraining() {
        return this.training;
    }

    @Override
    public double getPlanningRate() {
        return this.output.planningRate();
    }

    @Override
    public boolean isStaffed() {
        return false;
    }

    @Override
    public boolean couldPlan() {
        return this.output != FacilityOutput.OFF;
    }

    @Override
    public double hallucinationChance() {
        return this.training.hallucinationChance();
    }

    @Override
    public @Nullable String getHostedCPUName(final HostedCraftingCPUCluster cpu) {
        final int i = new ArrayList<>(this.slots.getCPUs()).indexOf(cpu);
        return String.format(Locale.ROOT, "Hall A, rack %d", Math.max(0, i) + 1);
    }

    @Override
    public List<String> statusLines() {
        final List<String> lines = new ArrayList<>();
        lines.add(StatCollector.translateToLocal(this.bottleneck.key()));
        lines.add(
            String.format(
                Locale.ROOT,
                "  planning %.2f steps/s, dispatch %.2f ops/s, filing %d/%d B, slots %d, slots busy %d",
                this.output.planningRate(),
                this.output.dispatchRate(),
                this.slots.getUsedFiling(),
                this.slots.getFiling(),
                this.slots.getCPUs()
                    .size(),
                this.slots.getBusyCount()));
        lines.add(
            String.format(
                Locale.ROOT,
                "  datacenter: length %d, %d racks, %d cards, side walls %d other, training %.3f, cooled %s, load %.1f, "
                    + "weights %s",
                this.length,
                this.racks.size(),
                this.cards,
                this.sideOthers,
                this.training.get(),
                this.cooled ? "yes" : "no",
                this.load,
                this.weightsProgress < 0 ? "idle" : this.weightsProgress * 100 / WEIGHTS_TICKS + " %"));
        return lines;
    }

    @Override
    public void getInfoData(final List<IChatComponent> info) {
        super.getInfoData(info);
        for (final String line : this.statusLines()) {
            info.add(new ChatComponentText(line));
        }
    }

    @Override
    public void saveNBTData(final NBTTagCompound tag) {
        super.saveNBTData(tag);
        tag.setDouble("training", this.training.get());
        tag.setInteger("weightsProgress", this.weightsProgress);
        tag.setLong("dayTicks", this.dayTicks);
    }

    @Override
    public void loadNBTData(final NBTTagCompound tag) {
        super.loadNBTData(tag);
        this.training.set(tag.getDouble("training"));
        this.weightsProgress = tag.hasKey("weightsProgress") ? tag.getInteger("weightsProgress") : -1;
        this.dayTicks = tag.getLong("dayTicks");
    }
}
