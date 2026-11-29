#!/usr/bin/env python3
"""Synthesizes all Mikiya Shabu Rush sound effects (stdlib + ffmpeg only).

Usage: python3 tools/generate_sounds.py [name ...]

Every sound is built from simple additive/subtractive synthesis (decaying partials, ADSR, filtered noise,
a small Schroeder reverb), mixed to mono 44.1 kHz, peak-normalised, faded at both ends (no clicks) and
converted to OGG Vorbis with ffmpeg into common/src/main/resources/assets/mikiya/sounds/.
Output is deterministic (seeded). All melodies are original.
"""
import math
import os
import random
import struct
import subprocess
import sys
import tempfile
import wave

SR = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "common", "src", "main", "resources",
                   "assets", "mikiya", "sounds")
TAU = 2 * math.pi


# ------------------------------------------------------------------ basics
def n(sec):
    return int(sec * SR)


def midi(m):
    return 440.0 * 2 ** ((m - 69) / 12.0)


def mix(dst, src, at=0.0, gain=1.0):
    o = n(at)
    if len(dst) < o + len(src):
        dst.extend([0.0] * (o + len(src) - len(dst)))
    for i, v in enumerate(src):
        dst[o + i] += v * gain
    return dst


def scale(sig, g):
    return [v * g for v in sig]


def fade(sig, fin=0.002, fout=0.015):
    a, b = n(fin), n(fout)
    L = len(sig)
    for i in range(min(a, L)):
        sig[i] *= i / a
    for i in range(min(b, L)):
        sig[L - 1 - i] *= i / b
    return sig


def adsr(L, a, d, s, r):
    """Envelope of L samples: attack a s, decay d s to level s, release r s at the end."""
    A, D, R = max(1, n(a)), max(1, n(d)), max(1, n(r))
    env = []
    for i in range(L):
        if i < A:
            e = i / A
        elif i < A + D:
            e = 1 - (1 - s) * (i - A) / D
        else:
            e = s
        rem = L - i
        if rem < R:
            e *= rem / R
        env.append(e)
    return env


def apply_env(sig, env):
    return [a * b for a, b in zip(sig, env)]


def expenv(L, tau, a=0.002):
    A = max(1, n(a))
    return [min(1.0, i / A) * math.exp(-i / (SR * tau)) for i in range(L)]


class Rng:
    r = random.Random(1234)


def noise(sec, rng=None):
    r = rng or Rng.r
    return [r.uniform(-1, 1) for _ in range(n(sec))]


class Biquad:
    def __init__(self):
        self.x1 = self.x2 = self.y1 = self.y2 = 0.0
        self.b0 = self.b1 = self.b2 = self.a1 = self.a2 = 0.0

    def set(self, kind, f, q=0.707):
        f = max(20.0, min(f, SR * 0.45))
        w = TAU * f / SR
        c, s = math.cos(w), math.sin(w)
        al = s / (2 * q)
        if kind == "lp":
            b0, b1, b2 = (1 - c) / 2, 1 - c, (1 - c) / 2
        elif kind == "hp":
            b0, b1, b2 = (1 + c) / 2, -(1 + c), (1 + c) / 2
        else:  # bp (constant 0 dB peak)
            b0, b1, b2 = al, 0.0, -al
        a0 = 1 + al
        self.b0, self.b1, self.b2 = b0 / a0, b1 / a0, b2 / a0
        self.a1, self.a2 = -2 * c / a0, (1 - al) / a0
        return self

    def run(self, v):
        y = self.b0 * v + self.b1 * self.x1 + self.b2 * self.x2 - self.a1 * self.y1 - self.a2 * self.y2
        self.x2, self.x1 = self.x1, v
        self.y2, self.y1 = self.y1, y
        return y


def filt(sig, kind, f, q=0.707):
    bq = Biquad().set(kind, f, q)
    return [bq.run(v) for v in sig]


def sweep_filt(sig, kind, f0, f1, q=1.0, block=48):
    """Filter whose cutoff moves linearly from f0 to f1 over the signal."""
    bq = Biquad()
    L = len(sig)
    out = []
    for i, v in enumerate(sig):
        if i % block == 0:
            bq.set(kind, f0 + (f1 - f0) * i / max(1, L - 1), q)
        out.append(bq.run(v))
    return out


def tone(f, sec, partials=((1, 1.0, 0.5),), detune=0.0, attack=0.002, phase=0.0):
    """Sum of exponentially decaying sine partials: (ratio, amp, decay-time-constant seconds)."""
    L = n(sec)
    out = [0.0] * L
    A = max(1, n(attack))
    for ratio, amp, dec in partials:
        fr = f * ratio
        if fr > SR * 0.45:
            continue
        for k, det in enumerate((0.0, detune) if detune else (0.0,)):
            w = TAU * fr * (1 + det) / SR
            ph = phase + k
            g = amp * (0.5 if detune else 1.0)
            for i in range(L):
                a = i / A if i < A else 1.0
                out[i] += g * a * math.exp(-i / (SR * dec)) * math.sin(w * i + ph)
    return out


def sine_sweep(f0, f1, sec):
    L = n(sec)
    ph = 0.0
    out = []
    for i in range(L):
        t = i / max(1, L - 1)
        f = f0 * (f1 / f0) ** t
        ph += TAU * f / SR
        out.append(math.sin(ph))
    return out


def saw_sweep(f0, f1, sec, detunes=(0.0,), vib=0.0, vibf=5.5):
    L = n(sec)
    out = [0.0] * L
    for det in detunes:
        ph = random.Random(7).random()
        for i in range(L):
            t = i / max(1, L - 1)
            f = (f0 + (f1 - f0) * t) * (1 + det) * (1 + vib * math.sin(TAU * vibf * i / SR))
            ph = (ph + f / SR) % 1.0
            out[i] += (2 * ph - 1) / len(detunes)
    return out


def square_sweep(f0, f1, sec, duty=0.5):
    L = n(sec)
    ph = 0.0
    out = []
    for i in range(L):
        t = i / max(1, L - 1)
        f = f0 + (f1 - f0) * t
        ph = (ph + f / SR) % 1.0
        out.append(1.0 if ph < duty else -1.0)
    return out


def reverb(sig, wet=0.25, size=1.0, tail=0.6, damp=0.35):
    """Small Schroeder reverb (4 damped combs + 2 allpasses), tail seconds appended."""
    src = list(sig) + [0.0] * n(tail)
    L = len(src)
    out = [0.0] * L
    for d_ms, fb in ((29.7, 0.77), (37.1, 0.75), (41.1, 0.73), (43.7, 0.71)):
        d = max(1, int(SR * d_ms * size / 1000))
        buf = [0.0] * d
        idx = 0
        lp = 0.0
        for i in range(L):
            y = buf[idx]
            lp = y * (1 - damp) + lp * damp
            buf[idx] = src[i] + lp * fb
            idx = (idx + 1) % d
            out[i] += y * 0.25
    for d_ms, g in ((5.0, 0.7), (1.7, 0.7)):
        d = max(1, int(SR * d_ms / 1000))
        buf = [0.0] * d
        idx = 0
        for i in range(L):
            x = out[i]
            y = buf[idx]
            buf[idx] = x + y * g
            out[i] = y - x * g
            idx = (idx + 1) % d
    return [s + o * wet for s, o in zip(src, out)]


def saturate(sig, drive=2.0):
    return [math.tanh(v * drive) / math.tanh(drive) for v in sig]


def finalize(sig, peak_db=-3.0):
    pk = max(1e-9, max(abs(v) for v in sig))
    g = (10 ** (peak_db / 20)) / pk
    return fade([v * g for v in sig])


# ------------------------------------------------------------------ building blocks
BELL = ((1, 1.0, 1.4), (2.76, 0.6, 0.9), (5.40, 0.35, 0.5), (8.93, 0.15, 0.28))
SOFTBELL = ((1, 1.0, 0.7), (2.0, 0.35, 0.45), (3.0, 0.15, 0.3), (4.2, 0.07, 0.2))


def click(sec=0.006, f=3500, q=1.0, rng=None):
    return filt(noise(sec, rng), "bp", f, q)


def clink(f, rng, dur=0.35, amp=1.0, hard=1.0):
    """Ceramic/porcelain clink: bright noise burst plus resonant inharmonic partials."""
    parts = ((1, 1.0, 0.060), (1.59, 0.7, 0.045), (2.14, 0.5, 0.035), (2.65, 0.35, 0.025), (3.5, 0.2, 0.015))
    s = tone(f, dur, parts, detune=0.003)
    b = scale(filt(noise(0.012, rng), "hp", 2500), 0.9 * hard)
    mix(s, b, 0.0)
    return scale(s, amp)


def pluck(f, sec=0.8, bright=1.0):
    return tone(f, sec, ((1, 1.0, 0.45), (2, 0.5 * bright, 0.25), (3, 0.25 * bright, 0.15), (4, 0.1 * bright, 0.08)),
                detune=0.002, attack=0.004)


def marimba(f, sec=0.6):
    return tone(f, sec, ((1, 1.0, 0.22), (3.93, 0.35, 0.05), (9.2, 0.1, 0.02)), attack=0.002)


def sparkle(rng, count, start, span, fmin=3200, fmax=7200, amp=0.25, rising=True):
    out = []
    for i in range(count):
        t = start + span * i / max(1, count - 1) + rng.uniform(0, span / (count * 2))
        f = fmin + (fmax - fmin) * (i / max(1, count - 1) if rising else rng.random())
        mix(out, tone(f, 0.35, ((1, 1.0, 0.09), (2.0, 0.3, 0.05))), t, amp * rng.uniform(0.6, 1.0))
    return out


def coins(rng, count, start, span, amp=0.5):
    out = []
    for i in range(count):
        t = start + rng.uniform(0, span)
        f = rng.uniform(4200, 7800)
        mix(out, tone(f, 0.3, ((1, 1.0, 0.07), (1.5, 0.6, 0.05), (2.32, 0.4, 0.03))), t, amp * rng.uniform(0.4, 1.0))
    return out


def whistle(sec, f0, f1, rng, trill=38.0):
    L = n(sec)
    ph = 0.0
    out = []
    env = adsr(L, 0.02, 0.05, 0.85, 0.08)
    br = filt(noise(sec, rng), "bp", 3000, 2.0)
    for i in range(L):
        t = i / max(1, L - 1)
        f = f0 + (f1 - f0) * t
        ph += TAU * f / SR
        am = 0.75 + 0.25 * math.sin(TAU * trill * i / SR)
        out.append((math.sin(ph) * am * 0.8 + br[i] * 0.35) * env[i])
    return out


def tick(f, rng, hard=1.0, dur=0.06):
    c = apply_env(filt(noise(0.006, rng), "bp", f * 2, 1.5), expenv(n(0.006), 0.0015, 0.0003))
    t = apply_env(tone(f, dur, ((1, 1, 0.012), (2.3, 0.3, 0.008))), expenv(n(dur), 0.012, 0.0005))
    out = list(t)
    mix(out, c, 0, 0.8 * hard)
    return out


# ------------------------------------------------------------------ sounds
def s_order_up(r):
    s = tone(1760, 2.0, BELL, detune=0.0025, attack=0.001)
    mix(s, scale(click(0.004, 5000, 1.0, r), 0.6), 0)
    mix(s, tone(1760, 1.2, BELL, detune=0.002), 0.17, 0.55)
    return finalize(reverb(s, 0.22, 0.9, 0.5))


def s_host_bell(r):
    s = tone(2637, 1.5, ((1, 1.0, 0.9), (2.4, 0.5, 0.5), (4.1, 0.3, 0.3), (6.3, 0.12, 0.15)), detune=0.006,
             attack=0.001)
    mix(s, scale(click(0.003, 6000, 1.0, r), 0.7), 0)
    return finalize(reverb(s, 0.15, 0.7, 0.3))


def s_ticket_new(r):
    s = []
    t = 0.0
    while t < 0.42:
        f = r.uniform(2200, 3200)
        b = filt(noise(0.011, r), "bp", f, 1.5)
        b = apply_env(b, expenv(len(b), 0.004, 0.0005))
        mix(s, b, t, r.uniform(0.55, 1.0))
        t += 1 / r.uniform(40, 48)
    mix(s, scale(tone(70, 0.4, ((1, 1, 0.3),)), 0.12), 0)
    be = tone(1760, 0.09, ((1, 1.0, 0.5), (3, 0.15, 0.3)), attack=0.004)
    mix(s, apply_env(be, adsr(len(be), 0.004, 0.02, 0.8, 0.03)), 0.46, 0.8)
    return finalize(s)


def s_ticket_warning(r):
    s = []
    for t in (0.0, 0.16):
        b = tone(988, 0.1, ((1, 1.0, 5), (2, 0.2, 5)))
        mix(s, apply_env(b, adsr(len(b), 0.006, 0.02, 0.8, 0.04)), t)
    return finalize(reverb(s, 0.12, 0.5, 0.2))


def s_ticket_expired(r):
    L = 0.7
    a = saw_sweep(220, 110, L, detunes=(0.0, 0.007), vib=0.02, vibf=9)
    a = sweep_filt(a, "lp", 1800, 400, 1.0)
    am = [0.7 + 0.3 * math.sin(TAU * 22 * i / SR) for i in range(len(a))]
    a = apply_env([x * y for x, y in zip(a, am)], adsr(len(a), 0.01, 0.1, 0.8, 0.2))
    return finalize(saturate(a, 1.6))


def s_pos_beep(r):
    s = []
    for t, f in ((0.0, 1318.5), (0.075, 1760.0)):
        b = tone(f, 0.085, ((1, 1.0, 5), (3, 0.2, 5), (5, 0.06, 5)))
        mix(s, apply_env(b, adsr(len(b), 0.003, 0.01, 0.85, 0.02)), t)
    return finalize(s)


def s_seated(r):
    s = []
    for i, m in enumerate((60, 64, 67, 74)):
        mix(s, pluck(midi(m), 1.0), i * 0.045, 0.8)
    return finalize(reverb(s, 0.28, 1.0, 0.6))


def plate_variant(kind, seed):
    rr = random.Random(100 + seed + (50 if kind == "put" else 0))
    f = rr.uniform(2900, 4300)
    s = clink(f, rr, 0.3, 1.0)
    if kind == "pick":
        sc = filt(noise(0.09, rr), "bp", 5200, 1.2)
        mix(s, apply_env(sc, adsr(len(sc), 0.03, 0.02, 0.5, 0.04)), 0.0, 0.22)
        mix(s, clink(f * 1.21, rr, 0.2, 0.35), 0.06)
    else:
        th = apply_env(tone(150, 0.12, ((1, 1.0, 0.03),)), expenv(n(0.12), 0.03))
        mix(s, th, 0.0, 0.55)
        mix(s, clink(f * 0.93, rr, 0.22, 0.5), 0.045)
    return finalize(reverb(s, 0.1, 0.5, 0.15))


def s_plate_break(r):
    s = []
    big = filt(noise(0.05, r), "hp", 1500)
    mix(s, apply_env(big, expenv(len(big), 0.012, 0.0005)), 0, 1.0)
    mix(s, apply_env(sine_sweep(260, 90, 0.12), expenv(n(0.12), 0.04)), 0, 0.7)
    for k in range(34):
        t = 0.01 + (r.random() ** 1.7) * 0.75
        f = r.uniform(2000, 9500)
        mix(s, tone(f, 0.25, ((1, 1, 0.03), (1.7, 0.6, 0.02), (2.9, 0.4, 0.012), (4.3, 0.2, 0.008))), t,
            r.uniform(0.15, 0.55) * (1 - t / 1.0))
        if k % 3 == 0:
            ns = filt(noise(0.015, r), "hp", 3500)
            mix(s, apply_env(ns, expenv(len(ns), 0.004, 0.0005)), t, 0.4)
    return finalize(reverb(s, 0.2, 0.7, 0.4))


def s_dish_return(r):
    s = []
    for k in range(9):
        t = r.uniform(0.0, 0.75) * (0.4 + 0.6 * (k / 8))
        mix(s, clink(r.uniform(2400, 4200), r, 0.28, r.uniform(0.35, 0.9)), t)
        if k % 3 == 0:
            mix(s, apply_env(tone(r.uniform(120, 200), 0.1, ((1, 1, 0.03),)), expenv(n(0.1), 0.03)), t, 0.4)
    sl = filt(noise(0.5, r), "bp", 900, 0.8)
    mix(s, apply_env(sl, adsr(len(sl), 0.05, 0.15, 0.3, 0.2)), 0.0, 0.15)
    return finalize(reverb(s, 0.18, 0.7, 0.3))


def s_delivered(r):
    s = []
    mix(s, tone(midi(72), 1.3, SOFTBELL, detune=0.002, attack=0.004), 0.0, 0.8)
    mix(s, tone(midi(76), 1.3, SOFTBELL, detune=0.002, attack=0.004), 0.09, 0.8)
    mix(s, tone(midi(79), 1.4, SOFTBELL, detune=0.002, attack=0.004), 0.18, 0.55)
    return finalize(reverb(s, 0.3, 1.0, 0.7))


def s_wrong(r):
    L = 0.32
    b = sine_sweep(230, 120, L)
    b = apply_env(b, expenv(len(b), 0.12, 0.003))
    buzz = sweep_filt(square_sweep(110, 90, L), "lp", 700, 300, 0.8)
    s = [x * 0.8 + y * 0.35 * e for x, y, e in zip(b, buzz, expenv(len(b), 0.1, 0.003))]
    mix(s, scale(click(0.008, 1800, 0.8, r), 0.5), 0)
    return finalize(saturate(s, 1.3))


def s_check_request(r):
    s = []
    for t in (0.0, 0.07):
        c = click(0.004, 3800, 3.0, r)
        mix(s, apply_env(c, expenv(len(c), 0.002, 0.0003)), t, 0.8)
        mix(s, scale(tone(1900, 0.03, ((1, 1, 0.01),)), 0.3), t)
    mix(s, tone(midi(88), 0.8, SOFTBELL, attack=0.003), 0.17, 0.6)
    mix(s, tone(midi(93), 0.9, SOFTBELL, attack=0.003), 0.30, 0.55)
    return finalize(reverb(s, 0.2, 0.8, 0.4))


def s_check_paid(r, variant=0):
    rr = random.Random(500 + variant)
    s = []
    mix(s, apply_env(filt(noise(0.04, rr), "bp", 1500, 1.0), expenv(n(0.04), 0.01, 0.0005)), 0, 0.9)
    mix(s, apply_env(tone(140, 0.12, ((1, 1, 0.04),)), expenv(n(0.12), 0.04)), 0, 0.7)
    f = 2093 * (1.0 if variant == 0 else 1.122)
    mix(s, tone(f, 1.3, BELL, detune=0.003, attack=0.001), 0.07, 0.9)
    mix(s, coins(rr, 8, 0.2, 0.55, 0.45), 0)
    return finalize(reverb(s, 0.2, 0.7, 0.5))


def s_tip(r, variant=0):
    rr = random.Random(700 + variant)
    s = coins(rr, 6, 0.0, 0.35, 0.6)
    f = (3136, 3520)[variant]
    mix(s, tone(f, 0.7, ((1, 1.0, 0.3), (2.76, 0.3, 0.12), (5.4, 0.12, 0.05))), 0.02, 0.7)
    return finalize(reverb(s, 0.12, 0.5, 0.25))


def s_combo_up(r):
    s = []
    for i, m in enumerate((72, 76, 79, 84)):
        mix(s, marimba(midi(m), 0.5), i * 0.065, 0.9)
        mix(s, tone(midi(m + 12), 0.3, ((1, 0.3, 0.1),)), i * 0.065, 0.5)
    mix(s, sparkle(r, 4, 0.2, 0.2, 5000, 8000, 0.15), 0)
    return finalize(reverb(s, 0.2, 0.6, 0.4))


def s_combo_lost(r):
    L = 0.75
    a = saw_sweep(330, 120, L, detunes=(0.0, 0.006), vib=0.03, vibf=6)
    a = sweep_filt(a, "lp", 2400, 350, 2.5)
    a = apply_env(a, adsr(len(a), 0.02, 0.1, 0.75, 0.25))
    return finalize(a)


def s_spill(r):
    s = []
    ns = noise(0.22, r)
    ns = sweep_filt(ns, "bp", 2000, 450, 1.2)
    mix(s, apply_env(ns, expenv(len(ns), 0.06, 0.002)), 0, 1.0)
    bl = apply_env(sine_sweep(280, 900, 0.07), adsr(n(0.07), 0.004, 0.02, 0.6, 0.03))
    mix(s, bl, 0.05, 0.5)
    mix(s, apply_env(sine_sweep(180, 70, 0.15), expenv(n(0.15), 0.05)), 0, 0.6)
    for k in range(4):
        mix(s, apply_env(sine_sweep(r.uniform(500, 900), r.uniform(1200, 1800), 0.04), expenv(n(0.04), 0.015)),
            r.uniform(0.15, 0.4), 0.18)
    return finalize(reverb(s, 0.1, 0.5, 0.2))


def s_mess_cleaned(r):
    ns = noise(0.4, r)
    ns = sweep_filt(ns, "bp", 700, 6500, 1.5)
    s = apply_env(ns, adsr(len(ns), 0.1, 0.1, 0.4, 0.15))
    s = scale(s, 0.7)
    mix(s, sparkle(r, 6, 0.1, 0.4, 3500, 7500, 0.3), 0)
    return finalize(reverb(s, 0.2, 0.7, 0.4))


def s_upset(r):
    s = []
    for t, f0, f1, dur in ((0.0, 118, 98, 0.32), (0.34, 105, 78, 0.5)):
        L = n(dur)
        ph = 0.0
        src = []
        for i in range(L):
            f = f0 + (f1 - f0) * i / L
            f *= 1 + 0.012 * math.sin(TAU * 5 * i / SR) + r.uniform(-0.004, 0.004)
            ph = (ph + f / SR) % 1.0
            src.append(2 * ph - 1)
        f1b, f2b = Biquad(), Biquad()
        out = []
        for i, v in enumerate(src):
            if i % 48 == 0:
                tt = i / L
                f1b.set("bp", 480 - 130 * tt, 4.0)
                f2b.set("bp", 1050 - 250 * tt, 4.0)
            out.append(f1b.run(v) * 1.0 + f2b.run(v) * 0.6)
        out = apply_env(out, adsr(L, 0.04, 0.06, 0.8, 0.15))
        out = [o + 0.05 * x for o, x in zip(out, filt(noise(dur, r), "lp", 500))]
        mix(s, out, t)
    return finalize(s)


def s_walkout(r):
    s = []
    mix(s, tone(midi(88), 1.0, BELL, attack=0.001), 0.0, 0.5)
    mix(s, tone(midi(84), 1.2, BELL, attack=0.001), 0.28, 0.5)
    for t, m in ((0.75, 69), (1.05, 65)):
        b = tone(midi(m), 0.6, ((1, 1.0, 0.35), (2, 0.25, 0.2), (3, 0.08, 0.1)), detune=0.004, attack=0.01)
        mix(s, b, t, 0.7)
    return finalize(reverb(s, 0.22, 0.9, 0.6))


def s_lost_found(r):
    s = []
    mix(s, marimba(midi(79), 0.5), 0.0, 0.9)
    mix(s, marimba(midi(84), 0.7), 0.12, 1.0)
    mix(s, sparkle(r, 3, 0.15, 0.15, 5000, 7000, 0.12), 0)
    return finalize(reverb(s, 0.2, 0.6, 0.4))


def s_rush_hour(r):
    s = []
    for k in range(3):
        for f in (554, 415):
            seg = square_sweep(f, f, 0.24, 0.4)
            seg = sweep_filt(seg, "lp", 3200, 3200, 0.9)
            seg = apply_env(seg, adsr(len(seg), 0.008, 0.02, 0.9, 0.02))
            mix(s, seg, k * 0.5 + (0.0 if f == 554 else 0.25))
    return finalize(saturate(s, 1.8))


def s_vip(r):
    s = []
    notes = ((67, 0.0, 0.16), (72, 0.17, 0.16), (76, 0.34, 0.16), (79, 0.51, 1.0))
    for m, t, d in notes:
        f = midi(m)
        a = saw_sweep(f, f, d + 0.25, detunes=(-0.006, 0.0, 0.006))
        a = sweep_filt(a, "lp", 900, 3200, 1.2)
        a = apply_env(a, adsr(len(a), 0.03, 0.08, 0.8, 0.2))
        mix(s, a, t, 0.8)
        if m == 79:
            for mm in (72, 76):
                b = saw_sweep(midi(mm), midi(mm), d + 0.25, detunes=(-0.005, 0.005))
                b = sweep_filt(b, "lp", 800, 2400, 1.0)
                mix(s, apply_env(b, adsr(len(b), 0.04, 0.1, 0.7, 0.25)), t, 0.35)
    return finalize(reverb(s, 0.22, 0.9, 0.6))


def s_birthday(r):
    """Original 'party' bar: C D E G E G A C, marimba lead, bell doubling, shaker on the off-beats."""
    s = []
    eighth = 0.2
    melody = (72, 74, 76, 79, 76, 79, 81, 84)
    for i, m in enumerate(melody):
        t = i * eighth
        d = 0.9 if i == 7 else 0.35
        mix(s, marimba(midi(m), d + 0.2), t, 0.9)
        mix(s, tone(midi(m + 12), d, ((1, 0.35, 0.18), (2.76, 0.1, 0.08))), t, 0.5)
        sh = filt(noise(0.05, r), "hp", 6000)
        mix(s, apply_env(sh, expenv(len(sh), 0.015, 0.003)), t + eighth / 2, 0.22)
    for t, m in ((0.0, 48), (0.8, 55)):
        mix(s, tone(midi(m), 0.7, ((1, 1.0, 0.3), (2, 0.3, 0.15))), t, 0.45)
    mix(s, sparkle(r, 8, 1.4, 0.5, 4000, 8000, 0.15), 0)
    return finalize(reverb(s, 0.22, 0.9, 0.7))


def s_inspector(r):
    s = whistle(0.55, 2750, 2650, r)
    for t in (0.75, 0.95):
        ck = filt(noise(0.02, r), "bp", 1300, 1.2)
        mix(s, apply_env(ck, expenv(len(ck), 0.005, 0.0005)), t, 0.9)
        mix(s, apply_env(tone(520, 0.06, ((1, 1, 0.02),)), expenv(n(0.06), 0.02)), t, 0.6)
    return finalize(reverb(s, 0.1, 0.5, 0.25))


def s_spill_storm(r):
    L = 2.3
    ns = noise(L, r)
    ns = filt(ns, "hp", 1800)
    ns = filt(ns, "lp", 9000)
    s = apply_env(ns, adsr(len(ns), 0.7, 0.3, 0.6, 0.7))
    s = scale(s, 0.5)
    sp = sweep_filt(noise(0.35, r), "bp", 1800, 500, 1.0)
    mix(s, apply_env(sp, expenv(len(sp), 0.1, 0.004)), 0.0, 1.0)
    for k in range(26):
        t = r.uniform(0.15, 2.0)
        mix(s, apply_env(sine_sweep(r.uniform(1500, 3500), r.uniform(2500, 5000), 0.025), expenv(n(0.025), 0.008)),
            t, r.uniform(0.1, 0.3))
    return finalize(reverb(s, 0.18, 0.8, 0.4))


def s_countdown_tick(r):
    return finalize(tick(1050, r, 1.0, 0.08))


def s_final_countdown(r):
    s = tick(1900, r, 1.2, 0.12)
    mix(s, tone(950, 0.1, ((1, 1.0, 0.03),)), 0, 0.35)
    return finalize(s)


def s_shift_start(r):
    s = []
    gong = tone(98, 3.0, ((1, 1.0, 1.8), (1.47, 0.7, 1.3), (2.09, 0.6, 1.0), (2.56, 0.4, 0.8), (3.18, 0.35, 0.6),
                         (4.5, 0.2, 0.4), (6.1, 0.12, 0.25)), detune=0.004, attack=0.006)
    mix(s, gong, 0.0, 0.9)
    mix(s, scale(click(0.03, 900, 0.8, r), 0.6), 0)
    wh = sweep_filt(noise(1.3, r), "bp", 300, 3800, 1.3)
    mix(s, apply_env(wh, adsr(len(wh), 0.9, 0.2, 0.5, 0.2)), 0.1, 0.5)
    mix(s, tone(midi(84), 1.2, SOFTBELL), 1.35, 0.4)
    return finalize(reverb(s, 0.2, 1.0, 0.8))


def s_last_minute(r):
    s = []
    t = 0.0
    k = 0
    while t < 1.9:
        mix(s, tick(1500 if k % 2 == 0 else 1100, r, 1.0, 0.07), t, 0.85)
        t += max(0.09, 0.38 - 0.28 * (t / 1.9))
        k += 1
    return finalize(s)


def s_shift_end(r):
    s = whistle(0.75, 2600, 2200, r, 32.0)
    cl = []
    L = 2.8
    t = 0.2
    while t < L:
        x = t / L
        dens = 80 * math.sin(math.pi * min(1.0, x * 1.15)) ** 0.8 + 10
        c = filt(noise(0.012, r), "bp", r.uniform(1200, 3500), 0.9)
        mix(cl, apply_env(c, expenv(len(c), 0.003, 0.0004)), t, r.uniform(0.3, 1.0))
        t += r.expovariate(dens)
    bed = filt(noise(L, r), "bp", 2200, 0.6)
    mix(cl, apply_env(bed, adsr(len(bed), 0.5, 0.3, 0.5, 1.2)), 0.2, 0.12)
    mix(s, cl, 0.55, 0.9)
    return finalize(reverb(s, 0.12, 0.8, 0.5))


def star_sting(count, big=False):
    def f(r):
        s = []
        base = [76, 79, 84, 88, 91]
        notes = base[:count]
        step = 0.1 if not big else 0.085
        for i, m in enumerate(notes):
            mix(s, tone(midi(m), 1.0 + 0.4 * i, SOFTBELL, detune=0.002, attack=0.002), i * step, 0.8)
            mix(s, tone(midi(m + 12), 0.4, ((1, 0.3, 0.1), (2.76, 0.1, 0.05))), i * step, 0.5)
        if count >= 2:
            mix(s, sparkle(r, 6 + 3 * count, 0.05, 0.4 + 0.1 * count, 3500, 9000, 0.14), 0)
        if big:
            for m in (60, 64, 67, 72):
                ch = tone(midi(m), 2.2, ((1, 1.0, 0.9), (2, 0.3, 0.5), (3, 0.1, 0.3)), detune=0.003, attack=0.04)
                mix(s, ch, 0.4, 0.2)
        return finalize(reverb(s, 0.25 + 0.05 * count, 1.0, 0.5 + 0.3 * count))
    return f


def s_ui_click(r):
    return finalize(tick(1700, r, 0.8, 0.05), -6)


def s_ui_error(r):
    s = []
    for t in (0.0, 0.11):
        mix(s, apply_env(sine_sweep(210, 130, 0.1), expenv(n(0.1), 0.05, 0.003)), t)
    return finalize(saturate(s, 1.4), -5)


def s_tension_pulse(r):
    s = []
    mix(s, apply_env(sine_sweep(75, 48, 0.14), expenv(n(0.14), 0.05, 0.004)), 0.0, 1.0)
    mix(s, apply_env(sine_sweep(65, 42, 0.14), expenv(n(0.14), 0.05, 0.004)), 0.16, 0.75)
    return finalize(s, -8)


def s_ambience(r):
    """12 s seamless loop: crowd murmur, distant clinks, simmering. Quiet by design."""
    L = 12.0
    X = 1.0  # crossfade length
    total = n(L + X)
    out = [0.0] * total
    rr = random.Random(99)
    # crowd murmur: syllable-modulated formant-wobbling noise voices
    for v in range(5):
        base = rr.uniform(260, 520)
        src = [rr.uniform(-1, 1) for _ in range(total)]
        bq1, bq2 = Biquad(), Biquad()
        wob1, wob2 = rr.uniform(0.15, 0.4), rr.uniform(0.2, 0.5)
        ph1, ph2 = rr.uniform(0, TAU), rr.uniform(0, TAU)
        syl = rr.uniform(2.5, 4.5)
        sph = rr.uniform(0, TAU)
        gate_t = rr.uniform(0.5, 2.0)
        for i in range(total):
            tt = i / SR
            if i % 96 == 0:
                bq1.set("bp", base * (1 + 0.25 * math.sin(TAU * wob1 * tt + ph1)), 3.0)
                bq2.set("bp", base * 2.6 * (1 + 0.2 * math.sin(TAU * wob2 * tt + ph2)), 3.5)
            x = src[i]
            y = bq1.run(x) + 0.6 * bq2.run(x)
            a = 0.55 + 0.45 * math.sin(TAU * syl * tt + sph + 2.0 * math.sin(TAU * 0.3 * tt))
            g = 0.5 + 0.5 * math.sin(TAU * 0.7 / gate_t * tt + sph * 3)
            out[i] += y * a * a * (0.3 + 0.7 * g) * 0.9
    # soft simmering: low rumble + sparse bubbles
    rum = filt([rr.uniform(-1, 1) for _ in range(total)], "bp", 140, 0.8)
    for i in range(total):
        out[i] += rum[i] * 0.5
    for _ in range(int(L * 6)):
        t = rr.uniform(0, L + X - 0.1)
        f0 = rr.uniform(220, 520)
        b = apply_env(sine_sweep(f0, f0 * rr.uniform(1.8, 2.8), 0.05), adsr(n(0.05), 0.006, 0.02, 0.4, 0.02))
        mix(out, b, t, rr.uniform(0.04, 0.12) * 4)
    # distant clinks
    for _ in range(int(L * 0.7)):
        t = rr.uniform(0, L + X - 0.4)
        mix(out, clink(rr.uniform(3000, 4800), rr, 0.3, rr.uniform(0.04, 0.12) * 3, 0.4), t)
    out = out[:total]
    mx = max(abs(v) for v in out)
    out = [v / mx for v in out]
    Xn = n(X)
    res = out[:n(L)]
    for i in range(Xn):
        w = i / Xn
        res[i] = res[i] * math.sin(w * math.pi / 2) + out[n(L) + i] * math.cos(w * math.pi / 2)
    pk = max(abs(v) for v in res)
    g = 10 ** (-14 / 20) / pk
    return [v * g for v in res]  # no extra fades: it loops


SOUNDS = {
    "order_up": s_order_up,
    "host_bell": s_host_bell,
    "ticket_new": s_ticket_new,
    "ticket_warning": s_ticket_warning,
    "ticket_expired": s_ticket_expired,
    "pos_beep": s_pos_beep,
    "seated": s_seated,
    "plate_pickup1": lambda r: plate_variant("pick", 1),
    "plate_pickup2": lambda r: plate_variant("pick", 2),
    "plate_pickup3": lambda r: plate_variant("pick", 3),
    "plate_putdown1": lambda r: plate_variant("put", 1),
    "plate_putdown2": lambda r: plate_variant("put", 2),
    "plate_putdown3": lambda r: plate_variant("put", 3),
    "plate_break": s_plate_break,
    "dish_return": s_dish_return,
    "delivered": s_delivered,
    "wrong": s_wrong,
    "check_request": s_check_request,
    "check_paid1": lambda r: s_check_paid(r, 0),
    "check_paid2": lambda r: s_check_paid(r, 1),
    "tip1": lambda r: s_tip(r, 0),
    "tip2": lambda r: s_tip(r, 1),
    "combo_up": s_combo_up,
    "combo_lost": s_combo_lost,
    "spill": s_spill,
    "mess_cleaned": s_mess_cleaned,
    "upset": s_upset,
    "walkout": s_walkout,
    "lost_found": s_lost_found,
    "rush_hour": s_rush_hour,
    "vip": s_vip,
    "birthday": s_birthday,
    "inspector": s_inspector,
    "spill_storm": s_spill_storm,
    "countdown_tick": s_countdown_tick,
    "shift_start": s_shift_start,
    "last_minute": s_last_minute,
    "final_countdown": s_final_countdown,
    "shift_end": s_shift_end,
    "star_1": star_sting(2),
    "star_2": star_sting(3),
    "star_3": star_sting(5, True),
    "ui_click": s_ui_click,
    "ui_error": s_ui_error,
    "tension_pulse": s_tension_pulse,
    "restaurant_ambience": s_ambience,
}


# event name -> (files, subtitle or None, stream)
EVENTS = {
    "order_up": (["order_up"], "Order up!", False),
    "host_bell": (["host_bell"], "Host bell rings", False),
    "ticket_new": (["ticket_new"], "Ticket prints", False),
    "ticket_warning": (["ticket_warning"], "Ticket running low", False),
    "ticket_expired": (["ticket_expired"], "Ticket expired", False),
    "pos_beep": (["pos_beep"], "Register beeps", False),
    "seated": (["seated"], "Party seated", False),
    "plate_pickup": (["plate_pickup1", "plate_pickup2", "plate_pickup3"], "Plate picked up", False),
    "plate_putdown": (["plate_putdown1", "plate_putdown2", "plate_putdown3"], "Plate set down", False),
    "plate_break": (["plate_break"], "Plate shatters", False),
    "dish_return": (["dish_return"], "Dishes clatter", False),
    "delivered": (["delivered"], "Dish delivered", False),
    "wrong": (["wrong"], "Wrong!", False),
    "check_request": (["check_request"], "Customer asks for the check", False),
    "check_paid": (["check_paid1", "check_paid2"], "Check paid", False),
    "tip": (["tip1", "tip2"], "Coins jingle", False),
    "combo_up": (["combo_up"], "Combo up", False),
    "combo_lost": (["combo_lost"], "Combo lost", False),
    "spill": (["spill"], "Something spills", False),
    "mess_cleaned": (["mess_cleaned"], "Mess cleaned", False),
    "upset": (["upset"], "Customer grumbles", False),
    "walkout": (["walkout"], "Customers walk out", False),
    "lost_found": (["lost_found"], "Customer found", False),
    "rush_hour": (["rush_hour"], "Rush hour alarm", False),
    "vip": (["vip"], "VIP fanfare", False),
    "birthday": (["birthday"], "Birthday jingle", False),
    "inspector": (["inspector"], "Inspector whistle", False),
    "spill_storm": (["spill_storm"], "Spill storm", False),
    "countdown_tick": (["countdown_tick"], None, False),
    "shift_start": (["shift_start"], "Shift starts", False),
    "last_minute": (["last_minute"], "Clock ticks faster", False),
    "final_countdown": (["final_countdown"], None, False),
    "shift_end": (["shift_end"], "Shift ends", False),
    "star_1": (["star_1"], "Star earned", False),
    "star_2": (["star_2"], "Second star earned", False),
    "star_3": (["star_3"], "Third star earned", False),
    "ui_click": (["ui_click"], None, False),
    "ui_error": (["ui_error"], None, False),
    "tension_pulse": (["tension_pulse"], None, False),
    "restaurant_ambience": (["restaurant_ambience"], None, True),
}


def write_sounds_json():
    import json
    d = {}
    for ev, (files, subtitle, stream) in EVENTS.items():
        entry = {"sounds": [({"name": "mikiya:" + f, "stream": True} if stream else "mikiya:" + f) for f in files]}
        if subtitle:
            entry["subtitle"] = "subtitles.mikiya." + ev
        d[ev] = entry
    path = os.path.join(OUT, "..", "sounds.json")
    with open(path, "w") as fh:
        json.dump(d, fh, indent=2)
        fh.write("\n")


def write_ogg(name, sig):
    os.makedirs(OUT, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        wav = os.path.join(tmp, name + ".wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(SR)
            w.writeframes(b"".join(struct.pack("<h", max(-32767, min(32767, int(v * 32767)))) for v in sig))
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "4", "-ac", "1",
                        os.path.join(OUT, name + ".ogg")], check=True)


def main():
    names = sys.argv[1:] or list(SOUNDS)
    for name in names:
        seed = sum(ord(c) * (i + 1) for i, c in enumerate(name))
        Rng.r = random.Random(seed)
        sig = SOUNDS[name](Rng.r)
        write_ogg(name, sig)
        print(f"{name}: {len(sig) / SR:.2f}s")
    write_sounds_json()


if __name__ == "__main__":
    main()
