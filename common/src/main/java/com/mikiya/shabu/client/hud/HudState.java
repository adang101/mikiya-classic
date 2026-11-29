package com.mikiya.shabu.client.hud;

import com.mikiya.shabu.client.audio.ClientAudio;
import com.mikiya.shabu.game.TicketView;
import com.mikiya.shabu.net.ShiftStatusData;
import com.mikiya.shabu.net.TableMapData;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Client side HUD state, written by the packet receivers (main thread) and read by {@link ShabuHud}. Besides the raw
 * packets it owns all animation state (card slide/flip, tip counter, popups, combo flash/shatter, star pops, banner
 * queue), so rendering stays a pure function of this object and the frame time.
 */
public final class HudState {
    /** A ticket plus the client tick at which it was received (remaining ticks are interpolated from it). */
    public static final class Entry {
        public final TicketView view;
        public final long receivedAt;

        Entry(TicketView view, long receivedAt) {
            this.view = view;
            this.receivedAt = receivedAt;
        }

        public int remaining(long now) {
            return view.remainingTicks - (int) (now - receivedAt);
        }

        public float fraction(long now) {
            return Math.max(0f, Math.min(1f, remaining(now) / (float) view.totalTicks));
        }
    }

    /** Animation state of one card, kept by ticket id. */
    public static final class CardAnim {
        public final int id;
        public final long spawnAt;
        public float x = Float.NaN;
        public float shown = 1f;
        public Entry last;

        CardAnim(int id, long spawnAt) {
            this.id = id;
            this.spawnAt = spawnAt;
        }
    }

    /** A card that left the rail and plays its flip / fade out animation. */
    public static final class Leaving {
        public final CardAnim anim;
        public final Entry entry;
        public final long start;
        public final boolean success;
        public final float x;

        Leaving(CardAnim anim, Entry entry, long start, boolean success, float x) {
            this.anim = anim;
            this.entry = entry;
            this.start = start;
            this.success = success;
            this.x = x;
        }
    }

    public static final class Banner {
        public final Component title;
        public final Component subtitle;
        public final int color;
        public final int duration;
        public long startedAt;

        Banner(Component title, Component subtitle, int color, int duration) {
            this.title = title;
            this.subtitle = subtitle;
            this.color = color;
            this.duration = Math.max(20, duration);
        }
    }

    /** A floating "+N" next to the tips counter. */
    public static final class Popup {
        public final int amount;
        public final long at;
        public final int dx;

        Popup(int amount, long at, int dx) {
            this.amount = amount;
            this.at = at;
            this.dx = dx;
        }
    }

    /** One fragment of the shattering combo number. */
    public static final class Shard {
        public final float vx;
        public final float vy;
        public final int size;
        public final int color;

        Shard(float vx, float vy, int size, int color) {
            this.vx = vx;
            this.vy = vy;
            this.size = size;
            this.color = color;
        }
    }

    /** Hide the HUD when no status packet arrived for this long (3 s). */
    public static final int STALE_TICKS = 60;
    public static final int LEAVE_TICKS = 14;
    public static final int SPAWN_TICKS = 9;
    public static final int POPUP_TICKS = 44;
    public static final int SHATTER_TICKS = 24;

    public long clientTicks;
    public final List<Entry> tickets = new ArrayList<>();
    public final Map<Integer, CardAnim> anims = new HashMap<>();
    public final List<Leaving> leaving = new ArrayList<>();
    @Nullable
    public ShiftStatusData status;
    public long statusAt;
    @Nullable
    public Banner banner;
    private final Deque<Banner> bannerQueue = new ArrayDeque<>();
    @Nullable
    public TableMapData map;
    /** Whether the local player is inside the restaurant while a shift runs (ambience). */
    public boolean insideRestaurant;
    /** Dev demo: keep refreshing instead of going stale. */
    public boolean demo;

    // tips / combo / stars animation
    public float shownTips;
    private int prevTips = -1;
    public final List<Popup> popups = new ArrayList<>();
    private int prevMult = 1;
    private int prevStreak;
    public long comboGainAt = -1000;
    public long comboLostAt = -1000;
    public int comboLostMult = 1;
    public final List<Shard> shards = new ArrayList<>();
    public final long[] starPopAt = {-1000, -1000, -1000};
    private final boolean[] starReached = new boolean[3];
    private final Random random = new Random();
    private long lastTicketSignature;

    public void tick() {
        clientTicks++;
        if (status != null) {
            float target = status.teamTips;
            float d = target - shownTips;
            shownTips += Math.abs(d) < 1f ? d : d * 0.18f + Math.signum(d) * 0.4f;
        }
        popups.removeIf(p -> clientTicks - p.at > POPUP_TICKS);
        leaving.removeIf(l -> clientTicks - l.start > LEAVE_TICKS);
        if (clientTicks - comboLostAt > SHATTER_TICKS && !shards.isEmpty()) {
            shards.clear();
        }
        if (banner != null && clientTicks - banner.startedAt > banner.duration) {
            banner = null;
        }
        if (banner == null && !bannerQueue.isEmpty()) {
            banner = bannerQueue.poll();
            banner.startedAt = clientTicks;
        }
        // keep animation maps small
        if (anims.size() > 96) {
            anims.keySet().retainAll(idsOf(tickets));
        }
    }

    private static List<Integer> idsOf(List<Entry> list) {
        List<Integer> ids = new ArrayList<>();
        for (Entry e : list) {
            ids.add(e.view.id);
        }
        return ids;
    }

    public void setTickets(List<TicketView> views) {
        Map<Integer, TicketView> incoming = new HashMap<>();
        for (TicketView v : views) {
            incoming.put(v.id, v);
        }
        // cards that disappeared: completed (still had time) or expired
        for (Entry old : tickets) {
            if (!incoming.containsKey(old.view.id)) {
                CardAnim a = anims.remove(old.view.id);
                if (a != null && !Float.isNaN(a.x) && leaving.size() < 10) {
                    boolean success = old.remaining(clientTicks) > 10 && !old.view.has(TicketView.FLAG_LATE);
                    leaving.add(new Leaving(a, old, clientTicks, success, a.x));
                }
            }
        }
        tickets.clear();
        for (TicketView v : views) {
            Entry e = new Entry(v, clientTicks);
            tickets.add(e);
            CardAnim a = anims.computeIfAbsent(v.id, id -> new CardAnim(id, clientTicks));
            a.last = e;
        }
    }

    public void setStatus(ShiftStatusData data) {
        if (status == null || data.teamTips < prevTips) {
            // new shift / first packet: no events, just adopt the values
            shownTips = data.teamTips;
            prevTips = data.teamTips;
            prevMult = data.comboMultiplier;
            prevStreak = data.comboStreak;
            for (int i = 0; i < 3; i++) {
                starReached[i] = i < data.starThresholds.length && data.starThresholds[i] > 0
                        && data.teamTips >= data.starThresholds[i];
            }
            popups.clear();
        } else {
            if (data.teamTips > prevTips) {
                popups.add(new Popup(data.teamTips - prevTips, clientTicks, random.nextInt(9) - 4));
                if (popups.size() > 6) {
                    popups.remove(0);
                }
            }
            prevTips = data.teamTips;
            if (data.comboMultiplier > prevMult) {
                comboGainAt = clientTicks;
            }
            if (data.comboStreak < prevStreak && prevStreak > 0) {
                comboLostAt = clientTicks;
                comboLostMult = Math.max(prevMult, 1);
                makeShards();
            }
            prevMult = data.comboMultiplier;
            prevStreak = data.comboStreak;
            for (int i = 0; i < 3 && i < data.starThresholds.length; i++) {
                if (!starReached[i] && data.starThresholds[i] > 0 && data.teamTips >= data.starThresholds[i]) {
                    starReached[i] = true;
                    starPopAt[i] = clientTicks;
                    ClientAudio.star(i);
                }
            }
        }
        status = data;
        statusAt = clientTicks;
    }

    private void makeShards() {
        shards.clear();
        int[] colors = {0xFFFF5A5A, 0xFFFFB347, 0xFFFFFFFF, 0xFFFF8080};
        for (int i = 0; i < 12; i++) {
            double ang = random.nextDouble() * Math.PI * 2;
            float sp = 0.6f + random.nextFloat() * 1.8f;
            shards.add(new Shard((float) Math.cos(ang) * sp, (float) Math.sin(ang) * sp - 0.4f,
                    1 + random.nextInt(3), colors[random.nextInt(colors.length)]));
        }
    }

    /** Queues a banner; banners never overlap, a long queue shortens the waiting ones. */
    public void setBanner(Component title, Component subtitle, int color, int duration) {
        int d = bannerQueue.size() >= 1 ? Math.min(duration, 60) : duration;
        Banner b = new Banner(title, subtitle, color, Math.min(d, 110));
        if (banner == null) {
            banner = b;
            b.startedAt = clientTicks;
        } else {
            if (bannerQueue.size() >= 4) {
                bannerQueue.poll();
            }
            bannerQueue.add(b);
        }
    }

    public void setMap(TableMapData data) {
        map = data;
    }

    public void clear() {
        tickets.clear();
        anims.clear();
        leaving.clear();
        popups.clear();
        shards.clear();
        status = null;
        banner = null;
        bannerQueue.clear();
        map = null;
        insideRestaurant = false;
        prevTips = -1;
        shownTips = 0;
        ClientAudio.stopAll();
    }

    public boolean active() {
        return status != null && (demo || clientTicks - statusAt < STALE_TICKS);
    }

    /** Interpolated ticks left in the shift. */
    public int ticksLeft() {
        if (status == null) {
            return 0;
        }
        return Math.max(0, status.ticksLeft - (int) (clientTicks - statusAt));
    }

    /** Tickets most urgent first (lowest remaining fraction). */
    public List<Entry> sorted() {
        List<Entry> copy = new ArrayList<>(tickets);
        copy.sort(Comparator.comparingDouble(e -> (double) e.remaining(clientTicks) / e.view.totalTicks));
        return copy;
    }

    /** Number of live tickets that are below {@code frac} of their patience. */
    public int countBelow(float frac) {
        int n = 0;
        for (Entry e : tickets) {
            if (e.remaining(clientTicks) > 0 && e.fraction(clientTicks) < frac) {
                n++;
            }
        }
        return n;
    }

    /** Leaving cards iterator helper for the renderer. */
    public Iterator<Leaving> leavingIterator() {
        return leaving.iterator();
    }

    public long ticketSignature() {
        return lastTicketSignature;
    }
}
