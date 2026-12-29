#!/usr/bin/env python3
"""Write an original, subdued duct impact and ballast relay cue with libsndfile."""

from array import array
import ctypes as c
from math import exp, pi, sin
from pathlib import Path
import random

RATE = 22_050
OUTPUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/waterbucket_liminal/sounds"


class Info(c.Structure):
    _fields_ = [
        ("frames", c.c_int64), ("samplerate", c.c_int), ("channels", c.c_int),
        ("format", c.c_int), ("sections", c.c_int), ("seekable", c.c_int)
    ]


def synthesize(name, seconds, waveform):
    library = c.CDLL("libsndfile.so.1")
    library.sf_open.argtypes = [c.c_char_p, c.c_int, c.POINTER(Info)]
    library.sf_open.restype = c.c_void_p
    library.sf_writef_float.argtypes = [c.c_void_p, c.POINTER(c.c_float), c.c_int64]
    library.sf_writef_float.restype = c.c_int64
    library.sf_close.argtypes = [c.c_void_p]
    library.sf_close.restype = c.c_int
    samples = array("f", (waveform(index / RATE) for index in range(round(seconds * RATE))))
    # SF_FORMAT_OGG | SF_FORMAT_VORBIS, SFM_WRITE.
    metadata = Info(0, RATE, 1, 0x200060, 0, 0)
    handle = library.sf_open(str(OUTPUT / (name + ".ogg")).encode(), 0x20, c.byref(metadata))
    if not handle:
        raise OSError(f"Could not create {name}")
    try:
        count = library.sf_writef_float(handle, (c.c_float * len(samples)).from_buffer(samples), len(samples))
        if count != len(samples):
            raise OSError(f"Could not finish writing {name}")
    finally:
        library.sf_close(handle)


def duct(t):
    total = 0.0
    for offset, gain in ((.035, 1), (.242, .55), (.365, .29)):
        age = t - offset
        if age > 0:
            envelope = min(1, age * 90) * exp(-7 * age)
            total += gain * envelope * (
                .12 * sin(2 * pi * 86 * age) + .048 * sin(2 * pi * 143 * age) + .025 * sin(2 * pi * 269 * age)
            )
    return total


def relay():
    rng = random.Random(64317)
    memory = 0.0

    def wave(t):
        nonlocal memory
        memory = .83 * memory + .17 * rng.uniform(-1, 1)
        click = 0.0
        for offset, gain in ((.06, 1), (.31, .65)):
            age = t - offset
            if age > 0:
                click += gain * min(1, age * 280) * exp(-29 * age)
        tail = min(1, t * 15) * max(0, .72 - t)
        return .21 * click * memory + .016 * tail * sin(2 * pi * 120 * t)

    return wave


if __name__ == "__main__":
    synthesize("duct_knock", 1.6, duct)
    synthesize("relay_click", .8, relay())
