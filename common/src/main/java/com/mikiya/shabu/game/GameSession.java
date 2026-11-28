package com.mikiya.shabu.game;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One 20-minute game. */
public class GameSession {
    public static final int DURATION_TICKS = 24000;

    private final List<UUID> participants = new ArrayList<>();
    private final Leaderboard leaderboard = new Leaderboard();
    private final List<CustomerGroup> groups = new ArrayList<>();
    private int ticksElapsed;

    public GameSession(List<UUID> participants) {
        this.participants.addAll(participants);
    }

    public void tick() {
        ticksElapsed++;
    }

    public int ticksElapsed() {
        return ticksElapsed;
    }

    public int ticksRemaining() {
        return Math.max(0, DURATION_TICKS - ticksElapsed);
    }

    public boolean isFinished() {
        return ticksElapsed >= DURATION_TICKS;
    }

    public List<UUID> participants() {
        return participants;
    }

    public Leaderboard leaderboard() {
        return leaderboard;
    }

    public List<CustomerGroup> groups() {
        return groups;
    }
}
