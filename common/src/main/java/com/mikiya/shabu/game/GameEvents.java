package com.mikiya.shabu.game;

import com.mikiya.shabu.block.HostStandBlock;
import com.mikiya.shabu.block.IronHotPotBlock;
import com.mikiya.shabu.block.ShabuTableBlock;
import com.mikiya.shabu.entity.CustomerVillager;
import com.mikiya.shabu.entity.ErrandType;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.BlockEvent;
import dev.architectury.event.events.common.InteractionEvent;
import dev.architectury.event.events.common.LifecycleEvent;
import dev.architectury.event.events.common.TickEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Registers the game loop tick, player interaction events and the customer hook listener. */
public final class GameEvents {
    private GameEvents() {
    }

    public static void init() {
        CustomerHooks.set(new HookListener());
        CarryRules.init();
        TickEvent.SERVER_POST.register(server -> GameManager.get(server).tick());
        LifecycleEvent.SERVER_STARTED.register(server -> GameManager.get(server).onServerStarted());
        LifecycleEvent.SERVER_STOPPING.register(server -> GameManager.get(server).onServerStopping());

        InteractionEvent.LEFT_CLICK_BLOCK.register((player, hand, pos, direction) -> {
            // Architectury fires this on both logical sides; only the server-side player acts.
            if (player instanceof ServerPlayer sp && !sp.level().isClientSide && !sp.isSpectator()
                    && hand == InteractionHand.MAIN_HAND) {
                GameSession s = running(sp.level());
                if (s != null && isTableBlock(sp.level(), pos) && ClickCooldown.tryAcquire(sp, "table_left", 12)) {
                    s.handleTableInteract(sp, pos, sp.getItemInHand(hand), true);
                } else if (s != null && sp.level().getBlockState(pos).getBlock() instanceof HostStandBlock) {
                    ServiceActions.onHostStandHit(sp);
                }
            }
            return EventResult.pass();
        });

        BlockEvent.BREAK.register((level, pos, state, player, xp) -> {
            // BREAK is cancelable: never cancel it here, and let the session verify the break actually happened.
            if (player != null && !level.isClientSide()) {
                GameSession s = running(level);
                if (s != null) {
                    if (!s.allowBreak(player, pos, state)) {
                        return EventResult.interruptFalse(); // hands full: the dishes stay on the table
                    }
                    s.onBlockBreak(player, pos, state);
                }
            }
            return EventResult.pass();
        });
    }

    private static boolean isTableBlock(Level level, BlockPos pos) {
        var block = level.getBlockState(pos).getBlock();
        return block instanceof ShabuTableBlock || block instanceof IronHotPotBlock;
    }

    /** Plated dishes and food items (self-serve ones are delivered as is; kitchen-made ones get a hint). */
    private static boolean isDeliverable(net.minecraft.world.item.ItemStack stack) {
        return com.mikiya.shabu.item.ServiceItems.isPlatedDish(stack) || FoodMenu.isFood(stack.getItem());
    }

    @Nullable
    private static GameSession running(Level level) {
        if (level.isClientSide || level.getServer() == null) {
            return null;
        }
        return GameManager.get(level.getServer()).runningSession();
    }

    /** Called from the table / pot block {@code use()}. */
    public static InteractionResult onTableUse(Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (level.isClientSide) {
            // swallow the click client-side while holding food so the item is not eaten/used locally
            return isDeliverable(player.getItemInHand(hand)) ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
        GameSession s = running(level);
        if (s == null || !(player instanceof ServerPlayer sp)) {
            return InteractionResult.PASS;
        }
        var held = sp.getItemInHand(hand);
        if (hand == InteractionHand.MAIN_HAND && !isDeliverable(held) && isDeliverable(sp.getOffhandItem())) {
            return InteractionResult.PASS; // let the offhand food be delivered instead (never both hands)
        }
        return s.handleTableInteract(sp, pos, held, false) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    /** Dispatches customer entity callbacks to the running session. */
    private static final class HookListener implements CustomerHooks.Listener {
        @Nullable
        private static GameSession session(CustomerVillager v) {
            if (v.level().getServer() == null) {
                return null;
            }
            return GameManager.get(v.level().getServer()).session();
        }

        @Override
        public void onSeated(CustomerVillager v, BlockPos seat, @Nullable ServerPlayer usher) {
            GameSession s = session(v);
            if (s != null && !s.isFinished()) {
                s.onSeated(v, usher);
            }
        }

        @Override
        public void onUpsetHit(CustomerVillager v, ServerPlayer player) {
            GameSession s = session(v);
            if (s != null && !s.isFinished()) {
                s.onUpsetHit(v, player);
            }
        }

        @Override
        public void onErrandArrived(CustomerVillager v, ErrandType type, BlockPos target) {
            GameSession s = session(v);
            if (s != null && !s.isFinished()) {
                s.onErrandArrived(v, type, target);
            }
        }

        @Override
        public void onMessCreated(ServerLevel level, BlockPos pos, boolean obstacle, CustomerVillager by) {
            GameSession s = session(by);
            if (s != null && !s.isFinished()) {
                s.onMessCreated(pos);
            }
        }

        @Override
        public void onLeft(CustomerVillager v) {
            GameSession s = session(v);
            if (s != null) {
                s.onLeft(v);
            }
        }

        @Override
        public double messChanceMultiplier(CustomerVillager v) {
            GameSession s = session(v);
            return s != null && !s.isFinished() ? s.events().messMultiplier() : 1.0;
        }

        @Override
        public boolean isSeatFree(ServerLevel level, BlockPos seat) {
            GameSession s = level.getServer() == null ? null : GameManager.get(level.getServer()).session();
            return s == null || s.isFinished() || s.isSeatFree(seat);
        }
    }
}
