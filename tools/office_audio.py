"""Rebuild the original near-field Meridian device sounds with Python and ffmpeg."""
from array import array
from math import exp, sin, tau
from pathlib import Path
from random import Random
import subprocess

ROOT = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/waterbucket_liminal/sounds'
RATE = 32000


class Take:
    def __init__(self, name):
        self.name = name
        self.rng = Random(name)
        self.samples = [0.] * (RATE * 4)

    def sound(self, start, length, hz, gain, decay=4, sweep=0, hiss=0, pulse=0):
        phase = low = 0
        for i in range(int(length * RATE)):
            t = i / RATE
            phase += tau * (hz + sweep * t / length) / RATE
            low += .32 * (self.rng.uniform(-1, 1) - low)
            env = min(1, t * 420, (length - t) * 65) * exp(-decay * t / length)
            if pulse:
                env *= .6 + .4 * sin(tau * t * pulse)
            self.samples[int(start * RATE) + i] += env * gain * (sin(phase) + hiss * low)

    def write(self):
        peak = max(map(abs, self.samples))
        end = max(i for i, v in enumerate(self.samples) if v) + 640
        raw = array('h', (int(v * 20480 / peak) for v in self.samples[:end]))
        subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-f', 's16le', '-ar', str(RATE),
                        '-ac', '1', '-i', '-', '-map_metadata', '-1', '-c:a', 'libvorbis',
                        '-q:a', '5', str(ROOT / (self.name + '.ogg'))], input=raw.tobytes(), check=True)


def main():
    ring = Take('office_ring')
    for at in [0, .43, 1.91, 2.34]:
        for f in [442, 483, 884]:
            ring.sound(at, .33, f, .36, .8, pulse=17)
    ring.write()
    printer = Take('paper_feed')
    for at, f, time in [(0, 124, .32), (.39, 314, .75), (1.22, 189, .46)]:
        printer.sound(at, time, f, .4, 1, 43, 2, 31)
        printer.sound(at + time, .09, 83, .85, hiss=1)
    printer.write()
    steps = Take('upper_floor')
    for at, volume in [(0, .6), (.52, .85), (.98, 1), (1.67, .57), (2.2, .3)]:
        steps.sound(at, .31, 99, volume, 6, -50, .33)
        steps.sound(at + .07, .13, 143, .25 * volume, hiss=1.2)
    steps.write()
    pump = Take('compressor')
    pump.sound(0, .14, 164, .87, hiss=1.1)
    pump.sound(.08, 1.8, 56, .46, .5, 49, .7, 14)
    pump.sound(1.89, .55, 840, .19, 4, -520, 5)
    pump.write()
    keys = Take('key_return')
    for at in [0, .09, .23, .31, .86, 1.37, 1.46, 1.59, 1.97]:
        keys.sound(at, .052, keys.rng.uniform(420, 570), .55, hiss=3)
        keys.sound(at + .03, .095, 212, .75, hiss=.65)
    keys.write()
    chime = Take('terminal_chime')
    for at, f in [(0, 622), (.16, 466), (.41, 311)]:
        chime.sound(at, .68, f, .7)
        chime.sound(at, .43, 2.01 * f, .21)
    chime.write()
    drain = Take('pressure_loss')
    drain.sound(0, .23, 287, .65, hiss=1)
    drain.sound(.09, 1.58, 1120, .23, 2, -675, 7)
    drain.sound(1.47, .39, 136, .64, hiss=.5)
    drain.write()


if __name__ == '__main__':
    main()
