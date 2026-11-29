package com.mikiya.shabu.client.audio;

import com.mikiya.shabu.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

/**
 * Client-only audio helpers: the restaurant ambience loop (faded in/out), the ticket tension pulse and UI stings.
 * CLIENT ONLY: only referenced from the client HUD / screens.
 */
public final class ClientAudio {
    /** Volume of the ambience loop at full fade-in (it is meant to sit under the game sounds). */
    public static final float AMBIENCE_VOLUME = 0.38F;

    @Nullable
    private static AmbienceInstance ambience;
    private static int tensionCooldown;

    private ClientAudio() {
    }

    /** Looping, non-positional ambience that fades towards a target volume and removes itself at zero. */
    private static final class AmbienceInstance extends AbstractSoundInstance implements TickableSoundInstance {
        private float target;
        private boolean stopped;

        AmbienceInstance() {
            super(ModSounds.RESTAURANT_AMBIENCE.get(), SoundSource.AMBIENT, RandomSource.create());
            this.looping = true;
            this.delay = 0;
            this.volume = 0.0001F;
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
        }

        @Override
        public boolean isStopped() {
            return stopped;
        }

        @Override
        public void tick() {
            float step = 0.012F;
            if (volume < target) {
                volume = Math.min(target, volume + step);
            } else if (volume > target) {
                volume = Math.max(target, volume - step * 2.5F);
            }
            if (target <= 0F && volume <= 0.002F) {
                stopped = true;
            }
        }

        void setTarget(float t) {
            target = t;
        }

        float currentVolume() {
            return volume;
        }
    }

    /**
     * Called every client tick.
     *
     * @param inside whether a shift is active and the local player is inside the restaurant
     */
    public static void tick(boolean inside) {
        Minecraft mc = Minecraft.getInstance();
        if (ambience != null && ambience.isStopped()) {
            ambience = null;
        }
        if (inside && mc.player != null) {
            if (ambience == null) {
                ambience = new AmbienceInstance();
                mc.getSoundManager().play(ambience);
            }
            ambience.setTarget(AMBIENCE_VOLUME);
        } else if (ambience != null) {
            ambience.setTarget(0F);
        }
        if (tensionCooldown > 0) {
            tensionCooldown--;
        }
    }

    /** Stops everything immediately (shift cleared, disconnect). */
    public static void stopAll() {
        if (ambience != null) {
            ambience.setTarget(0F);
        }
    }

    /**
     * Subtle pulse while several tickets are about to expire; throttled to once per {@code intervalTicks}.
     *
     * @param urgency 0..1, scales the volume
     */
    public static void tension(int intervalTicks, float urgency) {
        if (tensionCooldown > 0) {
            return;
        }
        tensionCooldown = Math.max(8, intervalTicks);
        play(ModSounds.TENSION_PULSE.get(), 0.18F + 0.22F * Mth.clamp(urgency, 0F, 1F), 1.0F);
    }

    /** Star threshold reached (index 0..2) or shown on the results screen. */
    public static void star(int index) {
        SoundEvent e = switch (Mth.clamp(index, 0, 2)) {
            case 0 -> ModSounds.STAR_1.get();
            case 1 -> ModSounds.STAR_2.get();
            default -> ModSounds.STAR_3.get();
        };
        play(e, 0.9F, 1.0F);
    }

    public static void uiClick() {
        play(ModSounds.UI_CLICK.get(), 0.7F, 1.0F);
    }

    public static void uiError() {
        play(ModSounds.UI_ERROR.get(), 0.8F, 1.0F);
    }

    public static void play(SoundEvent event, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event, pitch, volume));
    }
}
