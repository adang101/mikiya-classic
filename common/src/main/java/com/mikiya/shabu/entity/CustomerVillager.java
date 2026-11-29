package com.mikiya.shabu.entity;

import com.mikiya.shabu.block.RedSeatBlock;
import com.mikiya.shabu.block.SpillBlock;
import com.mikiya.shabu.entity.ai.CustomerFollowEscortGoal;
import com.mikiya.shabu.entity.ai.CustomerTravelGoal;
import com.mikiya.shabu.entity.ai.CustomerWanderGoal;
import com.mikiya.shabu.game.CustomerHooks;
import com.mikiya.shabu.game.GameManager;
import com.mikiya.shabu.registry.ModBlocks;
import com.mikiya.shabu.registry.ModEntities;
import com.mikiya.shabu.structure.RestaurantLayout;
import com.mikiya.shabu.structure.TableInfo;
import dev.architectury.networking.NetworkManager;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** AI restaurant customer, rendered with the vanilla villager model. */
public class CustomerVillager extends PathfinderMob {
    private static final EntityDataAccessor<Integer> TABLE_NUMBER =
            SynchedEntityData.defineId(CustomerVillager.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> LOST =
            SynchedEntityData.defineId(CustomerVillager.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> UPSET =
            SynchedEntityData.defineId(CustomerVillager.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> STATE =
            SynchedEntityData.defineId(CustomerVillager.class, EntityDataSerializers.INT);

    /** How high above the seat block's base the sitter's feet are placed (seat is half height). */
    private static final double SIT_HEIGHT = 0.38;

    private UUID groupId = new UUID(0L, 0L);
    @Nullable
    private BlockPos seatPos;
    @Nullable
    private BlockPos assignedSeat;
    @Nullable
    private BlockPos homePos;
    @Nullable
    private ErrandType errandType;
    @Nullable
    private BlockPos errandTarget;
    @Nullable
    private UUID escortId;
    @Nullable
    private BlockPos queueSpot;
    private boolean queueArrived;

    private boolean errandArrived;
    private int errandWait;
    private int legTicks;
    private int stuckTicks;
    private int spillAtTick = -1;
    private boolean vip;
    private int leaveTicks;
    private int escortMissing;
    private int wrongCooldown;
    private double lastX;
    private double lastZ;
    private final Set<Long> touchedSpills = new HashSet<>();

    public CustomerVillager(EntityType<? extends CustomerVillager> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setCustomNameVisible(true);
        if (getNavigation() instanceof GroundPathNavigation nav) {
            nav.setCanOpenDoors(true);
            nav.setCanFloat(true);
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    // ------------------------------------------------------------------ public API

    public static CustomerVillager spawn(ServerLevel level, BlockPos at, int tableNumber, UUID groupId, boolean lost) {
        CustomerVillager v = ModEntities.CUSTOMER_VILLAGER.get().create(level);
        if (v == null) {
            throw new IllegalStateException("Could not create customer villager");
        }
        v.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.random.nextFloat() * 360.0F, 0.0F);
        v.setYHeadRot(v.getYRot());
        v.groupId = groupId;
        v.homePos = at;
        v.setTableNumber(tableNumber);
        v.setLost(lost);
        v.setState(CustomerState.ARRIVING);
        v.lastX = v.getX();
        v.lastZ = v.getZ();
        level.addFreshEntity(v);
        return v;
    }

    public int tableNumber() {
        return entityData.get(TABLE_NUMBER);
    }

    public UUID groupId() {
        return groupId;
    }

    public boolean isLost() {
        return entityData.get(LOST);
    }

    public boolean isUpset() {
        return entityData.get(UPSET);
    }

    public CustomerState state() {
        CustomerState[] values = CustomerState.values();
        return values[Math.min(Math.max(entityData.get(STATE), 0), values.length - 1)];
    }

    @Nullable
    public BlockPos seatPos() {
        return seatPos;
    }

    @Nullable
    public UUID escortingPlayer() {
        return escortId;
    }

    public double messChanceMultiplier() {
        return (isUpset() ? CustomerTuning.UPSET_MULTIPLIER : 1.0) * CustomerHooks.get().messChanceMultiplier(this);
    }

    /** VIP guests get a gold name tag ("VIP · Table N"). */
    public void setVip(boolean vip) {
        this.vip = vip;
        updateName();
    }

    public boolean isVip() {
        return vip;
    }

    public void setUpset(boolean upset) {
        entityData.set(UPSET, upset);
        updateName();
    }

    /** Walks to {@code spot} in the host stand queue and waits there (QUEUED). */
    public void sendToQueue(BlockPos spot) {
        if (level().isClientSide) {
            return;
        }
        queueSpot = spot;
        queueArrived = false;
        legTicks = 0;
        stuckTicks = 0;
        setState(CustomerState.QUEUED);
    }

    public boolean isQueued() {
        return state() == CustomerState.QUEUED;
    }

    /**
     * The host picked a table: leave the queue and walk to {@code seat} of table {@code tableNumber}. A lost customer
     * wanders off instead and has to be escorted to the table by a player.
     */
    public void walkToTable(int tableNumber, BlockPos seat, boolean lost) {
        if (level().isClientSide) {
            return;
        }
        queueSpot = null;
        queueArrived = false;
        setTableNumber(tableNumber);
        assignedSeat = seat;
        entityData.set(LOST, lost);
        getNavigation().stop();
        legTicks = 0;
        stuckTicks = 0;
        setState(lost ? CustomerState.LOST_WANDERING : CustomerState.WALKING_TO_TABLE);
    }

    /** Sets the seat this customer should walk to (WALKING_TO_TABLE). */
    public void assignSeat(BlockPos seat) {
        this.assignedSeat = seat;
    }

    /** Stands up, walks to {@code target}, waits 3-6 s, fires onErrandArrived, then walks back and re-sits. */
    public void sendOnErrand(ErrandType type, BlockPos target) {
        if (level().isClientSide || seatPos == null) {
            return;
        }
        CustomerState st = state();
        if (st == CustomerState.LEAVING || st == CustomerState.ON_ERRAND || st == CustomerState.RETURNING) {
            return;
        }
        standUp();
        errandType = type;
        errandTarget = target;
        errandArrived = false;
        legTicks = 0;
        stuckTicks = 0;
        setState(CustomerState.ON_ERRAND);
        double chance = CustomerTuning.SPILL_CHANCE * messChanceMultiplier();
        spillAtTick = random.nextDouble() < chance ? 8 + random.nextInt(50) : -1;
    }

    /** Stands up and walks to the entrance, then discards itself (or after a 60 s timeout). */
    public void leave() {
        if (level().isClientSide) {
            return;
        }
        standUp();
        errandType = null;
        errandTarget = null;
        escortId = null;
        entityData.set(LOST, false);
        getNavigation().stop();
        leaveTicks = 0;
        stuckTicks = 0;
        setState(CustomerState.LEAVING);
    }

    /** Seats this customer immediately at {@code seat} (teleports it there). Fires no hooks. */
    public void forceSit(BlockPos seat) {
        if (level().isClientSide) {
            return;
        }
        releaseVehicle();
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        seatPos = seat;
        assignedSeat = seat;
        escortId = null;
        errandType = null;
        errandTarget = null;
        entityData.set(LOST, false);
        stuckTicks = 0;
        setState(CustomerState.SEATED);

        float yaw = seatFacing(seat).toYRot();
        double x = seat.getX() + 0.5;
        double y = seat.getY() + SIT_HEIGHT;
        double z = seat.getZ() + 0.5;
        SeatEntity seatEntity = new SeatEntity(ModEntities.SEAT.get(), level());
        seatEntity.moveTo(x, y, z, yaw, 0.0F);
        level().addFreshEntity(seatEntity);
        moveTo(x, y, z, yaw, 0.0F);
        yBodyRot = yaw;
        yBodyRotO = yaw;
        setYHeadRot(yaw);
        startRiding(seatEntity, true);
    }

    /** Dismounts from the seat (if any) and steps off to a free adjacent tile. Does not change state. */
    public void standUp() {
        if (level().isClientSide) {
            return;
        }
        boolean wasRiding = isPassenger();
        releaseVehicle();
        if (wasRiding && seatPos != null) {
            moveToStandPosition(seatPos);
        }
    }

    /**
     * Called by seat clicks of the escorting player.
     *
     * @return true if the click was consumed (the villager sat, or the player was told it is the wrong seat)
     */
    public boolean usherTo(ServerPlayer player, BlockPos seat) {
        if (state() != CustomerState.ESCORTED) {
            return false;
        }
        TableInfo owner = tableOfSeat(layout(), seat);
        boolean belongs = owner != null && owner.number() == tableNumber();
        if (belongs && isSeatFreeFor(seat)) {
            forceSit(seat);
            CustomerHooks.get().onSeated(this, seat, player);
            return true;
        }
        if (wrongCooldown <= 0) {
            wrongCooldown = 10;
            player.displayClientMessage(Component.literal("That's not table " + tableNumber() + "!")
                    .withStyle(ChatFormatting.RED), true);
            CustomerHooks.get().onWrongSeat(this, player, seat);
        }
        return true;
    }

    /** True if {@code seat} is a red seat that nobody holds and the game listener allows. */
    public boolean isSeatFreeFor(BlockPos seat) {
        if (!(level() instanceof ServerLevel sl)) {
            return false;
        }
        if (!sl.getBlockState(seat).is(ModBlocks.RED_SEAT.get())) {
            return false;
        }
        return !isSeatHeldByOther(sl, seat, this) && CustomerHooks.get().isSeatFree(sl, seat);
    }

    // ------------------------------------------------------------------ AI hooks

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(2, new CustomerFollowEscortGoal(this, 1.0));
        goalSelector.addGoal(3, new CustomerTravelGoal(this, 0.9));
        goalSelector.addGoal(4, new CustomerWanderGoal(this, 0.6));
        goalSelector.addGoal(9, new LookAtPlayerGoal(this, Player.class, 6.0F));
    }

    /** The block the travel goal should currently walk to, or null if not travelling. */
    @Nullable
    public BlockPos travelTarget() {
        switch (state()) {
            case WALKING_TO_TABLE:
                return assignedSeat;
            case QUEUED:
                return queueArrived ? null : queueSpot;
            case ON_ERRAND:
                return errandArrived ? null : errandTarget;
            case RETURNING:
                return seatPos;
            case LEAVING:
                RestaurantLayout layout = layout();
                return layout == null ? null : layout.entrance();
            default:
                return null;
        }
    }

    @Nullable
    public Player escortPlayer() {
        return escortId == null ? null : level().getPlayerByUUID(escortId);
    }

    /** Area lost customers wander in. */
    public AABB wanderArea() {
        AABB area = diningArea();
        if (area != null) {
            return area;
        }
        BlockPos home = homePos != null ? homePos : blockPosition();
        return new AABB(home).inflate(8.0);
    }

    @Nullable
    private AABB diningArea() {
        RestaurantLayout layout = layout();
        if (layout == null) {
            return null;
        }
        if (layout.diningArea() != null) {
            return layout.diningArea();
        }
        if (layout.bounds() == null) {
            return null;
        }
        AABB b = layout.bounds();
        if (b.getXsize() <= 8 || b.getZsize() <= 8) {
            return b;
        }
        return b.deflate(2.0);
    }

    // ------------------------------------------------------------------ ticking

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            return;
        }
        serverTick();
    }

    private void serverTick() {
        if (wrongCooldown > 0) {
            wrongCooldown--;
        }
        CustomerState st = state();
        switch (st) {
            case ARRIVING -> tickArriving();
            case QUEUED -> tickQueued();
            case WALKING_TO_TABLE -> tickWalkingToTable();
            case ESCORTED -> tickEscorted();
            case SEATED -> tickSeated();
            case ON_ERRAND -> tickErrand();
            case RETURNING -> tickReturning();
            case LEAVING -> tickLeaving();
            default -> {
            }
        }
        if (!isRemoved()) {
            trackStuck(st);
            tickSpillContact();
        }
    }

    private void tickArriving() {
        if (homePos == null) {
            homePos = blockPosition();
        }
        setState(isLost() ? CustomerState.LOST_WANDERING : CustomerState.WALKING_TO_TABLE);
        legTicks = 0;
    }

    private void tickQueued() {
        if (queueSpot == null) {
            queueArrived = true;
            return;
        }
        if (queueArrived) {
            getNavigation().stop();
            return;
        }
        legTicks++;
        if (near(queueSpot, 0.9) || stuckTicks > 100 || legTicks > 600) {
            queueArrived = true;
            getNavigation().stop();
            if (!near(queueSpot, 2.5)) {
                moveTo(queueSpot.getX() + 0.5, queueSpot.getY(), queueSpot.getZ() + 0.5, getYRot(), 0.0F);
            }
        }
    }

    private void tickWalkingToTable() {
        if (assignedSeat == null) {
            if (tickCount % 20 == 0) {
                assignedSeat = pickFreeSeat();
            }
            return;
        }
        legTicks++;
        if (near(assignedSeat, CustomerTuning.SEAT_ARRIVE_DISTANCE)
                || stuckTicks > CustomerTuning.STUCK_TELEPORT_TICKS || legTicks > 1200) {
            BlockPos seat = assignedSeat;
            forceSit(seat);
            CustomerHooks.get().onSeated(this, seat, null);
        }
    }

    private void tickEscorted() {
        Player player = escortPlayer();
        if (player == null || !player.isAlive()) {
            if (++escortMissing > 200) {
                escortId = null;
                entityData.set(LOST, true);
                setState(CustomerState.LOST_WANDERING);
            }
            return;
        }
        escortMissing = 0;
        double dist = distanceTo(player);
        if (dist > CustomerTuning.ESCORT_TELEPORT_DISTANCE
                || (dist > 3.0 && stuckTicks >= CustomerTuning.ESCORT_STUCK_TELEPORT_TICKS)) {
            teleportNear(player);
            stuckTicks = 0;
        }
    }

    private void tickSeated() {
        if (seatPos == null) {
            setState(CustomerState.WALKING_TO_TABLE);
            return;
        }
        if (getVehicle() == null) {
            if (tickCount % 20 == 0) {
                forceSit(seatPos);
            }
            return;
        }
        float yaw = seatFacing(seatPos).toYRot();
        setYRot(yaw);
        yBodyRot = yaw;
        getNavigation().stop();
    }

    private void tickErrand() {
        if (errandTarget == null || errandType == null) {
            setState(seatPos != null ? CustomerState.RETURNING : CustomerState.WALKING_TO_TABLE);
            return;
        }
        if (!errandArrived) {
            legTicks++;
            if (legTicks == spillAtTick) {
                dropMessAlongWalk();
            }
            if (near(errandTarget, 2.2) || stuckTicks > CustomerTuning.STUCK_TELEPORT_TICKS || legTicks > 1200) {
                errandArrived = true;
                errandWait = CustomerTuning.ERRAND_WAIT_MIN_TICKS
                        + random.nextInt(CustomerTuning.ERRAND_WAIT_MAX_TICKS - CustomerTuning.ERRAND_WAIT_MIN_TICKS + 1);
                getNavigation().stop();
                CustomerHooks.get().onErrandArrived(this, errandType, errandTarget);
            }
        } else if (--errandWait <= 0) {
            setState(CustomerState.RETURNING);
            legTicks = 0;
            stuckTicks = 0;
        }
    }

    private void tickReturning() {
        if (seatPos == null) {
            setState(CustomerState.WALKING_TO_TABLE);
            return;
        }
        legTicks++;
        if (near(seatPos, CustomerTuning.SEAT_ARRIVE_DISTANCE)
                || stuckTicks > CustomerTuning.STUCK_TELEPORT_TICKS || legTicks > 1200) {
            forceSit(seatPos);
        }
    }

    private void tickLeaving() {
        leaveTicks++;
        RestaurantLayout layout = layout();
        BlockPos entrance = layout == null ? null : layout.entrance();
        if (entrance == null || near(entrance, 2.5) || leaveTicks > CustomerTuning.LEAVE_TIMEOUT_TICKS) {
            CustomerHooks.get().onLeft(this);
            discard();
        }
    }

    private void trackStuck(CustomerState st) {
        boolean walking = st == CustomerState.WALKING_TO_TABLE || st == CustomerState.RETURNING
                || (st == CustomerState.QUEUED && !queueArrived)
                || st == CustomerState.LEAVING || st == CustomerState.ESCORTED
                || (st == CustomerState.ON_ERRAND && !errandArrived);
        double dx = getX() - lastX;
        double dz = getZ() - lastZ;
        lastX = getX();
        lastZ = getZ();
        if (walking && dx * dx + dz * dz < 0.0004) {
            stuckTicks++;
        } else {
            stuckTicks = 0;
        }
    }

    private boolean near(BlockPos pos, double horizontal) {
        double dx = getX() - (pos.getX() + 0.5);
        double dz = getZ() - (pos.getZ() + 0.5);
        return dx * dx + dz * dz <= horizontal * horizontal && Math.abs(getY() - pos.getY()) < 2.5;
    }

    // ------------------------------------------------------------------ hits

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.hurt(source, amount); // /kill and the void
        }
        if (!level().isClientSide && source.getEntity() instanceof ServerPlayer player) {
            handleHit(player);
        }
        return false;
    }

    private void handleHit(ServerPlayer player) {
        CustomerState st = state();
        if (st == CustomerState.ESCORTED || st == CustomerState.LEAVING || st == CustomerState.ARRIVING
                || st == CustomerState.QUEUED) {
            return;
        }
        if (isLost() || st == CustomerState.LOST_WANDERING) {
            startEscort(player);
            return;
        }
        if (!isUpset()) {
            setUpset(true);
            if (level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.ANGRY_VILLAGER, getX(), getY() + 2.0, getZ(), 6, 0.3, 0.2, 0.3, 0.0);
            }
            player.displayClientMessage(Component.literal("Table " + tableNumber() + " is upset!")
                    .withStyle(ChatFormatting.RED), true);
            CustomerHooks.get().onUpsetHit(this, player);
        }
    }

    private void startEscort(ServerPlayer player) {
        releaseVehicle();
        escortId = player.getUUID();
        escortMissing = 0;
        stuckTicks = 0;
        entityData.set(LOST, false);
        setState(CustomerState.ESCORTED);
        getNavigation().stop();
        player.displayClientMessage(Component.literal("Table " + tableNumber()
                + ": hit or right-click one of its seats!").withStyle(ChatFormatting.GOLD), true);
        CustomerHooks.get().onEscortStarted(this, player);
    }

    // ------------------------------------------------------------------ messes

    private void dropMessAlongWalk() {
        if (!(level() instanceof ServerLevel sl)) {
            return;
        }
        BlockPos here = blockPosition();
        if (random.nextDouble() >= CustomerTuning.SPILL_FRACTION) {
            BlockPos behind = here.relative(getDirection().getOpposite());
            if (canPlaceMess(sl, behind, true)) {
                placeMess(sl, behind, true);
                return;
            }
        }
        if (canPlaceMess(sl, here, false)) {
            placeMess(sl, here, false);
            return;
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos p = here.relative(d);
            if (canPlaceMess(sl, p, false)) {
                placeMess(sl, p, false);
                return;
            }
        }
    }

    private void placeMess(ServerLevel sl, BlockPos pos, boolean obstacle) {
        BlockState state = (obstacle ? ModBlocks.MESS_OBSTACLE : ModBlocks.SPILL).get().defaultBlockState();
        sl.setBlock(pos, state, 3);
        CustomerHooks.get().onMessCreated(sl, pos, obstacle, this);
    }

    private boolean canPlaceMess(ServerLevel sl, BlockPos pos, boolean obstacle) {
        RestaurantLayout layout = layout();
        AABB area = diningArea();
        if (layout == null || area == null) {
            return false;
        }
        if (!area.contains(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)) {
            return false;
        }
        if (!sl.getBlockState(pos).isAir()) {
            return false;
        }
        BlockPos below = pos.below();
        if (!sl.getBlockState(below).isFaceSturdy(sl, below, Direction.UP)) {
            return false;
        }
        BlockPos entrance = layout.entrance();
        if (entrance != null && entrance.distSqr(pos)
                < CustomerTuning.ENTRANCE_CLEAR_RADIUS * CustomerTuning.ENTRANCE_CLEAR_RADIUS) {
            return false;
        }
        if (obstacle) {
            // never in a narrow gap / doorway (solid on both opposite sides)
            if ((blocked(sl, pos.west()) && blocked(sl, pos.east()))
                    || (blocked(sl, pos.north()) && blocked(sl, pos.south()))) {
                return false;
            }
            if (!sl.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static boolean blocked(ServerLevel sl, BlockPos pos) {
        return !sl.getBlockState(pos).getCollisionShape(sl, pos).isEmpty();
    }

    /** Slides on spills and has a one-time extra chance per spill to create another one nearby. */
    private void tickSpillContact() {
        if (!onGround() || !(level() instanceof ServerLevel sl)) {
            SpillBlock.applySlide(this);
            return;
        }
        BlockPos p = blockPosition();
        if (sl.getBlockState(p).getBlock() instanceof SpillBlock) {
            if (touchedSpills.add(p.asLong())) {
                if (touchedSpills.size() > 64) {
                    touchedSpills.clear();
                    touchedSpills.add(p.asLong());
                }
                if (random.nextDouble() < CustomerTuning.SPILL_STEP_CHANCE) {
                    for (int i = 0; i < 8; i++) {
                        BlockPos q = p.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2);
                        if (!q.equals(p) && canPlaceMess(sl, q, false)) {
                            placeMess(sl, q, false);
                            break;
                        }
                    }
                }
            }
        }
        SpillBlock.applySlide(this);
    }

    // ------------------------------------------------------------------ seats / layout helpers

    @Nullable
    private RestaurantLayout layout() {
        if (level().getServer() == null) {
            return null;
        }
        return GameManager.get(level().getServer()).layout();
    }

    @Nullable
    public static TableInfo tableOfSeat(@Nullable RestaurantLayout layout, BlockPos seat) {
        if (layout == null) {
            return null;
        }
        for (TableInfo t : layout.tables()) {
            if (t.seatPositions().contains(seat)) {
                return t;
            }
        }
        return null;
    }

    @Nullable
    private static TableInfo tableByNumber(@Nullable RestaurantLayout layout, int number) {
        if (layout == null) {
            return null;
        }
        for (TableInfo t : layout.tables()) {
            if (t.number() == number) {
                return t;
            }
        }
        return null;
    }

    /** The seat this customer currently holds (reserves), or null. */
    @Nullable
    private BlockPos heldSeat() {
        return switch (state()) {
            case SEATED, ON_ERRAND, RETURNING -> seatPos;
            case WALKING_TO_TABLE -> assignedSeat;
            default -> null;
        };
    }

    private static boolean isSeatHeldByOther(ServerLevel sl, BlockPos seat, @Nullable CustomerVillager except) {
        List<CustomerVillager> list = sl.getEntitiesOfClass(CustomerVillager.class,
                new AABB(seat).inflate(CustomerTuning.USHER_SEARCH_RADIUS * 2));
        for (CustomerVillager v : list) {
            if (v != except && !v.isRemoved() && seat.equals(v.heldSeat())) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private BlockPos pickFreeSeat() {
        TableInfo table = tableByNumber(layout(), tableNumber());
        if (table == null || !(level() instanceof ServerLevel)) {
            return null;
        }
        for (BlockPos seat : table.seatPositions()) {
            if (isSeatFreeFor(seat)) {
                return seat;
            }
        }
        return null;
    }

    private Direction seatFacing(BlockPos seat) {
        BlockState bs = level().getBlockState(seat);
        if (bs.is(ModBlocks.RED_SEAT.get())) {
            return bs.getValue(RedSeatBlock.FACING);
        }
        TableInfo t = tableOfSeat(layout(), seat);
        if (t != null) {
            int idx = t.seatPositions().indexOf(seat);
            if (idx >= 0 && idx < t.seatFacings().size()) {
                return t.seatFacings().get(idx);
            }
        }
        return Direction.NORTH;
    }

    private void releaseVehicle() {
        Entity vehicle = getVehicle();
        if (vehicle != null) {
            stopRiding();
            if (vehicle instanceof SeatEntity && !level().isClientSide) {
                vehicle.discard();
            }
        }
    }

    private void moveToStandPosition(BlockPos seat) {
        Direction facing = seatFacing(seat);
        Direction[] order = {facing.getOpposite(), facing.getClockWise(), facing.getCounterClockWise(), facing};
        for (Direction d : order) {
            BlockPos p = seat.relative(d);
            BlockPos below = p.below();
            double x = p.getX() + 0.5;
            double z = p.getZ() + 0.5;
            if (level().getBlockState(below).isFaceSturdy(level(), below, Direction.UP)
                    && level().noCollision(this, getDimensions(getPose()).makeBoundingBox(x, p.getY(), z))) {
                moveTo(x, p.getY(), z, getYRot(), 0.0F);
                return;
            }
        }
        BlockPos p = seat.relative(facing.getOpposite());
        moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, getYRot(), 0.0F);
    }

    private void teleportNear(Player player) {
        for (int i = 0; i < 10; i++) {
            double x = player.getX() + (random.nextDouble() - 0.5) * 3.0;
            double z = player.getZ() + (random.nextDouble() - 0.5) * 3.0;
            if (level().noCollision(this, getDimensions(getPose()).makeBoundingBox(x, player.getY(), z))) {
                moveTo(x, player.getY(), z, getYRot(), 0.0F);
                getNavigation().stop();
                return;
            }
        }
        moveTo(player.getX(), player.getY(), player.getZ(), getYRot(), 0.0F);
        getNavigation().stop();
    }

    // ------------------------------------------------------------------ entity plumbing

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(TABLE_NUMBER, 0);
        entityData.define(LOST, false);
        entityData.define(UPSET, false);
        entityData.define(STATE, CustomerState.ARRIVING.ordinal());
    }

    public void setTableNumber(int number) {
        entityData.set(TABLE_NUMBER, number);
        updateName();
    }

    private void setLost(boolean lost) {
        entityData.set(LOST, lost);
    }

    private void setState(CustomerState state) {
        entityData.set(STATE, state.ordinal());
    }

    private void updateName() {
        if (vip) {
            setCustomName(Component.literal(tableNumber() <= 0 ? "VIP · Waiting for a table"
                    : "VIP · Table " + tableNumber()).withStyle(isUpset() ? ChatFormatting.RED : ChatFormatting.GOLD,
                    ChatFormatting.BOLD));
            return;
        }
        if (tableNumber() <= 0) {
            setCustomName(Component.literal("Waiting for a table").withStyle(ChatFormatting.AQUA));
            return;
        }
        setCustomName(Component.literal("Table " + tableNumber())
                .withStyle(isUpset() ? ChatFormatting.RED : ChatFormatting.GOLD));
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean canBeLeashed(Player player) {
        return false;
    }

    @Override
    public boolean wantsToPickUp(net.minecraft.world.item.ItemStack stack) {
        return false;
    }

    @Override
    public boolean canPickUpLoot() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return state() != CustomerState.SEATED && super.isPushable();
    }

    @Override
    public void push(double x, double y, double z) {
        super.push(x * 0.3, y, z * 0.3);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        return InteractionResult.PASS;
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkManager.createAddEntityPacket(this);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("TableNumber", tableNumber());
        tag.putUUID("GroupId", groupId);
        tag.putBoolean("Lost", isLost());
        tag.putBoolean("Upset", isUpset());
        tag.putString("CustomerState", state().name());
        if (seatPos != null) {
            tag.putLong("SeatPos", seatPos.asLong());
        }
        if (assignedSeat != null) {
            tag.putLong("AssignedSeat", assignedSeat.asLong());
        }
        if (homePos != null) {
            tag.putLong("HomePos", homePos.asLong());
        }
        if (errandType != null && errandTarget != null) {
            tag.putString("ErrandType", errandType.name());
            tag.putLong("ErrandTarget", errandTarget.asLong());
            tag.putBoolean("ErrandArrived", errandArrived);
            tag.putInt("ErrandWait", errandWait);
        }
        if (escortId != null) {
            tag.putUUID("Escort", escortId);
        }
        if (queueSpot != null) {
            tag.putLong("QueueSpot", queueSpot.asLong());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(TABLE_NUMBER, tag.getInt("TableNumber"));
        if (tag.hasUUID("GroupId")) {
            groupId = tag.getUUID("GroupId");
        }
        entityData.set(LOST, tag.getBoolean("Lost"));
        entityData.set(UPSET, tag.getBoolean("Upset"));
        try {
            setState(CustomerState.valueOf(tag.getString("CustomerState")));
        } catch (IllegalArgumentException e) {
            setState(CustomerState.ARRIVING);
        }
        seatPos = tag.contains("SeatPos") ? BlockPos.of(tag.getLong("SeatPos")) : null;
        assignedSeat = tag.contains("AssignedSeat") ? BlockPos.of(tag.getLong("AssignedSeat")) : null;
        homePos = tag.contains("HomePos") ? BlockPos.of(tag.getLong("HomePos")) : null;
        if (tag.contains("ErrandType")) {
            try {
                errandType = ErrandType.valueOf(tag.getString("ErrandType"));
                errandTarget = BlockPos.of(tag.getLong("ErrandTarget"));
                errandArrived = tag.getBoolean("ErrandArrived");
                errandWait = tag.getInt("ErrandWait");
            } catch (IllegalArgumentException e) {
                errandType = null;
                errandTarget = null;
            }
        }
        escortId = tag.hasUUID("Escort") ? tag.getUUID("Escort") : null;
        queueSpot = tag.contains("QueueSpot") ? BlockPos.of(tag.getLong("QueueSpot")) : null;
        updateName();
    }
}
