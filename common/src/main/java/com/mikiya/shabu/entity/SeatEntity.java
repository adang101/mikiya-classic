package com.mikiya.shabu.entity;

import dev.architectury.networking.NetworkManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** Tiny invisible entity that seated customers ride. Removes itself when empty. */
public class SeatEntity extends Entity {
    private int emptyTicks;

    public SeatEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) {
            if (getPassengers().isEmpty()) {
                if (++emptyTicks > 2) {
                    discard();
                }
            } else {
                emptyTicks = 0;
            }
        }
    }

    /** Passengers' feet are placed exactly at this entity's position. */
    @Override
    public double getPassengersRidingOffset() {
        return 0.0;
    }

    @Override
    public boolean isInvisible() {
        return true;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkManager.createAddEntityPacket(this);
    }
}
