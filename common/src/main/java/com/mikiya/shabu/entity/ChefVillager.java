package com.mikiya.shabu.entity;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Non-interactive NPC kitchen chef: wanders inside its work area and emits smoke while "cooking". */
public class ChefVillager extends PathfinderMob {
    private static final EntityDataAccessor<Boolean> COOKING =
            SynchedEntityData.defineId(ChefVillager.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Boolean> INSPECTOR =
            SynchedEntityData.defineId(ChefVillager.class, EntityDataSerializers.BOOLEAN);

    @Nullable
    private AABB workArea;

    public ChefVillager(EntityType<? extends ChefVillager> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.2)
                .add(Attributes.FOLLOW_RANGE, 16.0);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(COOKING, false);
        entityData.define(INSPECTOR, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new ChefWanderGoal());
    }

    public void setWorkArea(@Nullable AABB area) {
        this.workArea = area;
    }

    @Nullable
    public AABB getWorkArea() {
        return workArea;
    }

    public void setCooking(boolean cooking) {
        entityData.set(COOKING, cooking);
    }

    /** The health inspector event reuses this entity: no chef overlay, "Inspector" name tag, wanders the dining hall. */
    public void setInspector(boolean inspector) {
        entityData.set(INSPECTOR, inspector);
    }

    public boolean isInspector() {
        return entityData.get(INSPECTOR);
    }

    public boolean isCooking() {
        return entityData.get(COOKING);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide && isCooking() && random.nextInt(4) == 0) {
            level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX() + (random.nextDouble() - 0.5) * 0.6,
                    getY() + 1.6, getZ() + (random.nextDouble() - 0.5) * 0.6, 0, 0.04, 0);
        }
    }

    @Override
    public void customServerAiStep() {
        super.customServerAiStep();
        // keep inside the work area even if pushed
        if (workArea != null && tickCount % 40 == 0 && !workArea.inflate(1.5).contains(position())) {
            Vec3 c = workArea.getCenter();
            teleportTo(c.x, workArea.minY, c.z);
        }
    }

    // non-interactive, invulnerable, never despawns
    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurt(source, amount);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canBeLeashed(Player player) {
        return false;
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        return InteractionResult.PASS;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Cooking", isCooking());
        tag.putBoolean("Inspector", isInspector());
        if (workArea != null) {
            tag.putDouble("WaMinX", workArea.minX);
            tag.putDouble("WaMinY", workArea.minY);
            tag.putDouble("WaMinZ", workArea.minZ);
            tag.putDouble("WaMaxX", workArea.maxX);
            tag.putDouble("WaMaxY", workArea.maxY);
            tag.putDouble("WaMaxZ", workArea.maxZ);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setCooking(tag.getBoolean("Cooking"));
        setInspector(tag.getBoolean("Inspector"));
        if (tag.contains("WaMinX")) {
            workArea = new AABB(tag.getDouble("WaMinX"), tag.getDouble("WaMinY"), tag.getDouble("WaMinZ"),
                    tag.getDouble("WaMaxX"), tag.getDouble("WaMaxY"), tag.getDouble("WaMaxZ"));
        }
    }

    /** Idle shuffle: occasionally walks to a random spot inside the work area. */
    private final class ChefWanderGoal extends Goal {
        private int cooldown;

        ChefWanderGoal() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (workArea == null || !(level() instanceof ServerLevel)) {
                return false;
            }
            if (cooldown > 0) {
                cooldown--;
                return false;
            }
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return !getNavigation().isDone();
        }

        @Override
        public void start() {
            AABB a = workArea;
            if (a == null) {
                return;
            }
            double x = a.minX + random.nextDouble() * (a.maxX - a.minX);
            double z = a.minZ + random.nextDouble() * (a.maxZ - a.minZ);
            BlockPos p = BlockPos.containing(x, a.minY, z);
            getNavigation().moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0.8);
            cooldown = isInspector() ? 10 + random.nextInt(30) : 40 + random.nextInt(100);
        }

        @Override
        public void stop() {
            getNavigation().stop();
        }
    }
}
