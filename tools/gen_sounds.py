# Генерирует оригинальные звуки будильника (WAV) — никаких чужих сэмплов.
import wave, struct, math, os
SR = 22050
OUT = "app/src/main/res/raw"
os.makedirs(OUT, exist_ok=True)

def tone(f, d, parts, dec):
    return [0.5 * sum(a * math.sin(2 * math.pi * f * k * i / SR) for k, a in parts)
            * math.exp(-dec * i / SR) * min(1, i / (SR * 0.004)) for i in range(int(SR * d))]

def seq(notes, total):
    buf = [0.0] * int(SR * total)
    for t, f, d, parts, dec in notes:
        s = int(SR * t)
        for i, v in enumerate(tone(f, d, parts, dec)):
            if s + i < len(buf): buf[s + i] += v
    return buf

def save(name, buf):
    peak = max(1e-9, max(abs(x) for x in buf))
    with wave.open(f"{OUT}/{name}.wav", "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(x / peak * 30000)) for x in buf))

BELL = [(1, 1), (2.76, .5), (5.4, .25)]
SOFT = [(1, 1), (2, .3)]
MAR = [(1, 1), (4, .3), (10, .1)]
save("chime", seq([(t, f, 1.4, BELL, 3) for t, f in [(0, 1318.5), (.6, 1568), (1.2, 1318.5), (1.8, 1046.5)]], 3.2))
save("beacon", seq([(t, 880, .18, [(1, 1)], 6) for t in (0, .25, .5)], 1.5))
save("sunrise", seq([(i * .25, f, .9, SOFT, 4) for i, f in enumerate([523, 659, 784, 1046, 1318, 1568])], 3.0))
save("pulse", seq([(i * .35, f, .3, SOFT, 6) for i, f in enumerate([440, 660, 440, 660])], 2.0))
save("marimba", seq([(i * .2, f, .4, MAR, 9) for i, f in enumerate([523, 587, 659, 784, 659, 587])], 2.4))
