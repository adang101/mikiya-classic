package com.mikiya.shabu.entity;

import com.mikiya.shabu.block.SpillBlock;
import com.mikiya.shabu.registry.ModBlocks;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.InteractionEvent;
import dev.architectury.event.events.common.TickEvent;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;

/** Registers customer related events (seat clicks for ushering, spill slipperiness). */
public final class CustomerEvents {
    private CustomerEvents() {
    }

    public static void init() {
        InteractionEvent.LEFT_CLICK_BLOCK.register((player, hand, pos, direction) -> {
            if (player instanceof ServerPlayer sp && !sp.level().isClientSide
                    && hand == net.minecraft.world.InteractionHand.MAIN_HAND
                    && sp.level().getBlockState(pos).is(ModBlocks.RED_SEAT.get())
                    && com.mikiya.shabu.game.ClickCooldown.tryAcquire(sp, "seat_left", 8)) {
                tryUsher(sp, pos);
            }
            return EventResult.pass();
        });
        // Local (client) player controls its own movement; server-side players are driven by packets.
        TickEvent.PLAYER_POST.register(player -> {
            if (player.level().isClientSide && player.isControlledByLocalInstance()) {
                SpillBlock.applySlide(player);
            }
        });
    }

    /** Escorted customers of {@code player} within range. */
    public static List<CustomerVillager> escortedBy(ServerPlayer player) {
        List<CustomerVillager> result = new ArrayList<>();
        if (!(player.level() instanceof ServerLevel level)) {
            return result;
        }
        AABB box = player.getBoundingBox().inflate(CustomerTuning.USHER_SEARCH_RADIUS);
        for (CustomerVillager v : level.getEntitiesOfClass(CustomerVillager.class, box)) {
            if (v.state() == CustomerState.ESCORTED && player.getUUID().equals(v.escortingPlayer())) {
                result.add(v);
            }
        }
        return result;
    }

    /**
     * Player attacked or right-clicked a red seat. Seats the matching escorted customer or reports a wrong seat.
     *
     * @return true if the player had an escorted customer (the click was consumed)
     */
    public static boolean tryUsher(ServerPlayer player, BlockPos seat) {
        List<CustomerVillager> escorted = escortedBy(player);
        if (escorted.isEmpty()) {
            return false;
        }
        CustomerVillager nearest = escorted.get(0);
        for (CustomerVillager v : escorted) {
            if (v.distanceToSqr(player) < nearest.distanceToSqr(player)) {
                nearest = v;
            }
        }
        for (CustomerVillager v : escorted) {
            var table = CustomerVillager.tableOfSeat(
                    com.mikiya.shabu.game.GameManager.get(player.server).layout(), seat);
            if (table != null && table.number() == v.tableNumber() && v.isSeatFreeFor(seat)) {
                return v.usherTo(player, seat);
            }
        }
        return nearest.usherTo(player, seat);
    }
}
