package com.mikiya.shabu.game;

import java.util.Collection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * Semantic sound cues for the mini-game. Gameplay code only ever calls these methods, never raw
 * {@link SoundEvents}, so the audio pass can swap in custom sounds in one place.
 *
 * <p>The current mapping is a vanilla-sound fallback. The audio/UI work replaces {@link #event(Cue)}
 * with the mod's own registered sound events (assets/mikiya/sounds.json).
 */
public final class Sfx {
    private Sfx() {
    }

    public enum Cue {
        // service loop
        ORDER_UP, TICKET_NEW, TICKET_WARNING, TICKET_EXPIRED, POS_BEEP, HOST_BELL, SEATED,
        PLATE_PICKUP, PLATE_PUTDOWN, PLATE_BREAK, DISH_RETURN, DELIVERED, WRONG, CHECK_REQUEST, CHECK_PAID,
        // money / combo
        TIP, COMBO_UP, COMBO_LOST,
        // customers / messes
        SPILL, MESS_CLEANED, UPSET, WALKOUT, LOST_FOUND,
        // events
        RUSH_HOUR, VIP, BIRTHDAY, INSPECTOR, SPILL_STORM,
        // shift flow
        COUNTDOWN_TICK, SHIFT_START, LAST_MINUTE, FINAL_COUNTDOWN, SHIFT_END, STAR_1, STAR_2, STAR_3
    }

    /** Positional sound in the world (heard by everyone nearby). */
    public static void play(ServerLevel level, BlockPos pos, Cue cue) {
        play(level, pos, cue, 1.0F, 1.0F);
    }

    public static void play(ServerLevel level, BlockPos pos, Cue cue, float volume, float pitch) {
        level.playSound(null, pos, event(cue), SoundSource.BLOCKS, volume, pitch);
    }

    /** Non-positional cue for one player only (UI feedback). */
    public static void playTo(ServerPlayer player, Cue cue) {
        playTo(player, cue, 1.0F, 1.0F);
    }

    public static void playTo(ServerPlayer player, Cue cue, float volume, float pitch) {
        player.playNotifySound(event(cue), SoundSource.MASTER, volume, pitch);
    }

    /** Non-positional cue for every listed player (team-wide announcements). */
    public static void playToAll(Collection<ServerPlayer> players, Cue cue) {
        for (ServerPlayer p : players) {
            playTo(p, cue);
        }
    }

    /** Vanilla fallback mapping; replaced by registered mod sounds in the audio pass. */
    public static SoundEvent event(Cue cue) {
        return switch (cue) {
            case ORDER_UP, HOST_BELL -> SoundEvents.BELL_BLOCK;
            case TICKET_NEW, POS_BEEP, COUNTDOWN_TICK -> SoundEvents.NOTE_BLOCK_HAT.value();
            case TICKET_WARNING, FINAL_COUNTDOWN -> SoundEvents.NOTE_BLOCK_PLING.value();
            case TICKET_EXPIRED, WRONG, COMBO_LOST -> SoundEvents.NOTE_BLOCK_BASS.value();
            case SEATED, LOST_FOUND -> SoundEvents.VILLAGER_YES;
            case PLATE_PICKUP, PLATE_PUTDOWN, DISH_RETURN -> SoundEvents.ITEM_FRAME_ADD_ITEM;
            case PLATE_BREAK -> SoundEvents.GLASS_BREAK;
            case DELIVERED, CHECK_PAID, TIP -> SoundEvents.EXPERIENCE_ORB_PICKUP;
            case CHECK_REQUEST -> SoundEvents.VILLAGER_AMBIENT;
            case COMBO_UP, STAR_1, STAR_2, STAR_3 -> SoundEvents.PLAYER_LEVELUP;
            case SPILL -> SoundEvents.BUCKET_EMPTY;
            case MESS_CLEANED -> SoundEvents.BRUSH_GENERIC;
            case UPSET, WALKOUT -> SoundEvents.VILLAGER_NO;
            case RUSH_HOUR, LAST_MINUTE -> SoundEvents.RAID_HORN.value();
            case VIP, BIRTHDAY, SHIFT_START, SHIFT_END -> SoundEvents.NOTE_BLOCK_CHIME.value();
            case INSPECTOR -> SoundEvents.VILLAGER_WORK_CARTOGRAPHER;
            case SPILL_STORM -> SoundEvents.WEATHER_RAIN;
        };
    }
}
