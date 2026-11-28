package com.mikiya.shabu.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.damagesource.DamageSource;

/** AI restaurant customer, rendered with the vanilla villager model. */
public class CustomerVillager extends PathfinderMob {
    public enum State {
        ARRIVING, WALKING_TO_TABLE, LOST_WANDERING, ESCORTED, SEATED, ON_ERRAND, RETURNING, LEAVING
    }

    private static final EntityDataAccessor<Integer> TABLE_NUMBER =
            SynchedEntityData.defineId(CustomerVillager.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> LOST =
            SynchedEntityData.defineId(CustomerVillager.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> UPSET =
            SynchedEntityData.defineId(CustomerVillager.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> STATE =
            SynchedEntityData.defineId(CustomerVillager.class, EntityDataSerializers.INT);

    public CustomerVillager(EntityType<? extends CustomerVillager> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setCustomNameVisible(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.5)
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(9, new LookAtPlayerGoal(this, Player.class, 6.0F));
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(TABLE_NUMBER, 0);
        entityData.define(LOST, false);
        entityData.define(UPSET, false);
        entityData.define(STATE, State.ARRIVING.ordinal());
    }

    public int getTableNumber() {
        return entityData.get(TABLE_NUMBER);
    }

    public void setTableNumber(int number) {
        entityData.set(TABLE_NUMBER, number);
        setCustomName(Component.literal("Table " + number));
    }

    public boolean isLost() {
        return entityData.get(LOST);
    }

    public void setLost(boolean lost) {
        entityData.set(LOST, lost);
    }

    public boolean isUpset() {
        return entityData.get(UPSET);
    }

    public void setUpset(boolean upset) {
        entityData.set(UPSET, upset);
    }

    public State getState() {
        State[] values = State.values();
        return values[Math.min(Math.max(entityData.get(STATE), 0), values.length - 1)];
    }

    public void setState(State state) {
        entityData.set(STATE, state.ordinal());
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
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
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        return InteractionResult.PASS;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("TableNumber", getTableNumber());
        tag.putBoolean("Lost", isLost());
        tag.putBoolean("Upset", isUpset());
        tag.putInt("CustomerState", entityData.get(STATE));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(TABLE_NUMBER, tag.getInt("TableNumber"));
        entityData.set(LOST, tag.getBoolean("Lost"));
        entityData.set(UPSET, tag.getBoolean("Upset"));
        entityData.set(STATE, tag.getInt("CustomerState"));
    }
}
