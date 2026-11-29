package com.mikiya.shabu.game;

import com.mikiya.shabu.entity.ChefVillager;
import com.mikiya.shabu.registry.ModEntities;
import com.mikiya.shabu.registry.ModItems;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Chaos events of a shift (DESIGN.md 13.4): rush hour, VIP party, birthday cake, health inspector and spill storm.
 * The schedule is built once from the shift and the game length (positions are fractions of the game, so a short
 * self-test fires the same events as a full shift). Each event is announced with a HUD banner and a sound and
 * resolves on its own; {@link #cleanup()} removes everything the events spawned.
 */
public final class ShiftEvents {
    public enum Kind {
        RUSH, VIP, BIRTHDAY, INSPECTOR, STORM
    }

    // ---- tuning (ticks unless noted)
    public static final int RUSH_WINDOW_TICKS = 400;
    public static final int BIRTHDAY_BONUS = 60;
    public static final int BIRTHDAY_PENALTY = 30;
    public static final int INSPECTOR_TICKS = 1200;
    public static final double INSPECTOR_RADIUS = 6.0;
    public static final int INSPECTOR_MESS_PENALTY = 10;
    public static final float INSPECTOR_SATISFACTION = -0.1F;
    public static final int INSPECTOR_BONUS = 50;
    public static final int STORM_TICKS = 600;
    /** Errand mess chance is 0.35 normally; x2 = 0.7 during the storm. */
    public static final double STORM_MULTIPLIER = 2.0;
    /** How long an event that cannot start yet (no free queue slot / dining table) keeps retrying. */
    private static final int RETRY_TICKS = 600;

    private static final class Pending {
        final Kind kind;
        final long at;

        Pending(Kind kind, long at) {
            this.kind = kind;
            this.at = at;
        }
    }

    private record Note(long at, double x, double y, double z, float pitch) {
    }

    private final GameSession session;
    private final ShiftType shift;
    private final int duration;
    private final List<Pending> schedule = new ArrayList<>();
    private long lastTick;

    // rush
    private final List<Long> rushSpawnTicks = new ArrayList<>();
    private long rushDropAt;

    // birthday
    private int bTable;
    @Nullable
    private Order bOrder;
    @Nullable
    private UUID bGroup;
    private long bStart;
    private long bDeadline;

    // inspector
    @Nullable
    private UUID inspector;
    private long inspectorEnd;
    private int inspectorFound;
    private int inspectorPenalty;
    private final Set<BlockPos> noticed = new HashSet<>();

    // storm
    private long stormUntil;

    private final List<Note> notes = new ArrayList<>();

    // statistics
    private int rushWaves;
    private int rushGroups;
    private int vips;
    private int birthdaysDelivered;
    private int birthdaysMissed;
    private int inspections;
    private int inspectorMessesFound;
    private int inspectorCleanPasses;
    private int storms;
    private int skipped;
    private final List<String> fired = new ArrayList<>();

    public ShiftEvents(GameSession session, ShiftType shift, int durationTicks) {
        this.session = session;
        this.shift = shift;
        this.duration = durationTicks;
        buildSchedule();
    }

    private void buildSchedule() {
        RandomSource r = session.random();
        if (shift.rushWaves) {
            int n = shift.rushWaveMin + r.nextInt(shift.rushWaveMax - shift.rushWaveMin + 1);
            for (int i = 0; i < n; i++) {
                add(Kind.RUSH, 0.10 + 0.80 * (i + 0.5) / n, 0.03);
            }
        }
        if (shift.specialEvents) {
            boolean longGame = duration >= 6000;
            add(Kind.STORM, 0.14, 0.03);
            add(Kind.VIP, 0.22, 0.04);
            add(Kind.BIRTHDAY, longGame ? 0.33 : 0.30, 0.03);
            add(Kind.INSPECTOR, 0.45, 0.03);
            if (longGame) {
                add(Kind.STORM, 0.62, 0.04);
                add(Kind.BIRTHDAY, 0.70, 0.03);
            }
            add(Kind.VIP, 0.78, 0.04);
        }
        schedule.sort(Comparator.comparingLong(p -> p.at));
    }

    private void add(Kind kind, double centre, double jitter) {
        double f = centre + (session.random().nextDouble() * 2.0 - 1.0) * jitter;
        long at = Math.max(60, Math.min(duration - 200, (long) (duration * f)));
        schedule.add(new Pending(kind, at));
    }

    // ------------------------------------------------------------------ queries

    @Nullable
    public UUID inspectorId() {
        return inspector;
    }

    /** Multiplier of the chance that an errand drops a mess (spill storm). */
    public double messMultiplier() {
        return lastTick < stormUntil ? STORM_MULTIPLIER : 1.0;
    }

    public boolean stormActive() {
        return lastTick < stormUntil;
    }

    public boolean inspectorActive() {
        return inspector != null;
    }

    /** The current birthday table, or 0. */
    public int birthdayTable() {
        return bOrder == null ? 0 : bTable;
    }

    public int rushWaves() {
        return rushWaves;
    }

    public int rushGroups() {
        return rushGroups;
    }

    public int vips() {
        return vips;
    }

    public int birthdaysDelivered() {
        return birthdaysDelivered;
    }

    public int birthdaysMissed() {
        return birthdaysMissed;
    }

    public int inspections() {
        return inspections;
    }

    public int inspectorMessesFound() {
        return inspectorMessesFound;
    }

    public int inspectorCleanPasses() {
        return inspectorCleanPasses;
    }

    public int storms() {
        return storms;
    }

    public int skipped() {
        return skipped;
    }

    public String summary() {
        return "rushWaves=" + rushWaves + " rushGroups=" + rushGroups + " vips=" + vips + " birthdaysDelivered="
                + birthdaysDelivered + " birthdaysMissed=" + birthdaysMissed + " inspections=" + inspections
                + " inspectorMessesFound=" + inspectorMessesFound + " inspectorCleanPasses=" + inspectorCleanPasses
                + " storms=" + storms + " skipped=" + skipped;
    }

    /** True if {@code pos} is within the inspector's notice radius (self-test bot cleans such messes at once). */
    public boolean nearInspector(BlockPos pos) {
        Vec3 p = inspectorPos();
        if (p == null) {
            return false;
        }
        double dx = p.x - (pos.getX() + 0.5);
        double dz = p.z - (pos.getZ() + 0.5);
        return dx * dx + dz * dz <= INSPECTOR_RADIUS * INSPECTOR_RADIUS && Math.abs(p.y - pos.getY()) < 4.0;
    }

    @Nullable
    private Vec3 inspectorPos() {
        if (inspector == null) {
            return null;
        }
        net.minecraft.world.entity.Entity e = session.level().getEntity(inspector);
        return e == null ? null : e.position();
    }

    /** EVENT cards for the HUD ticket rail (birthday and inspector countdowns, storm). */
    public List<TicketView> hudTickets(long now) {
        List<TicketView> list = new ArrayList<>();
        if (bOrder != null) {
            list.add(new TicketView(0xB1D0 + bTable, bTable, TicketView.TicketKind.EVENT,
                    BuiltInRegistries.ITEM.getKey(ModItems.BIRTHDAY_CAKE.get()), 1, (int) Math.max(0, bDeadline - now),
                    (int) Math.max(1, bDeadline - bStart), TicketView.FLAG_BIRTHDAY));
        }
        if (inspector != null) {
            list.add(new TicketView(0x1E5C, 0, TicketView.TicketKind.EVENT, null, 1, (int) Math.max(0, inspectorEnd - now),
                    INSPECTOR_TICKS, 0));
        }
        if (stormActive()) {
            list.add(new TicketView(0x5702, 0, TicketView.TicketKind.EVENT, null, 1, (int) Math.max(0, stormUntil - now),
                    STORM_TICKS, 0));
        }
        return list;
    }

    // ------------------------------------------------------------------ tick

    public void tick(long now) {
        lastTick = now;
        if (!schedule.isEmpty() && schedule.get(0).at <= now) {
            for (java.util.Iterator<Pending> it = schedule.iterator(); it.hasNext(); ) {
                Pending p = it.next();
                if (p.at > now) {
                    break;
                }
                if (start(p.kind, now)) {
                    it.remove();
                } else if (now - p.at > RETRY_TICKS) {
                    it.remove();
                    skipped++;
                    note("event " + p.kind + " skipped (no room / dining table)");
                }
            }
        }
        tickRush(now);
        if (!notes.isEmpty()) {
            tickNotes(now);
        }
        if (now % 20 == 0) {
            tickBirthday(now);
            tickInspector(now);
        }
    }

    private boolean start(Kind kind, long now) {
        return switch (kind) {
            case RUSH -> startRush(now);
            case VIP -> startVip(now);
            case BIRTHDAY -> startBirthday(now);
            case INSPECTOR -> startInspector(now);
            case STORM -> startStorm(now);
        };
    }

    private void note(String msg) {
        SelfTest d = session.debug();
        if (d != null) {
            d.onEvent(msg);
        }
    }

    // ------------------------------------------------------------------ rush hour

    private boolean startRush(long now) {
        RandomSource r = session.random();
        int n = 3 + r.nextInt(3);
        rushWaves++;
        for (int i = 0; i < n; i++) {
            rushSpawnTicks.add(now + r.nextInt(RUSH_WINDOW_TICKS));
        }
        rushSpawnTicks.sort(Long::compare);
        rushDropAt = now + RUSH_WINDOW_TICKS + 200;
        session.announce(Component.literal("RUSH HOUR!"), Component.literal(n + " parties are heading to the host stand"),
                0xFFB030, SoundEvents.BELL_BLOCK, 1.0F);
        note("event RUSH HOUR started: " + n + " parties incoming");
        return true;
    }

    private void tickRush(long now) {
        if (rushSpawnTicks.isEmpty()) {
            return;
        }
        if (now > rushDropAt) {
            rushSpawnTicks.clear(); // the queue stayed full: the rest never showed up
            return;
        }
        while (!rushSpawnTicks.isEmpty() && rushSpawnTicks.get(0) <= now) {
            if (session.spawnGroupNow() == null) {
                return; // queue full or entrance unloaded: retry next tick
            }
            rushSpawnTicks.remove(0);
            rushGroups++;
        }
    }

    // ------------------------------------------------------------------ VIP

    private boolean startVip(long now) {
        CustomerGroup g = session.spawnVipGroupNow();
        if (g == null) {
            return false;
        }
        vips++;
        session.announce(Component.literal("VIP GUESTS!").withStyle(ChatFormatting.GOLD),
                Component.literal("Seat them fast: Diamond tier, short patience, double tips"), 0xFFC21A,
                SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F);
        note("event VIP started: party of " + g.members().size());
        return true;
    }

    // ------------------------------------------------------------------ birthday

    private boolean startBirthday(long now) {
        if (bOrder != null) {
            return false;
        }
        List<TableRuntime> candidates = new ArrayList<>(session.diningTables());
        // the party must stay long enough to cook (20 s) and deliver the cake, and must not be drowning in orders
        long needed = GameTuning.COOK_TICKS_CAKE + 300;
        candidates.removeIf(t -> t.group() == null || t.group().orders().size() > 4
                || t.group().seatedAtTick() < 0 || t.group().seatedAtTick() + session.stayTicks() - now < needed);
        if (candidates.isEmpty()) {
            return false;
        }
        TableRuntime t = candidates.get(session.random().nextInt(candidates.size()));
        Order o = session.requestSpecialOrder(t.number(), ModItems.BIRTHDAY_CAKE.get(), 1);
        if (o == null) {
            return false;
        }
        bOrder = o;
        bTable = t.number();
        bGroup = t.group().id();
        bStart = now;
        bDeadline = now + session.patience(GameTuning.ON_TIME_TICKS);
        session.announce(Component.literal("BIRTHDAY!").withStyle(ChatFormatting.LIGHT_PURPLE),
                Component.literal("Table " + t.number() + " wants a birthday cake - deliver it from the pass in time!"),
                0xFF7EC8, SoundEvents.NOTE_BLOCK_CHIME.value(), 1.2F);
        note("event BIRTHDAY started at table " + t.number());
        return true;
    }

    private void tickBirthday(long now) {
        if (bOrder == null) {
            return;
        }
        TableRuntime t = session.table(bTable);
        boolean stillThere = t != null && t.group() != null && t.group().id().equals(bGroup);
        if (bOrder.isFulfilled()) {
            birthdaysDelivered++;
            session.addBonus(BIRTHDAY_BONUS);
            if (t != null) {
                celebrate(t);
            }
            session.broadcastActionbar(Component.literal("Happy birthday! Table " + bTable + " tips +"
                    + BIRTHDAY_BONUS).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD));
            note("event BIRTHDAY delivered at table " + bTable + " (+" + BIRTHDAY_BONUS + ")");
            bOrder = null;
        } else if (!stillThere || now >= bDeadline) {
            birthdaysMissed++;
            session.addBonus(-BIRTHDAY_PENALTY);
            session.broadcastActionbar(Component.literal("The birthday cake for table " + bTable
                    + " never arrived! -" + BIRTHDAY_PENALTY).withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
            session.breakCombo("Birthday missed");
            if (t != null && t.group() != null && stillThere) {
                t.group().satisfaction().add(-0.15F);
                // the cake is no longer wanted: drop the request so the kitchen does not keep plating it
                t.group().orders().remove(bOrder);
            }
            note("event BIRTHDAY missed at table " + bTable + " (-" + BIRTHDAY_PENALTY + ")");
            bOrder = null;
        }
    }

    /** Note-block "Happy Birthday" melody and particles around the table. */
    private void celebrate(TableRuntime t) {
        Vec3 c = t.center();
        int[] semitones = {7, 7, 9, 7, 12, 11};
        int[] delays = {0, 6, 12, 24, 36, 52};
        long now = lastTick;
        for (int i = 0; i < semitones.length; i++) {
            float pitch = (float) Math.pow(2.0, (semitones[i] - 12) / 12.0);
            notes.add(new Note(now + delays[i], c.x, c.y + 1.0, c.z, pitch));
        }
        ServerLevel level = session.level();
        level.sendParticles(ParticleTypes.NOTE, c.x, c.y + 1.5, c.z, 20, 1.0, 0.6, 1.0, 1.0);
        level.sendParticles(ParticleTypes.HEART, c.x, c.y + 1.8, c.z, 10, 1.0, 0.5, 1.0, 0.0);
        level.sendParticles(ParticleTypes.FIREWORK, c.x, c.y + 1.5, c.z, 25, 1.0, 0.8, 1.0, 0.05);
    }

    private void tickNotes(long now) {
        ServerLevel level = session.level();
        notes.removeIf(n -> {
            if (n.at() > now) {
                return false;
            }
            level.playSound(null, n.x(), n.y(), n.z(), SoundEvents.NOTE_BLOCK_HARP.value(), SoundSource.BLOCKS, 2.0F,
                    n.pitch());
            level.sendParticles(ParticleTypes.NOTE, n.x(), n.y() + 0.5, n.z(), 2, 0.4, 0.3, 0.4, 1.0);
            return true;
        });
    }

    // ------------------------------------------------------------------ health inspector

    private boolean startInspector(long now) {
        if (inspector != null) {
            return false;
        }
        BlockPos entrance = session.layout().entrance();
        AABB dining = session.layout().diningArea();
        ServerLevel level = session.level();
        if (entrance == null || dining == null || !level.hasChunkAt(entrance)) {
            return false;
        }
        ChefVillager ins = ModEntities.CHEF_VILLAGER.get().create(level);
        if (ins == null) {
            return false;
        }
        ins.setInspector(true);
        ins.setCustomName(Component.literal("Inspector").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD));
        ins.setCustomNameVisible(true);
        ins.setWorkArea(dining);
        ins.moveTo(entrance.getX() + 0.5, entrance.getY(), entrance.getZ() + 0.5, 0.0F, 0.0F);
        level.addFreshEntity(ins);
        inspector = ins.getUUID();
        inspectorEnd = now + INSPECTOR_TICKS;
        inspectorFound = 0;
        inspectorPenalty = 0;
        noticed.clear();
        inspections++;
        session.announce(Component.literal("HEALTH INSPECTOR!").withStyle(ChatFormatting.YELLOW),
                Component.literal("Clean every mess near the inspector for 60 seconds"), 0xE8D33A,
                SoundEvents.VILLAGER_NO, 0.8F);
        note("event INSPECTOR started");
        return true;
    }

    private void tickInspector(long now) {
        if (inspector == null) {
            return;
        }
        ServerLevel level = session.level();
        net.minecraft.world.entity.Entity e = level.getEntity(inspector);
        if (e != null && now < inspectorEnd) {
            for (BlockPos pos : new ArrayList<>(session.messes().keySet())) {
                if (noticed.contains(pos) || !nearInspector(pos)) {
                    continue;
                }
                noticed.add(pos);
                inspectorFound++;
                inspectorMessesFound++;
                inspectorPenalty += INSPECTOR_MESS_PENALTY;
                session.addBonus(-INSPECTOR_MESS_PENALTY);
                for (TableRuntime t : session.tables()) {
                    if (t.group() != null && t.hasActiveGroup()) {
                        double dx = t.center().x - e.getX();
                        double dz = t.center().z - e.getZ();
                        if (dx * dx + dz * dz <= 8.0 * 8.0) {
                            t.group().satisfaction().add(INSPECTOR_SATISFACTION);
                        }
                    }
                }
                level.sendParticles(ParticleTypes.ANGRY_VILLAGER, e.getX(), e.getY() + 2.2, e.getZ(), 3, 0.3, 0.2, 0.3,
                        0.0);
                level.playSound(null, e.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 1.0F);
                session.broadcastActionbar(Component.literal("The inspector found a mess! -" + INSPECTOR_MESS_PENALTY)
                        .withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
                note("inspector found a mess at " + pos.toShortString() + " (-" + INSPECTOR_MESS_PENALTY + ")");
            }
        }
        if (e == null || now >= inspectorEnd) {
            if (inspectorFound == 0 && e != null) {
                inspectorCleanPasses++;
                session.addBonus(INSPECTOR_BONUS);
                session.broadcastActionbar(Component.literal("Clean pass! The inspector is impressed. +"
                        + INSPECTOR_BONUS).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD));
                level.playSound(null, e.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
                note("inspector clean pass (+" + INSPECTOR_BONUS + ")");
            } else if (e != null) {
                session.broadcastActionbar(Component.literal("The inspector found " + inspectorFound + " mess"
                        + (inspectorFound == 1 ? "" : "es") + ": -" + inspectorPenalty).withStyle(ChatFormatting.RED));
                note("inspector left: found " + inspectorFound + " messes (-" + inspectorPenalty + ")");
            }
            if (e != null) {
                level.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + 1.0, e.getZ(), 10, 0.3, 0.5, 0.3, 0.02);
                e.discard();
            }
            inspector = null;
        }
    }

    // ------------------------------------------------------------------ spill storm

    private boolean startStorm(long now) {
        if (stormActive()) {
            return false;
        }
        stormUntil = now + STORM_TICKS;
        storms++;
        session.announce(Component.literal("SPILL STORM!").withStyle(ChatFormatting.AQUA),
                Component.literal("Guests are spilling everything for 30 seconds - keep mopping"), 0x4FB8E8,
                SoundEvents.LIGHTNING_BOLT_THUNDER, 1.4F);
        note("event SPILL STORM started");
        return true;
    }

    // ------------------------------------------------------------------ end

    /** Game over: pending events are dropped (no penalties after the final bell). */
    public void finish() {
        schedule.clear();
        rushSpawnTicks.clear();
        bOrder = null;
    }

    /** Removes everything the events spawned (the inspector). Idempotent. */
    public void cleanup() {
        if (inspector != null) {
            net.minecraft.world.entity.Entity e = session.level().getEntity(inspector);
            if (e != null) {
                e.discard();
            }
            inspector = null;
        }
        stormUntil = 0;
        notes.clear();
        bOrder = null;
    }
}
