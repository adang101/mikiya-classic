package com.mikiya.shabu.structure;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Pure (Minecraft-free) description of a restaurant in local coordinates, so it can be unit/headless tested.
 *
 * <p>Local axes: x = lateral (to the right when looking from the entrance into the building), z = depth (0 at the
 * front interior row, growing towards the kitchen), y = height (0 = first air layer, -1 = floor layer).
 * Interior is x in [0,w), z in [0,zmax]; walls sit at x=-1, x=w, z=-1, z=zmax+1.
 */
public final class RestaurantBlueprint {
    public enum Piece {
        WALL, CHERRY, GOLD, TILE, LEAVES, LANTERN, TABLE, POT, SEAT_FWD, SEAT_BACK, VEGGIE_BAR, DRINK_BAR,
        RESTROOM_MARKER, ENTRANCE_MARKER, BREAK_MARKER, CLOCK,
        STATION_SOUP, STATION_UTENSILS, STATION_VEGGIE_CRATE, STATION_DRINK_CRATE,
        HOST_STAND, POS_TERMINAL, PASS_COUNTER, SERVICE_COUNTER, DISH_RETURN, TRAY_RACK;

        public boolean isStation() {
            return name().startsWith("STATION_");
        }

        /** True when the piece obstructs walking at ground level. */
        public boolean obstructs() {
            return this != RESTROOM_MARKER && this != ENTRANCE_MARKER && this != BREAK_MARKER && this != LANTERN;
        }
    }

    /** Plain coordinates of one table. */
    public static final class TablePlan {
        public final int number;
        public final int[][] tableCells = new int[3][];
        public int[] pot;
        public final List<int[]> seats = new ArrayList<>(); // {x, z, dz} dz = local facing along z (+1/-1)

        TablePlan(int number) {
            this.number = number;
        }
    }

    public static final int CELL_W = 6;
    public static final int CELL_D = 6;
    public static final int FOYER = 3;
    public static final int RESTROOM_W = 5;
    public static final int DINING_X0 = RESTROOM_W + 1;
    public static final int KITCHEN_D = 9;
    public static final int BREAK_W = 12;
    /** Max groups that can wait at the host stand. */
    public static final int GAME_QUEUE_SLOTS = 6;
    public static final int MIN_Y = -1;
    public static final int MAX_Y = 6;
    public static final int ROOF_Y = 5;

    public final int tables;
    public final int rows;
    public final int cols;
    public final int w;
    public final int dend;
    public final int zmax;
    public final int kitchenW;
    public final int cx;

    private final Piece[][][] cells;
    private final boolean[][] blocked;
    private final Random rnd;

    public final List<TablePlan> tablePlans = new ArrayList<>();
    public final List<int[]> veggieBars = new ArrayList<>();
    public final List<int[]> drinkBars = new ArrayList<>();
    public final List<int[]> restrooms = new ArrayList<>();
    public int[] entrance;
    public int[] clock;
    /** v2 front of house (all {x,y,z} local cells). */
    public int[] hostStand;
    /** Base cell of each queue slot; a slot covers a 2 x 2 block (x..x+1, z..z+1). */
    public final List<int[]> queueSlots = new ArrayList<>();
    public final List<int[]> posTerminals = new ArrayList<>();
    public final List<int[]> passCounters = new ArrayList<>();
    public final List<int[]> serviceCounters = new ArrayList<>();
    public final List<int[]> dishReturns = new ArrayList<>();
    public final List<int[]> trayRacks = new ArrayList<>();
    public final List<int[]> sideStations = new ArrayList<>();
    /** Local doorway cells of the staff corridor between the dining hall and the break room. */
    public final List<int[]> staffDoor = new ArrayList<>();
    /** Inclusive local boxes {x0,y0,z0,x1,y1,z1}. */
    public int[] kitchenBox;
    public int[] breakBox;
    public int[] diningBox;

    private RestaurantBlueprint(int tables, int rows, int cols, long seed) {
        this.tables = tables;
        this.rows = rows;
        this.cols = cols;
        this.w = DINING_X0 + cols * CELL_W;
        this.dend = FOYER + rows * CELL_D;
        this.zmax = dend + KITCHEN_D;
        this.kitchenW = w - BREAK_W - 1;
        this.cx = w / 2;
        this.cells = new Piece[w + 2][MAX_Y - MIN_Y + 1][zmax + 3];
        this.blocked = new boolean[w][zmax + 1];
        this.rnd = new Random(seed);
    }

    /** Picks the grid shape (rows, cols) for the table count. {rows, cols}. */
    public static int[] gridFor(int tables) {
        int bestRows = 5;
        double best = Double.MAX_VALUE;
        for (int rows = 4; rows <= 7; rows++) {
            int cols = (tables + rows - 1) / rows;
            int waste = rows * cols - tables;
            double aspect = (double) (DINING_X0 + cols * CELL_W) / (FOYER + rows * CELL_D);
            double score = waste * 2.0 + Math.abs(aspect - 1.8) * 3.0;
            if (score < best) {
                best = score;
                bestRows = rows;
            }
        }
        return new int[]{bestRows, (tables + bestRows - 1) / bestRows};
    }

    public static RestaurantBlueprint create(int tables, long seed) {
        int[] g = gridFor(tables);
        RestaurantBlueprint bp = new RestaurantBlueprint(tables, g[0], g[1], seed);
        bp.build();
        return bp;
    }

    public int exteriorWidth() {
        return w + 2;
    }

    public int exteriorDepth() {
        return zmax + 3;
    }

    public int exteriorHeight() {
        return MAX_Y - MIN_Y + 1;
    }

    public Piece get(int x, int y, int z) {
        return cells[x + 1][y - MIN_Y][z + 1];
    }

    private void set(int x, int y, int z, Piece p) {
        cells[x + 1][y - MIN_Y][z + 1] = p;
        if (y == 0 && p != null && p.obstructs() && x >= 0 && x < w && z >= 0 && z <= zmax) {
            blocked[x][z] = true;
        }
    }

    private boolean free(int x, int y, int z) {
        return get(x, y, z) == null;
    }

    private void clear(int x, int y, int z) {
        cells[x + 1][y - MIN_Y][z + 1] = null;
        if (y == 0 && x >= 0 && x < w && z >= 0 && z <= zmax) {
            blocked[x][z] = false;
        }
    }

    private void build() {
        floor();
        shell();
        restrooms();
        divider();
        kitchen();
        breakRoom();
        dining();
        entrance();
        frontOfHouse();
        lanterns();
    }

    private void floor() {
        for (int x = -1; x <= w; x++) {
            for (int z = -1; z <= zmax + 1; z++) {
                boolean interior = x >= 0 && x < w && z >= 0 && z <= zmax;
                if (!interior) {
                    set(x, -1, z, Piece.WALL);
                    continue;
                }
                boolean border = x == 0 || x == w - 1 || z == 0 || z == zmax;
                boolean kitchen = x < kitchenW && z > dend;
                Piece p = border ? Piece.GOLD : (kitchen ? Piece.WALL : Piece.TILE);
                // foyer runway
                if (z < FOYER && (x == cx - 2 || x == cx + 1)) {
                    p = Piece.GOLD;
                }
                set(x, -1, z, p);
            }
        }
    }

    private void shell() {
        for (int x = -1; x <= w; x++) {
            for (int z = -1; z <= zmax + 1; z++) {
                boolean ring = x == -1 || x == w || z == -1 || z == zmax + 1;
                if (ring) {
                    int along = (x == -1 || x == w) ? z + 1 : x + 1;
                    boolean corner = (x == -1 || x == w) && (z == -1 || z == zmax + 1);
                    boolean pillar = corner || along % 6 == 0;
                    for (int y = 0; y <= MAX_Y; y++) {
                        Piece p = Piece.WALL;
                        if (y == MAX_Y) {
                            p = Piece.WALL;
                        } else if (y == ROOF_Y) {
                            p = Piece.CHERRY;
                        } else if (y == 3) {
                            p = Piece.GOLD;
                        } else if (pillar) {
                            p = Piece.CHERRY;
                        }
                        set(x, y, z, p);
                    }
                } else if (x >= 0 && x < w && z >= 0 && z <= zmax) {
                    set(x, ROOF_Y, z, Piece.WALL);
                }
            }
        }
    }

    private void entrance() {
        // two wide doorway, no door block
        for (int x = cx - 1; x <= cx; x++) {
            for (int y = 0; y <= 2; y++) {
                clear(x, y, -1);
            }
            set(x, 3, -1, Piece.GOLD);
        }
        entrance = new int[]{cx, 0, 0};
        set(cx, 0, 0, Piece.ENTRANCE_MARKER);
    }

    private void wallColumn(int x, int z) {
        for (int y = 0; y <= 4; y++) {
            set(x, y, z, y == 2 ? Piece.CHERRY : (y == 3 ? Piece.GOLD : Piece.WALL));
        }
    }

    private void restrooms() {
        int ds = FOYER;
        // wall towards the dining hall with two doorways
        for (int z = ds; z <= ds + 13; z++) {
            wallColumn(RESTROOM_W, z);
        }
        for (int x = 0; x <= RESTROOM_W; x++) {
            wallColumn(x, ds + 6);
            wallColumn(x, ds + 13);
        }
        for (int z : new int[]{ds + 2, ds + 3, ds + 9, ds + 10}) {
            for (int y = 0; y <= 2; y++) {
                clear(RESTROOM_W, y, z);
            }
        }
        for (int z : new int[]{ds + 3, ds + 9}) {
            set(1, 0, z, Piece.RESTROOM_MARKER);
            restrooms.add(new int[]{1, 0, z});
        }
        // sinks
        for (int z : new int[]{ds, ds + 7}) {
            set(0, 0, z, Piece.CHERRY);
            set(1, 0, z, Piece.GOLD);
        }
        // alcove planters beyond the restrooms
        for (int z = ds + 15; z < dend - 1; z += 3) {
            for (int x = 0; x <= 1; x++) {
                set(x, 0, z, Piece.GOLD);
                set(x, 1, z, Piece.LEAVES);
            }
        }
    }

    private void divider() {
        for (int x = 0; x < w; x++) {
            wallColumn(x, dend);
        }
        // The pass: a run of pass counters in a one-block-high window (the wall above stays, so nobody can climb
        // through). The players' side faces the dining hall (z = dend - 1).
        int kc = (kitchenW - 1) / 2;
        for (int x = kc - 4; x <= kc + 3; x++) {
            clear(x, 1, dend);
            set(x, 0, dend, Piece.PASS_COUNTER);
            passCounters.add(new int[]{x, 0, dend});
        }
        // dish return window and tray rack on one side of the pass, side station on the other
        set(kc - 6, 0, dend, Piece.TRAY_RACK);
        trayRacks.add(new int[]{kc - 6, 0, dend});
        set(kc - 5, 0, dend, Piece.DISH_RETURN);
        dishReturns.add(new int[]{kc - 5, 0, dend});
        Piece[] side = {Piece.STATION_SOUP, Piece.STATION_UTENSILS, Piece.STATION_VEGGIE_CRATE,
            Piece.STATION_DRINK_CRATE};
        for (int k = 0; k < side.length; k++) {
            int x = kc + 4 + k;
            set(x, 0, dend, side[k]);
            sideStations.add(new int[]{x, 0, dend});
        }
        // staff corridor: a doorway straight from the dining hall into the break room
        int bx0 = kitchenW + 1;
        for (int x = bx0 + 4; x <= bx0 + 5; x++) {
            for (int y = 0; y <= 2; y++) {
                clear(x, y, dend);
            }
            staffDoor.add(new int[]{x, 0, dend});
        }
    }

    private void kitchen() {
        for (int z = dend + 1; z <= zmax; z++) {
            wallColumn(kitchenW, z); // solid: the break room is only reachable through the staff corridor
        }
        // chef area: prep counters along the back wall, free floor in front of the pass
        for (int x = 1; x < kitchenW - 1; x++) {
            set(x, 0, zmax, (x % 4 == 0) ? Piece.GOLD : Piece.CHERRY);
        }
        for (int z = dend + 2; z < zmax - 1; z += 3) {
            set(0, 0, z, Piece.CHERRY);
            set(kitchenW - 1, 0, z, Piece.CHERRY);
        }
        kitchenBox = new int[]{0, 0, dend + 1, kitchenW - 1, 4, zmax};
    }

    private void breakRoom() {
        int bx0 = kitchenW + 1;
        int xc = bx0 + BREAK_W / 2;
        clock = new int[]{xc, 0, zmax};
        set(xc, 0, zmax, Piece.CLOCK);
        for (int[] m : new int[][]{{bx0 + 3, dend + 4}, {bx0 + 8, dend + 4}, {bx0 + 3, zmax - 3}, {bx0 + 8, zmax - 3},
                {xc, zmax - 1}}) {
            set(m[0], 0, m[1], Piece.BREAK_MARKER);
        }
        for (int z : new int[]{dend + 1, zmax}) {
            if (z != zmax) {
                set(w - 1, 0, z, Piece.GOLD);
                set(w - 1, 1, z, Piece.LEAVES);
            } else {
                set(bx0, 0, z, Piece.GOLD);
                set(bx0, 1, z, Piece.LEAVES);
            }
        }
        breakBox = new int[]{bx0, 0, dend + 1, w - 1, 4, zmax};
    }

    private void dining() {
        diningBox = new int[]{DINING_X0, 0, 0, w - 1, 4, dend - 1};
        int number = 1;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int x0 = DINING_X0 + c * CELL_W;
                int z0 = FOYER + r * CELL_D;
                if (number <= tables) {
                    table(number++, x0, z0);
                }
                partitions(r, c, x0, z0);
            }
        }
        // bars in the middle junction row
        int rm = rows / 2 - 1;
        int jv = (cols - 1) / 2 - 1;
        int zb = FOYER + rm * CELL_D + 5;
        for (int k = 0; k < 3; k++) {
            int xv = DINING_X0 + jv * CELL_W + 4 + k;
            int xd = DINING_X0 + (jv + 1) * CELL_W + 4 + k;
            set(xv, 0, zb, Piece.VEGGIE_BAR);
            veggieBars.add(new int[]{xv, 0, zb});
            set(xd, 0, zb, Piece.DRINK_BAR);
            drinkBars.add(new int[]{xd, 0, zb});
        }
    }

    private void table(int number, int x0, int z0) {
        TablePlan plan = new TablePlan(number);
        for (int i = 0; i < 3; i++) {
            set(x0 + 1 + i, 0, z0 + 2, Piece.TABLE);
            plan.tableCells[i] = new int[]{x0 + 1 + i, 0, z0 + 2};
        }
        set(x0 + 2, 1, z0 + 2, Piece.POT);
        plan.pot = new int[]{x0 + 2, 1, z0 + 2};
        int seatCount = 4 + rnd.nextInt(3);
        int front = 3;
        int back = 3;
        if (seatCount == 5) {
            if (rnd.nextBoolean()) {
                front = 2;
            } else {
                back = 2;
            }
        } else if (seatCount == 4) {
            front = 2;
            back = 2;
        }
        placeSeats(plan, x0, z0 + 1, front, +1, Piece.SEAT_FWD);
        placeSeats(plan, x0, z0 + 3, back, -1, Piece.SEAT_BACK);
        tablePlans.add(plan);
    }

    private void placeSeats(TablePlan plan, int x0, int z, int count, int dz, Piece piece) {
        int start = count == 3 ? 0 : (rnd.nextBoolean() ? 0 : 1);
        for (int i = 0; i < count; i++) {
            int x = x0 + 1 + start + i;
            set(x, 0, z, piece);
            plan.seats.add(new int[]{x, z, dz});
        }
    }

    private void partitions(int r, int c, int x0, int z0) {
        int variant = rnd.nextInt(3);
        if ((r + c) % 2 == 0 && r < rows - 1) {
            for (int i = 1; i <= 3; i++) {
                partitionBlock(x0 + i, z0 + 5, i, variant);
            }
        } else if ((r + c) % 2 == 1 && c < cols - 1) {
            for (int i = 1; i <= 3; i++) {
                partitionBlock(x0 + 5, z0 + i, i, variant);
            }
        }
    }

    private void partitionBlock(int x, int z, int i, int variant) {
        boolean mid = i == 2;
        set(x, 0, z, Piece.WALL);
        switch (variant) {
            case 0 -> {
                set(x, 1, z, mid ? Piece.TILE : Piece.WALL);
                set(x, 2, z, Piece.GOLD);
            }
            case 1 -> {
                set(x, 1, z, Piece.WALL);
                set(x, 2, z, mid ? Piece.CHERRY : Piece.WALL);
            }
            default -> {
                set(x, 1, z, Piece.WALL);
                set(x, 2, z, mid ? Piece.LEAVES : Piece.GOLD);
            }
        }
    }

    /** Host stand + queue lane at the entrance, POS terminals and service counters on the aisle junctions. */
    private void frontOfHouse() {
        // host stand to the right of the doorway, queue lane (2 deep) running away from it along the front wall
        int hx = cx + 3;
        set(hx, 0, 1, Piece.HOST_STAND);
        hostStand = new int[]{hx, 0, 1};
        int lastLaneX = hx;
        for (int i = 0; i < GAME_QUEUE_SLOTS; i++) {
            int x = cx + 5 + 2 * i;
            if (x + 1 > w - 1) {
                break;
            }
            queueSlots.add(new int[]{x, 0, 1});
            lastLaneX = x + 1;
        }
        for (int x = hx + 1; x <= lastLaneX; x++) {
            for (int z = 1; z <= 2; z++) {
                set(x, -1, z, Piece.CHERRY); // lane marking on the floor
            }
        }
        // POS terminals and service counters stand on the 3x3 junctions between table cells (never on the last row,
        // which runs along the pass)
        List<int[]> junctions = new ArrayList<>();
        for (int r = 0; r < rows - 1; r++) {
            for (int c = 0; c < cols; c++) {
                junctions.add(new int[]{DINING_X0 + c * CELL_W + 5, FOYER + r * CELL_D + 5, r, c});
            }
        }
        int[][] posPick = {{1, 1}, {rows - 2, cols - 2}};
        for (int[] pick : posPick) {
            for (int[] j : junctions) {
                if (j[2] == pick[0] && j[3] == pick[1] && free(j[0], 0, j[1]) && posTerminals.size() < 2
                        && !isAt(posTerminals, j[0], j[1])) {
                    set(j[0], 0, j[1], Piece.POS_TERMINAL);
                    posTerminals.add(new int[]{j[0], 0, j[1]});
                }
            }
        }
        int needed = (tables + 3) / 4 + 1;
        for (int pass = 0; pass < 2 && serviceCounters.size() < needed; pass++) {
            for (int[] j : junctions) {
                boolean preferred = j[2] % 2 == 0 && j[3] % 2 == 0;
                if ((pass == 0) == preferred && free(j[0], 0, j[1]) && serviceCounters.size() < needed) {
                    set(j[0], 0, j[1], Piece.SERVICE_COUNTER);
                    serviceCounters.add(new int[]{j[0], 0, j[1]});
                }
            }
        }
    }

    private static boolean isAt(List<int[]> list, int x, int z) {
        for (int[] c : list) {
            if (c[0] == x && c[2] == z) {
                return true;
            }
        }
        return false;
    }

    private void lanterns() {
        for (int x = 0; x < w; x++) {
            for (int z = 0; z <= zmax; z++) {
                if (x % 3 == 1 && z % 3 == 1 && free(x, 4, z)) {
                    set(x, 4, z, Piece.LANTERN);
                }
            }
        }
    }

    /** BFS from the entrance over walkable ground cells; returns a list of problems (empty = all fine). */
    public List<String> verifyReachability() {
        List<String> problems = new ArrayList<>();
        boolean[][] seen = new boolean[w][zmax + 1];
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{entrance[0], entrance[2]});
        seen[entrance[0]][entrance[2]] = true;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            int[] cur = queue.poll();
            for (int[] d : dirs) {
                int nx = cur[0] + d[0];
                int nz = cur[1] + d[1];
                if (nx >= 0 && nx < w && nz >= 0 && nz <= zmax && !seen[nx][nz] && !blocked[nx][nz]) {
                    seen[nx][nz] = true;
                    queue.add(new int[]{nx, nz});
                }
            }
        }
        for (TablePlan t : tablePlans) {
            for (int[] s : t.seats) {
                if (!touches(seen, s[0], s[1])) {
                    problems.add("table " + t.number + " seat (" + s[0] + "," + s[1] + ") unreachable");
                }
            }
            boolean any = false;
            for (int[] c : t.tableCells) {
                any |= touches(seen, c[0], c[2]);
            }
            if (!any) {
                problems.add("table " + t.number + " unreachable");
            }
        }
        checkAll(problems, seen, "side station", sideStations);
        checkAll(problems, seen, "pass counter", passCounters);
        checkAll(problems, seen, "dish return", dishReturns);
        checkAll(problems, seen, "tray rack", trayRacks);
        checkAll(problems, seen, "POS terminal", posTerminals);
        checkAll(problems, seen, "service counter", serviceCounters);
        if (hostStand == null || !touches(seen, hostStand[0], hostStand[2])) {
            problems.add("host stand unreachable");
        }
        if (posTerminals.isEmpty()) {
            problems.add("no POS terminal");
        }
        if (serviceCounters.size() * 4 < tables) {
            problems.add("only " + serviceCounters.size() + " service counters for " + tables + " tables");
        }
        if (queueSlots.size() < 3) {
            problems.add("queue lane too short (" + queueSlots.size() + " slots)");
        }
        for (int[] s : queueSlots) {
            for (int dx = 0; dx <= 1; dx++) {
                for (int dz = 0; dz <= 1; dz++) {
                    if (s[0] + dx >= w || s[2] + dz > zmax || !seen[s[0] + dx][s[2] + dz]) {
                        problems.add("queue slot cell (" + (s[0] + dx) + "," + (s[2] + dz) + ") unreachable");
                    }
                }
            }
        }
        // the cooking area must stay closed to players, the break room must be open through the staff corridor
        int kc = (kitchenW - 1) / 2;
        if (seen[kc][dend + 1]) {
            problems.add("players can walk into the cooking area");
        }
        for (int[] d : staffDoor) {
            if (!seen[d[0]][d[2]]) {
                problems.add("staff door unreachable");
            }
        }
        for (int bx = kitchenW + 1; bx < w; bx++) {
            if (!blocked[bx][dend + 3] && !seen[bx][dend + 3]) {
                problems.add("break room cell (" + bx + "," + (dend + 3) + ") unreachable");
            }
        }
        for (int[] b : veggieBars) {
            if (!touches(seen, b[0], b[2])) {
                problems.add("veggie bar unreachable");
            }
        }
        for (int[] b : drinkBars) {
            if (!touches(seen, b[0], b[2])) {
                problems.add("drink bar unreachable");
            }
        }
        for (int[] r : restrooms) {
            if (!seen[r[0]][r[2]]) {
                problems.add("restroom marker unreachable");
            }
        }
        if (!touches(seen, clock[0], clock[2])) {
            problems.add("time clock unreachable");
        }
        // every non-obstructed cell of the break room should be reachable too
        return problems;
    }

    private void checkAll(List<String> problems, boolean[][] seen, String what, List<int[]> cells) {
        if (cells.isEmpty()) {
            problems.add("no " + what);
        }
        for (int[] c : cells) {
            if (!touches(seen, c[0], c[2])) {
                problems.add(what + " at (" + c[0] + "," + c[2] + ") unreachable");
            }
        }
    }

    private boolean touches(boolean[][] seen, int x, int z) {
        if (x >= 0 && x < w && z >= 0 && z <= zmax && seen[x][z]) {
            return true;
        }
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            int nx = x + d[0];
            int nz = z + d[1];
            if (nx >= 0 && nx < w && nz >= 0 && nz <= zmax && seen[nx][nz]) {
                return true;
            }
        }
        return false;
    }

    /** Headless sanity check: no two table/seat/bar cells collide and everything is reachable. */
    public static void main(String[] args) {
        for (int n = 25; n <= 45; n++) {
            RestaurantBlueprint bp = create(n, n * 977L);
            List<String> problems = bp.verifyReachability();
            int placedTables = bp.tablePlans.size();
            System.out.println(n + " tables: grid " + bp.rows + "x" + bp.cols + ", exterior " + bp.exteriorWidth() + " x "
                    + bp.exteriorDepth() + " x " + bp.exteriorHeight() + ", placed " + placedTables + ", problems "
                    + problems);
            if (placedTables != n || !problems.isEmpty()) {
                throw new AssertionError("bad blueprint for " + n);
            }
            // tables never touch: no cell adjacent (4-neighbour, ground level) to a table cell of another table
            for (TablePlan a : bp.tablePlans) {
                for (int[] c : a.tableCells) {
                    for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        Piece p = bp.get(c[0] + d[0], 0, c[2] + d[1]);
                        boolean own = false;
                        for (int[] o : a.tableCells) {
                            own |= o[0] == c[0] + d[0] && o[2] == c[2] + d[1];
                        }
                        if (p == Piece.TABLE && !own) {
                            throw new AssertionError("tables touch at " + c[0] + "," + c[2]);
                        }
                    }
                }
            }
        }
        System.out.println("OK");
    }
}
