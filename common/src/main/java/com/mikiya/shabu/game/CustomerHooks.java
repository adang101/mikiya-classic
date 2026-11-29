package com.mikiya.shabu.game;

import com.mikiya.shabu.entity.CustomerVillager;
import com.mikiya.shabu.entity.ErrandType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** Callbacks fired by customer entities; the game logic registers one {@link Listener}. */
public final class CustomerHooks {
    public interface Listener {
        default void onSeated(CustomerVillager v, BlockPos seat, @Nullable ServerPlayer usher) {
        }

        default void onUpsetHit(CustomerVillager v, ServerPlayer player) {
        }

        default void onEscortStarted(CustomerVillager v, ServerPlayer player) {
        }

        default void onWrongSeat(CustomerVillager v, ServerPlayer player, BlockPos seat) {
        }

        default void onErrandArrived(CustomerVillager v, ErrandType type, BlockPos target) {
        }

        default void onMessCreated(ServerLevel level, BlockPos pos, boolean obstacle, CustomerVillager by) {
        }

        default void onLeft(CustomerVillager v) {
        }

        /** Multiplier on the chance that an errand walk drops a mess (spill storm event). */
        default double messChanceMultiplier(CustomerVillager v) {
            return 1.0;
        }

        default boolean isSeatFree(ServerLevel level, BlockPos seat) {
            return true;
        }
    }

    private static Listener listener = new Listener() {
    };

    private CustomerHooks() {
    }

    public static void set(Listener l) {
        listener = l == null ? new Listener() {
        } : l;
    }

    public static Listener get() {
        return listener;
    }
}
