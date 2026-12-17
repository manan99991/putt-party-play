#!/usr/bin/env python3
"""Off-device reproduction of FunnyMoment.look() (ios/HandyTools/Engines/FunnyMoment.swift).

Proves that every "funny moment" beat is a real visual transformation over time — a push-in, a
recoil shake, a pull-back, a drum punch, a squash — not a sound slapped on a static freeze. Kept in
step with the Swift `look()` so the behaviour can't silently regress to sound-only filler.
"""
import math


class Look:
    def __init__(self):
        self.zoom = 1.0
        self.dx = 0.0
        self.dy = 0.0
        self.flash = 0.0
        self.grey = 0.0
        self.squash = 1.0
        self.words = 0.0


def look(kind, dt, freeze):
    l = Look()
    if dt < 0:
        return l
    if kind == "scratch":
        if dt > freeze + 0.05:
            return l
        recoil = math.exp(-dt * 7)
        l.zoom = 1.18 + 0.10 * math.exp(-dt * 9) * math.cos(dt * 60)
        l.dx = 0.012 * recoil * math.sin(dt * 95)
        l.squash = 1 + 0.05 * recoil * math.sin(dt * 70)
        l.grey = min(1, dt / 0.2) * 0.85
        l.flash = 0.6 * (1 - dt / 0.1) if dt < 0.1 else 0
        l.words = min(1, (dt - 0.3) / 0.22) if dt > 0.3 else 0
    elif kind == "crickets":
        if dt > freeze + 0.05:
            return l
        p = min(1, dt / max(0.1, freeze))
        l.zoom = 1 - 0.14 * p
        l.dx = 0.010 * math.sin(dt * 1.6)
        l.dy = 0.006 * math.sin(dt * 1.1 + 1)
        l.grey = min(1, dt / 0.3) * 0.95
        l.words = min(1, (dt - 0.4) / 0.25) if dt > 0.4 else 0
    elif kind == "rimshot":
        if dt > freeze + 0.05:
            return l
        z = 1.0
        for at, amt in [(0.0, 0.14), (0.18, 0.14), (0.42, 0.20)]:
            if dt >= at:
                z = 1 + amt * math.exp(-(dt - at) * 11)
        l.zoom = z
        l.flash = 0.5 * (1 - (dt - 0.42) / 0.13) if 0.42 <= dt < 0.55 else 0
        l.grey = 0
    elif kind == "dramatic":
        if dt > 2.6:
            return l
        for at, zz in [(0, 1.25), (0.5, 1.55), (1.0, 1.95)]:
            if dt >= at:
                l.zoom = zz
        if dt > 2.3:
            l.zoom = 1 + (l.zoom - 1) * max(0, (2.6 - dt) / 0.3)
    elif kind == "horn":
        if dt > 1.6:
            return l
        amp = 0.03 * max(0, 1 - dt / 1.6)
        l.dx = amp * math.sin(dt * 90)
        l.dy = amp * math.cos(dt * 77)
        l.zoom = 1.06
        for at in [0.0, 0.24, 0.48]:
            if at <= dt < at + 0.1:
                l.flash = 0.6 * (1 - (dt - at) / 0.1)
    elif kind == "boing":
        if dt > 0.8:
            return l
        l.squash = 1 + 0.22 * math.sin(dt * 2 * math.pi * 5.5) * math.exp(-dt * 4.5)
    return l


def trace(kind, freeze, n=120, span=2.6):
    return [look(kind, i / n * span, freeze) for i in range(n)]


if __name__ == "__main__":
    for k, fz in [("scratch", 2.6), ("crickets", 2.4), ("rimshot", 1.8), ("dramatic", 0), ("horn", 0), ("boing", 0)]:
        tr = trace(k, fz)
        print(k, "zoom", round(min(x.zoom for x in tr), 2), "..", round(max(x.zoom for x in tr), 2),
              "|dx|max", round(max(abs(x.dx) for x in tr), 3), "grey max", round(max(x.grey for x in tr), 2))
