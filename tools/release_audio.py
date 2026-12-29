#!/usr/bin/env python3
"""Synthesize the original mono ambience and freight cues using FFmpeg and libvorbis."""

import math
from pathlib import Path
import random
import struct
import subprocess

RATE = 22050
OUTPUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/waterbucket_liminal/sounds"


def tone(hz, t):
    return math.sin(math.tau * hz * t)


def air_handler():
    rng = random.Random(210)
    count = RATE * 8
    noise = [rng.uniform(-1, 1) for _ in range(count)]
    for index in range(count):
        t = index / RATE
        motor = 0.062 * tone(53, t) + 0.016 * tone(159, t)
        hum = (0.027 + 0.008 * tone(0.375, t)) * tone(106, t)
        airflow = 0.075 * sum(noise[(index - offset) % count] for offset in range(24)) / 24
        yield motor + hum + airflow


def departure(t):
    fade = min(1, t / 0.046) * min(1, (0.9 - t) / 0.08)
    resonances = 0.15 * tone(186, t) + 0.088 * tone(282, t) + 0.039 * tone(473, t)
    return fade * math.exp(-3.1 * t) * resonances


def exposure(t):
    fade = min(1, t / 0.12) * min(1, (1.4 - t) / 0.20)
    swell = 0.7 + 0.3 * tone(2.2, t)
    return fade * swell * (0.097 * tone(76, t) + 0.053 * tone(78.3, t) + 0.034 * tone(151, t))



def freight_motor(t):
    return (
        0.065 * tone(48, t)
        + 0.041 * tone(96, t)
        + (0.025 + 0.009 * tone(3, t)) * tone(144, t)
        + 0.014 * tone(384, t)
    )


def freight_start(t):
    fade = min(1, t / 0.018) * min(1, (0.9 - t) / 0.055)
    acceleration = 49 * t + 23 * t * t
    contactor = 0.16 * math.exp(-32 * t) * tone(195, t)
    return fade * (contactor + 0.095 * tone(1, acceleration) + 0.042 * tone(2, acceleration))


def freight_stop(t):
    fade = min(1, t / 0.020) * min(1, (1.04 - t) / 0.10)
    brake = max(0, t - 0.31)
    contact = 0.145 * min(1, brake * 100) * math.exp(-19 * brake) * tone(174, brake)
    coast = 0.1 * math.exp(-2.5 * t) * tone(1, 82 * t - 28 * t * t)
    return fade * (coast + contact)

def encode(name, samples, gain):
    pcm = b"".join(struct.pack("<h", round(sample * gain * 32767)) for sample in samples)
    subprocess.run(
        ["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(RATE), "-ac", "1",
         "-i", "pipe:0", "-map_metadata", "-1", "-c:a", "libvorbis", "-q:a", "5",
         "-fflags", "+bitexact", str(OUTPUT / f"{name}.ogg")],
        input=pcm,
        check=True,
    )


if __name__ == "__main__":
    encode("air_handler", air_handler(), 0.37)
    encode("departure", (departure(i / RATE) for i in range(round(0.9 * RATE))), 0.56)
    encode("exposure", (exposure(i / RATE) for i in range(round(1.4 * RATE))), 1.45)
    encode("freight_motor", (freight_motor(i / RATE) for i in range(2 * RATE)), 3.16)
    encode("freight_start", (freight_start(i / RATE) for i in range(round(0.9 * RATE))), 2.78)
    encode("freight_stop", (freight_stop(i / RATE) for i in range(round(1.04 * RATE))), 2.53)
