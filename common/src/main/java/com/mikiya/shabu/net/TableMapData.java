package com.mikiya.shabu.net;

import com.mikiya.shabu.structure.RestaurantLayout;
import com.mikiya.shabu.structure.TableInfo;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * Static map of the restaurant for the client: table number to position (HUD hints / off-screen arrow), the
 * stations, and the restaurant bounds (ambience). Sent once per shift (and again to players who rejoin).
 */
public final class TableMapData {
    public enum Kind { HOST, POS, PASS, DISH_RETURN, TRAY_RACK, STATION, VEGGIE_BAR, DRINK_BAR, ENTRANCE }

    public record Point(Kind kind, BlockPos pos) {
    }

    /** minX, minY, minZ, maxX, maxY, maxZ; null when the layout has no bounds. */
    @Nullable
    public final double[] bounds;
    public final Map<Integer, BlockPos> tables;
    public final List<Point> points;

    public TableMapData(@Nullable double[] bounds, Map<Integer, BlockPos> tables, List<Point> points) {
        this.bounds = bounds;
        this.tables = tables;
        this.points = points;
    }

    public static TableMapData of(RestaurantLayout layout) {
        AABB b = layout.bounds();
        if (b == null) {
            b = layout.diningArea();
        }
        double[] bounds = b == null ? null : new double[] {b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ};
        Map<Integer, BlockPos> tables = new LinkedHashMap<>();
        for (TableInfo t : layout.tables()) {
            BlockPos p = t.potPos();
            if (p == null && !t.tablePositions().isEmpty()) {
                p = t.tablePositions().get(0);
            }
            if (p != null) {
                tables.put(t.number(), p);
            }
        }
        List<Point> pts = new ArrayList<>();
        add(pts, Kind.HOST, layout.hostStand());
        add(pts, Kind.ENTRANCE, layout.entrance());
        addAll(pts, Kind.POS, layout.posTerminals());
        addAll(pts, Kind.PASS, layout.passCounters());
        addAll(pts, Kind.DISH_RETURN, layout.dishReturns());
        addAll(pts, Kind.TRAY_RACK, layout.trayRacks());
        addAll(pts, Kind.STATION, layout.sideStations());
        addAll(pts, Kind.VEGGIE_BAR, layout.veggieBars());
        addAll(pts, Kind.DRINK_BAR, layout.drinkBars());
        return new TableMapData(bounds, tables, pts);
    }

    private static void add(List<Point> l, Kind k, @Nullable BlockPos p) {
        if (p != null) {
            l.add(new Point(k, p));
        }
    }

    private static void addAll(List<Point> l, Kind k, List<BlockPos> ps) {
        for (BlockPos p : ps) {
            l.add(new Point(k, p));
        }
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(bounds != null);
        if (bounds != null) {
            for (double d : bounds) {
                buf.writeDouble(d);
            }
        }
        buf.writeVarInt(tables.size());
        for (Map.Entry<Integer, BlockPos> e : tables.entrySet()) {
            buf.writeVarInt(e.getKey());
            buf.writeBlockPos(e.getValue());
        }
        buf.writeVarInt(points.size());
        for (Point p : points) {
            buf.writeEnum(p.kind());
            buf.writeBlockPos(p.pos());
        }
    }

    public static TableMapData read(FriendlyByteBuf buf) {
        double[] bounds = null;
        if (buf.readBoolean()) {
            bounds = new double[6];
            for (int i = 0; i < 6; i++) {
                bounds[i] = buf.readDouble();
            }
        }
        int n = Math.min(512, buf.readVarInt());
        Map<Integer, BlockPos> tables = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            tables.put(buf.readVarInt(), buf.readBlockPos());
        }
        int m = Math.min(1024, buf.readVarInt());
        List<Point> pts = new ArrayList<>();
        for (int i = 0; i < m; i++) {
            pts.add(new Point(buf.readEnum(Kind.class), buf.readBlockPos()));
        }
        return new TableMapData(bounds, tables, pts);
    }

    /** Nearest point of a kind to (x, y, z), or null. */
    @Nullable
    public BlockPos nearest(Kind kind, double x, double y, double z) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (Point p : points) {
            if (p.kind() != kind) {
                continue;
            }
            double d = p.pos().distToCenterSqr(x, y, z);
            if (d < bd) {
                bd = d;
                best = p.pos();
            }
        }
        return best;
    }

    /** Whether the position is inside the restaurant bounds grown by {@code margin} blocks. */
    public boolean inside(double x, double y, double z, double margin) {
        if (bounds == null) {
            return false;
        }
        return x >= bounds[0] - margin && x <= bounds[3] + margin && z >= bounds[2] - margin && z <= bounds[5] + margin
                && y >= bounds[1] - 4 && y <= bounds[4] + 8;
    }
}
