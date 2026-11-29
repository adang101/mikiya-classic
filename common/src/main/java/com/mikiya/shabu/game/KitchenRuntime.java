package com.mikiya.shabu.game;

import com.mikiya.shabu.block.entity.CounterBlockEntity;
import com.mikiya.shabu.item.ServiceItems;
import com.mikiya.shabu.structure.RestaurantLayout;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * The NPC kitchen. Rung-in requests for kitchen-made food are queued here; up to
 * {@link GameTuning#KITCHEN_PARALLEL} dishes cook at once for {@code FoodMenu.cookTicks(item)} ticks each. Every dish
 * needs a clean plate from the plate pool; with none left the kitchen stalls ("NO CLEAN PLATES!"). Finished dishes
 * are put on a free pass counter as a {@code plated_dish} (and wait when all counters are full). Dirty plates that
 * players bring to the dish return are washed for {@link GameTuning#WASH_TICKS} and refill the pool.
 */
public final class KitchenRuntime {
    /** One dish to cook. */
    private static final class Job {
        final UUID groupId;
        final int table;
        final Item item;
        int ticksLeft;

        Job(UUID groupId, int table, Item item) {
            this.groupId = groupId;
            this.table = table;
            this.item = item;
            this.ticksLeft = Math.max(1, FoodMenu.cookTicks(item));
        }
    }

    private record Wash(long readyAt, int plates) {
    }

    private final GameSession session;
    private final RestaurantLayout layout;
    private final Deque<Job> queue = new ArrayDeque<>();
    private final List<Job> cooking = new ArrayList<>();
    private final List<Job> ready = new ArrayList<>();
    private final List<Wash> washing = new ArrayList<>();
    private final int totalPlatesAtStart;
    private int cleanPlates;
    private boolean stalled;
    private long lastStallMessage = Long.MIN_VALUE / 2;

    // statistics
    private int dishesCooked;
    private int dishesPlaced;
    private int plateStalls;
    private long stallTicks;
    private int platesWashed;

    public KitchenRuntime(GameSession session, RestaurantLayout layout, int tables) {
        this.session = session;
        this.layout = layout;
        this.totalPlatesAtStart = GameTuning.PLATES_PER_TABLE * tables;
        this.cleanPlates = totalPlatesAtStart;
    }

    // ------------------------------------------------------------------ queries

    public int cleanPlates() {
        return cleanPlates;
    }

    public int totalPlatesAtStart() {
        return totalPlatesAtStart;
    }

    /** Plates currently being washed. */
    public int platesInWash() {
        int n = 0;
        for (Wash w : washing) {
            n += w.plates;
        }
        return n;
    }

    /** True while the kitchen has work but no clean plate ("NO CLEAN PLATES!"). */
    public boolean isStalledForPlates() {
        return stalled;
    }

    /** Dishes waiting to be cooked + cooking + finished but waiting for a free pass counter. */
    public int pendingDishes() {
        return queue.size() + cooking.size() + ready.size();
    }

    /** True while a dish for the table waits in the cook queue, is cooking or waits for a free pass counter. */
    public boolean isCookingFor(int table) {
        for (Job j : queue) {
            if (j.table == table) {
                return true;
            }
        }
        for (List<Job> list : List.of(cooking, ready)) {
            for (Job j : list) {
                if (j.table == table) {
                    return true;
                }
            }
        }
        return false;
    }

    public int dishesCooked() {
        return dishesCooked;
    }

    public int dishesPlaced() {
        return dishesPlaced;
    }

    /** Number of times the kitchen ran out of plates while it had work. */
    public int plateStalls() {
        return plateStalls;
    }

    public long stallTicks() {
        return stallTicks;
    }

    public int platesWashed() {
        return platesWashed;
    }

    // ------------------------------------------------------------------ commands

    /** Adds one dish of {@code item} for the group's table to the cook queue. */
    public void enqueue(UUID groupId, int table, Item item) {
        queue.add(new Job(groupId, table, item));
    }

    /** Dirty plates were returned: they are clean again after the wash time. */
    public void wash(int plates, long now) {
        if (plates > 0) {
            washing.add(new Wash(now + GameTuning.WASH_TICKS, plates));
        }
    }

    /** One plate goes straight back to the clean pool (e.g. a dish nobody wants any more was thrown away). */
    public void refundPlate() {
        cleanPlates++;
    }

    /** Drops every queued/cooking/finished dish of a group that left (plates of unfinished dishes go back). */
    public void cancelGroup(UUID groupId) {
        queue.removeIf(j -> j.groupId.equals(groupId));
        for (List<Job> list : List.of(cooking, ready)) {
            Iterator<Job> it = list.iterator();
            while (it.hasNext()) {
                Job j = it.next();
                if (j.groupId.equals(groupId)) {
                    it.remove();
                    cleanPlates++;
                    session.addPlateUse(j.table, -1);
                }
            }
        }
    }

    /** Puts a finished dish on a free pass counter. @return false when every pass counter is occupied */
    public boolean placeOnPass(ItemStack stack) {
        ServerLevel level = session.level();
        for (BlockPos pos : layout.passCounters()) {
            if (!level.hasChunkAt(pos)) {
                continue;
            }
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof CounterBlockEntity counter && counter.isEmpty()) {
                counter.setItem(stack);
                level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 1.4F, 1.2F);
                return true;
            }
        }
        return false;
    }

    /** Clears every pass counter (game end). */
    public void clearPass() {
        ServerLevel level = session.level();
        for (BlockPos pos : layout.passCounters()) {
            if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof CounterBlockEntity c && !c.isEmpty()) {
                c.setItem(ItemStack.EMPTY);
            }
        }
    }

    // ------------------------------------------------------------------ tick

    public void tick(long now) {
        Iterator<Wash> w = washing.iterator();
        while (w.hasNext()) {
            Wash wash = w.next();
            if (now >= wash.readyAt) {
                cleanPlates += wash.plates;
                platesWashed += wash.plates;
                w.remove();
            }
        }
        for (Iterator<Job> it = cooking.iterator(); it.hasNext(); ) {
            Job j = it.next();
            if (--j.ticksLeft <= 0) {
                it.remove();
                ready.add(j);
                dishesCooked++;
            }
        }
        for (Iterator<Job> it = ready.iterator(); it.hasNext(); ) {
            Job j = it.next();
            if (placeOnPass(ServiceItems.platedDish(j.table, j.item))) {
                it.remove();
                dishesPlaced++;
                session.onDishReady(j.table, j.item);
            } else {
                break; // all pass counters are full: wait
            }
        }
        while (cooking.size() + ready.size() < GameTuning.KITCHEN_PARALLEL && !queue.isEmpty()) {
            if (cleanPlates <= 0) {
                break;
            }
            Job j = queue.poll();
            cleanPlates--;
            session.addPlateUse(j.table, 1);
            cooking.add(j);
        }
        boolean nowStalled = !queue.isEmpty() && cleanPlates <= 0
                && cooking.size() + ready.size() < GameTuning.KITCHEN_PARALLEL;
        if (nowStalled) {
            stallTicks++;
            if (!stalled) {
                plateStalls++;
            }
            if (now - lastStallMessage >= GameTuning.NO_PLATES_MESSAGE_INTERVAL) {
                lastStallMessage = now;
                session.broadcastActionbar(Component.literal("NO CLEAN PLATES! Bus the dirty tables!")
                        .withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
            }
        }
        stalled = nowStalled;
    }
}
