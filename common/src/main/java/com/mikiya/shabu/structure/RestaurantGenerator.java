package com.mikiya.shabu.structure;

import com.mikiya.shabu.block.RedSeatBlock;
import com.mikiya.shabu.block.entity.TableBlockEntity;
import com.mikiya.shabu.registry.ModBlocks;
import com.mikiya.shabu.structure.RestaurantBlueprint.Piece;
import com.mikiya.shabu.structure.RestaurantBlueprint.TablePlan;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Builds the restaurant described by {@link RestaurantBlueprint} into the world. */
public final class RestaurantGenerator {
    public static final int MIN_TABLES = 25;
    public static final int MAX_TABLES = 45;
    private static final Logger LOGGER = LoggerFactory.getLogger("mikiya/generator");

    private RestaurantGenerator() {
    }

    public static int clampTables(int tables) {
        return Mth.clamp(tables, MIN_TABLES, MAX_TABLES);
    }

    /** Maps local blueprint coordinates to world positions. */
    private record Frame(BlockPos origin, Direction fwd, Direction right, int cx) {
        BlockPos at(int x, int y, int z) {
            return origin.relative(fwd, z + 1).relative(right, x - cx).above(y);
        }

        AABB box(int[] b) {
            BlockPos a = at(b[0], b[1], b[2]);
            BlockPos c = at(b[3], b[4], b[5]);
            return new AABB(Math.min(a.getX(), c.getX()), Math.min(a.getY(), c.getY()), Math.min(a.getZ(), c.getZ()),
                    Math.max(a.getX(), c.getX()) + 1, Math.max(a.getY(), c.getY()) + 1, Math.max(a.getZ(), c.getZ()) + 1);
        }
    }

    /** True when the build volume fits inside the world height. */
    public static boolean fitsHeight(ServerLevel level, BlockPos origin) {
        return origin.getY() + RestaurantBlueprint.MIN_Y >= level.getMinBuildHeight()
                && origin.getY() + RestaurantBlueprint.MAX_Y + 2 < level.getMaxBuildHeight();
    }

    /**
     * Generates a restaurant. {@code origin} is the centre of the front wall at the first air layer (the floor is one
     * block below), the building extends from there in {@code facing}.
     */
    public static RestaurantLayout generate(ServerLevel level, BlockPos origin, Direction facing, int tables) {
        int count = clampTables(tables);
        RestaurantBlueprint bp = RestaurantBlueprint.create(count, level.random.nextLong());
        List<String> problems = bp.verifyReachability();
        if (!problems.isEmpty()) {
            LOGGER.warn("Restaurant blueprint has reachability problems: {}", problems);
        }
        Frame f = new Frame(origin, facing, facing.getClockWise(), bp.cx);

        // 1. clear + place everything
        for (int x = -1; x <= bp.w; x++) {
            for (int z = -1; z <= bp.zmax + 1; z++) {
                for (int y = RestaurantBlueprint.MIN_Y - 3; y <= RestaurantBlueprint.MAX_Y + 1; y++) {
                    BlockPos pos = f.at(x, y, z);
                    if (y < RestaurantBlueprint.MIN_Y) {
                        BlockState existing = level.getBlockState(pos);
                        if (existing.isAir() || existing.canBeReplaced() || !existing.getFluidState().isEmpty()) {
                            level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
                        }
                        continue;
                    }
                    BlockState state = y > RestaurantBlueprint.MAX_Y ? Blocks.AIR.defaultBlockState()
                            : stateFor(bp.get(x, y, z), f);
                    level.setBlock(pos, state, 2);
                }
            }
        }

        // 2. layout record
        RestaurantLayout layout = new RestaurantLayout(origin, facing);
        layout.setBounds(f.box(new int[]{-1, RestaurantBlueprint.MIN_Y, -1, bp.w, RestaurantBlueprint.MAX_Y, bp.zmax + 1}));
        layout.setEntrance(f.at(bp.entrance[0], bp.entrance[1], bp.entrance[2]));
        layout.setKitchen(f.box(bp.kitchenBox));
        layout.setBreakRoom(f.box(bp.breakBox));
        layout.setDiningArea(f.box(bp.diningBox));
        layout.setTimeClock(f.at(bp.clock[0], bp.clock[1], bp.clock[2]));
        for (int[] r : bp.restrooms) {
            layout.restrooms().add(f.at(r[0], r[1], r[2]));
        }
        for (int[] b : bp.veggieBars) {
            layout.veggieBars().add(f.at(b[0], b[1], b[2]));
        }
        for (int[] b : bp.drinkBars) {
            layout.drinkBars().add(f.at(b[0], b[1], b[2]));
        }
        layout.setHostStand(bp.hostStand == null ? null : f.at(bp.hostStand[0], bp.hostStand[1], bp.hostStand[2]));
        addAll(layout.queueSlots(), f, bp.queueSlots);
        addAll(layout.posTerminals(), f, bp.posTerminals);
        addAll(layout.passCounters(), f, bp.passCounters);
        addAll(layout.serviceCounters(), f, bp.serviceCounters);
        addAll(layout.dishReturns(), f, bp.dishReturns);
        addAll(layout.trayRacks(), f, bp.trayRacks);
        addAll(layout.sideStations(), f, bp.sideStations);
        for (TablePlan plan : bp.tablePlans) {
            TableInfo info = new TableInfo(plan.number);
            for (int[] c : plan.tableCells) {
                BlockPos p = f.at(c[0], c[1], c[2]);
                info.tablePositions().add(p);
                BlockEntity be = level.getBlockEntity(p);
                if (be instanceof TableBlockEntity tbe) {
                    tbe.setNumber(plan.number);
                }
            }
            info.setPotPos(f.at(plan.pot[0], plan.pot[1], plan.pot[2]));
            for (int[] s : plan.seats) {
                info.seatPositions().add(f.at(s[0], 0, s[1]));
                info.seatFacings().add(s[2] > 0 ? facing : facing.getOpposite());
            }
            info.setActiveSeats(info.seatPositions().size());
            Display.TextDisplay label = RestaurantLabels.spawn(level, info);
            if (label != null) {
                info.setLabelEntity(label.getUUID());
            }
            layout.tables().add(info);
        }
        LOGGER.info("Generated restaurant with {} tables ({}x{}x{}) at {}", count, bp.exteriorWidth(),
                bp.exteriorDepth(), bp.exteriorHeight(), origin);
        return layout;
    }

    private static void addAll(List<BlockPos> out, Frame f, List<int[]> cells) {
        for (int[] c : cells) {
            out.add(f.at(c[0], c[1], c[2]));
        }
    }

    /** Removes the whole restaurant volume and its label entities. */
    public static void demolish(ServerLevel level, RestaurantLayout layout) {
        AABB bounds = layout.bounds();
        if (bounds != null) {
            for (Entity e : level.getEntitiesOfClass(Display.TextDisplay.class, bounds.inflate(1),
                    d -> d.getTags().contains(RestaurantLabels.TAG))) {
                e.discard();
            }
            BlockState air = Blocks.AIR.defaultBlockState();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int x = (int) bounds.minX; x < (int) bounds.maxX; x++) {
                for (int z = (int) bounds.minZ; z < (int) bounds.maxZ; z++) {
                    for (int y = (int) bounds.minY; y < (int) bounds.maxY; y++) {
                        pos.set(x, y, z);
                        if (y == (int) bounds.minY) {
                            // the floor layer replaced the ground: leave stone, not a hole
                            level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
                        } else if (!level.getBlockState(pos).isAir()) {
                            level.setBlock(pos, air, 2);
                        }
                    }
                }
            }
        }
        for (TableInfo t : layout.tables()) {
            if (t.labelEntity() != null) {
                Entity e = level.getEntity(t.labelEntity());
                if (e != null) {
                    e.discard();
                }
            }
        }
    }

    private static BlockState stateFor(Piece piece, Frame f) {
        if (piece == null) {
            return Blocks.AIR.defaultBlockState();
        }
        return switch (piece) {
            case WALL -> ModBlocks.SHABU_WALL.get().defaultBlockState();
            case CHERRY -> ModBlocks.CHERRY_ACCENT.get().defaultBlockState();
            case GOLD -> ModBlocks.GOLD_TRIM.get().defaultBlockState();
            case TILE -> ModBlocks.WHITE_TILE.get().defaultBlockState();
            case LEAVES -> Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
            case LANTERN -> Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
            case TABLE -> ModBlocks.SHABU_TABLE.get().defaultBlockState();
            case POT -> ModBlocks.IRON_HOT_POT.get().defaultBlockState();
            case SEAT_FWD -> seat(f.fwd());
            case SEAT_BACK -> seat(f.fwd().getOpposite());
            case VEGGIE_BAR -> ModBlocks.VEGGIE_BAR.get().defaultBlockState();
            case DRINK_BAR -> ModBlocks.DRINK_BAR.get().defaultBlockState();
            case RESTROOM_MARKER -> ModBlocks.RESTROOM_MARKER.get().defaultBlockState();
            case ENTRANCE_MARKER -> ModBlocks.ENTRANCE_MARKER.get().defaultBlockState();
            case BREAK_MARKER -> ModBlocks.BREAK_ROOM_MARKER.get().defaultBlockState();
            case CLOCK -> ModBlocks.TIME_CLOCK.get().defaultBlockState();
            case STATION_SOUP -> ModBlocks.FOOD_STATION_SOUP.get().defaultBlockState();
            case STATION_UTENSILS -> ModBlocks.FOOD_STATION_UTENSILS.get().defaultBlockState();
            case STATION_VEGGIE_CRATE -> ModBlocks.FOOD_STATION_VEGGIE_CRATE.get().defaultBlockState();
            case STATION_DRINK_CRATE -> ModBlocks.FOOD_STATION_DRINK_CRATE.get().defaultBlockState();
            case HOST_STAND -> ModBlocks.HOST_STAND.get().defaultBlockState();
            case POS_TERMINAL -> ModBlocks.POS_TERMINAL.get().defaultBlockState();
            case PASS_COUNTER -> ModBlocks.PASS_COUNTER.get().defaultBlockState();
            case SERVICE_COUNTER -> ModBlocks.SERVICE_COUNTER.get().defaultBlockState();
            case DISH_RETURN -> ModBlocks.DISH_RETURN.get().defaultBlockState();
            case TRAY_RACK -> ModBlocks.TRAY_RACK.get().defaultBlockState();
        };
    }

    private static BlockState seat(Direction facing) {
        Block seat = ModBlocks.RED_SEAT.get();
        return seat.defaultBlockState().setValue(RedSeatBlock.FACING, facing);
    }
}
