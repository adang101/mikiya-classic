package com.mikiya.shabu.client.hud;

import com.mikiya.shabu.game.TicketView;
import com.mikiya.shabu.item.ServiceItems;
import com.mikiya.shabu.net.TableMapData;
import com.mikiya.shabu.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Computes the context hint ("what do I do with what I hold, and where") from the held item and the table map. */
public final class HintLine {
    /** @param target where to go (may be null), @param urgent whether the related ticket is nearly out of time */
    public record Hint(String text, int color, @Nullable BlockPos target, boolean urgent) {
    }

    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

    private HintLine() {
    }

    @Nullable
    public static Hint compute(Player player, HudState st) {
        TableMapData map = st.map;
        ItemStack held = player.getMainHandItem();
        if (!held.isEmpty()) {
            Hint h = forHeld(player, held, st, map);
            if (h != null) {
                return h;
            }
        }
        return forUrgent(player, st, map);
    }

    @Nullable
    private static Hint forHeld(Player p, ItemStack held, HudState st, @Nullable TableMapData map) {
        String name = held.getHoverName().getString();
        if (ServiceItems.isPlatedDish(held)) {
            int table = ServiceItems.table(held);
            return table > 0 ? tableHint(name + " — deliver to Table " + table, table, st, map, 0xFFFFE08A)
                    : new Hint(name, 0xFFFFE08A, null, false);
        }
        if (ServiceItems.isOrderSlip(held)) {
            return new Hint(name + " — ring in at a POS", 0xFFFFB86B, nearest(p, map, TableMapData.Kind.POS), false);
        }
        if (ServiceItems.isDirtyStack(held)) {
            return new Hint(name + " — drop at the Dish Return", 0xFFB8C0CC,
                    nearest(p, map, TableMapData.Kind.DISH_RETURN), false);
        }
        if (held.is(ModItems.SERVING_TRAY.get())) {
            return new Hint("Serving tray — carry 4 dishes, load up at the Pass", 0xFFB8E0FF,
                    nearest(p, map, TableMapData.Kind.PASS), false);
        }
        if (held.is(ModItems.VEGGIE_CRATE.get())) {
            return new Hint("Veggie crate — restock a Veggie Bar", 0xFF9BE58B,
                    nearest(p, map, TableMapData.Kind.VEGGIE_BAR), false);
        }
        if (held.is(ModItems.DRINK_CRATE.get())) {
            return new Hint("Drink crate — restock a Drink Bar", 0xFF8CD8FF,
                    nearest(p, map, TableMapData.Kind.DRINK_BAR), false);
        }
        // a requested food item: find the most urgent ticket asking for it
        var key = BuiltInRegistries.ITEM.getKey(held.getItem());
        HudState.Entry best = null;
        for (HudState.Entry e : st.tickets) {
            if (e.view.kind == TicketView.TicketKind.FOOD && key.equals(e.view.itemId) && e.view.tableNumber > 0
                    && (best == null || e.remaining(st.clientTicks) < best.remaining(st.clientTicks))) {
                best = e;
            }
        }
        if (best != null) {
            return tableHint(name + " — deliver to Table " + best.view.tableNumber, best.view.tableNumber, st, map,
                    0xFFFFE08A);
        }
        return null;
    }

    /** Nothing useful in hand: point at the most urgent ticket. */
    @Nullable
    private static Hint forUrgent(Player p, HudState st, @Nullable TableMapData map) {
        var list = st.sorted();
        if (list.isEmpty()) {
            return null;
        }
        HudState.Entry e = list.get(0);
        TicketView t = e.view;
        boolean urgent = e.fraction(st.clientTicks) < 0.25f;
        String tbl = t.tableNumber > 0 ? "Table " + t.tableNumber : "the queue";
        return switch (t.kind) {
            case SEAT_GROUP -> new Hint("Seat the waiting party at the Host Stand", 0xFF8CB8FF,
                    nearest(p, map, TableMapData.Kind.HOST), urgent);
            case TAKE_ORDER -> tableHint("Take the order at " + tbl, t.tableNumber, st, map, 0xFFC8A8FF);
            case RING_IN -> new Hint("Ring the order in at a POS", 0xFFFFB86B,
                    nearest(p, map, TableMapData.Kind.POS), urgent);
            case FOOD -> new Hint("Grab " + tbl + "'s dish at the Pass", 0xFF9BE58B,
                    nearest(p, map, TableMapData.Kind.PASS), urgent);
            case CLEAN_TABLE -> tableHint("Bus " + tbl + " — bring the plates to the Dish Return", t.tableNumber,
                    st, map, 0xFFB8C0CC);
            case CHECK -> tableHint(tbl + " wants the check", t.tableNumber, st, map, 0xFFFFD34D);
            case REFILL -> tableHint(tbl + " needs a refill from the side station", t.tableNumber, st, map, 0xFF8CD8FF);
            case EVENT -> null;
        };
    }

    private static Hint tableHint(String text, int table, HudState st, @Nullable TableMapData map, int color) {
        BlockPos pos = map == null ? null : map.tables.get(table);
        boolean urgent = false;
        for (HudState.Entry e : st.tickets) {
            if (e.view.tableNumber == table && e.fraction(st.clientTicks) < 0.25f && e.remaining(st.clientTicks) > 0) {
                urgent = true;
            }
        }
        return new Hint(text, urgent ? 0xFFFF7070 : color, pos, urgent);
    }

    @Nullable
    private static BlockPos nearest(Player p, @Nullable TableMapData map, TableMapData.Kind kind) {
        return map == null ? null : map.nearest(kind, p.getX(), p.getY(), p.getZ());
    }

    /** Relative angle in degrees (-180..180) of the target compared to where the player looks; 0 = straight ahead. */
    public static float relativeYaw(Player p, BlockPos target) {
        double dx = target.getX() + 0.5 - p.getX();
        double dz = target.getZ() + 0.5 - p.getZ();
        // Minecraft yaw: 0 = +Z (south), 90 = -X (west)
        double bearing = Math.toDegrees(Math.atan2(-dx, dz));
        return Mth.wrapDegrees((float) (bearing - p.getYRot()));
    }

    public static double distance(Player p, BlockPos target) {
        double dx = target.getX() + 0.5 - p.getX();
        double dz = target.getZ() + 0.5 - p.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** One of eight arrow glyphs for a relative yaw (0 = ahead = up). */
    public static String arrow(float relYaw) {
        int idx = Math.floorMod(Math.round(relYaw / 45f), 8);
        return ARROWS[idx];
    }
}
