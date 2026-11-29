package com.mikiya.shabu.client.hud;

import com.mikiya.shabu.game.TicketView;
import com.mikiya.shabu.net.ShiftStatusData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** Client side HUD state, written by the packet receivers (main thread) and read by {@link ShabuHud}. */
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
    }

    public static final class Banner {
        public final Component title;
        public final Component subtitle;
        public final int color;
        public final int duration;
        public final long startedAt;

        Banner(Component title, Component subtitle, int color, int duration, long startedAt) {
            this.title = title;
            this.subtitle = subtitle;
            this.color = color;
            this.duration = Math.max(1, duration);
            this.startedAt = startedAt;
        }
    }

    /** Hide the HUD when no status packet arrived for this long (3 s). */
    public static final int STALE_TICKS = 60;

    public long clientTicks;
    public final List<Entry> tickets = new ArrayList<>();
    @Nullable
    public ShiftStatusData status;
    public long statusAt;
    @Nullable
    public Banner banner;
    /** Dev demo: keep refreshing instead of going stale. */
    public boolean demo;

    public void tick() {
        clientTicks++;
        if (banner != null && clientTicks - banner.startedAt > banner.duration) {
            banner = null;
        }
    }

    public void setTickets(List<TicketView> views) {
        tickets.clear();
        for (TicketView v : views) {
            tickets.add(new Entry(v, clientTicks));
        }
    }

    public void setStatus(ShiftStatusData data) {
        status = data;
        statusAt = clientTicks;
    }

    public void setBanner(Component title, Component subtitle, int color, int duration) {
        banner = new Banner(title, subtitle, color, duration, clientTicks);
    }

    public void clear() {
        tickets.clear();
        status = null;
        banner = null;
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
}
