"""Синтезирует звуки курения для ресурспака Хмеля (OGG Vorbis) + sounds.json.

Запуск: python tools/gen_sounds.py
Нужны numpy, scipy и ffmpeg в PATH. Звуки детерминированы (фиксированные seed).
"""
from __future__ import annotations

import json
import subprocess
import tempfile
import wave
from pathlib import Path

import numpy as np
from scipy.signal import butter, sosfilt

SR = 44100


def noise(n: int, rng: np.random.Generator) -> np.ndarray:
    return rng.standard_normal(n)


def bp(x: np.ndarray, lo: float, hi: float, order: int = 2) -> np.ndarray:
    sos = butter(order, [lo / (SR / 2), hi / (SR / 2)], btype="band", output="sos")
    return sosfilt(sos, x)


def lp(x: np.ndarray, cut: float, order: int = 2) -> np.ndarray:
    sos = butter(order, cut / (SR / 2), btype="low", output="sos")
    return sosfilt(sos, x)


def hp(x: np.ndarray, cut: float, order: int = 2) -> np.ndarray:
    sos = butter(order, cut / (SR / 2), btype="high", output="sos")
    return sosfilt(sos, x)


def env(n: int, attack: float, decay_start: float, decay_tau: float) -> np.ndarray:
    t = np.arange(n) / SR
    e = np.minimum(1.0, t / max(attack, 1e-4))
    e *= np.where(t > decay_start, np.exp(-(t - decay_start) / max(decay_tau, 1e-4)), 1.0)
    return e


def normalize(x: np.ndarray, peak: float = 0.85) -> np.ndarray:
    m = float(np.max(np.abs(x))) if len(x) else 0.0
    return x / m * peak if m > 1e-9 else x


def fade(x: np.ndarray, fin: float = 0.004, fout: float = 0.03) -> np.ndarray:
    n = len(x)
    ni, no = int(fin * SR), int(fout * SR)
    if ni > 0:
        x[:ni] *= np.linspace(0.0, 1.0, ni)
    if no > 0:
        x[-no:] *= np.linspace(1.0, 0.0, no)
    return x


def crackle_layer(n: int, rng: np.random.Generator, events: int, lo: float, hi: float, amp: float) -> np.ndarray:
    out = np.zeros(n)
    for _ in range(events):
        pos = int(rng.uniform(0.0, max(0.0, n / SR - 0.03)) * SR)
        length = int(rng.uniform(0.004, 0.030) * SR)
        if pos + length >= n:
            continue
        burst = noise(length, rng)
        burst = bp(burst, lo, hi) * np.exp(-np.linspace(0.0, 1.0, length) * rng.uniform(3.0, 7.0))
        out[pos:pos + length] += burst * amp * rng.uniform(0.35, 1.0)
    return out


def make_puff() -> np.ndarray:
    rng = np.random.default_rng(101)
    n = int(0.62 * SR)
    t = np.arange(n) / SR
    air = bp(noise(n, rng), 450, 3200, 2) * env(n, 0.05, 0.34, 0.11)
    flutter = 1.0 + 0.16 * np.sin(2 * np.pi * 33 * t) + 0.08 * np.sin(2 * np.pi * 71 * t + 0.6)
    air *= flutter
    draw = bp(noise(n, rng), 250, 900, 2) * env(n, 0.08, 0.36, 0.12) * 0.55
    sizzle = hp(noise(n, rng), 2500, 2) * env(n, 0.02, 0.25, 0.09) * 0.10
    paper = crackle_layer(n, rng, 10, 900, 5000, 0.35)
    paper *= env(n, 0.001, 0.02, 0.05)
    mix = air * 0.85 + draw + sizzle + paper
    return fade(normalize(lp(mix, 9000), 0.82), 0.003, 0.05)


def make_exhale() -> np.ndarray:
    rng = np.random.default_rng(202)
    n = int(1.15 * SR)
    t = np.arange(n) / SR
    body = bp(noise(n, rng), 260, 1500, 2) * env(n, 0.18, 0.55, 0.32)
    breath = bp(noise(n, rng), 900, 2600, 2) * env(n, 0.22, 0.45, 0.26) * 0.45
    soft = 1.0 + 0.07 * np.sin(2 * np.pi * 5.3 * t)
    mix = (body + breath) * soft
    return fade(normalize(lp(mix, 5000), 0.72), 0.01, 0.12)


def make_ember() -> np.ndarray:
    rng = np.random.default_rng(303)
    n = int(0.55 * SR)
    crackle = crackle_layer(n, rng, 28, 1400, 7000, 0.9)
    sizzle = bp(noise(n, rng), 2500, 6500, 2) * env(n, 0.02, 0.2, 0.15) * 0.10
    mix = crackle + sizzle
    return fade(normalize(hp(mix, 500), 0.6), 0.002, 0.04)


def make_hookah_draw() -> np.ndarray:
    rng = np.random.default_rng(404)
    n = int(1.0 * SR)
    t = np.arange(n) / SR
    out = np.zeros(n)
    # пузырьки: короткие булькающие синусы с падением высоты + шумовой всплеск
    pos = 0.03
    while pos < 0.86:
        start = int(pos * SR)
        length = int(rng.uniform(0.035, 0.075) * SR)
        if start + length >= n:
            break
        tt = np.arange(length) / SR
        f0 = rng.uniform(170.0, 320.0)
        phase = 2 * np.pi * (f0 * tt + 0.5 * rng.uniform(-400.0, -150.0) * tt * tt)
        blip = np.sin(phase) * np.exp(-tt / rng.uniform(0.012, 0.028))
        blip += bp(noise(length, rng), 250, 1200, 2) * np.exp(-tt / 0.015) * 0.7
        out[start:start + length] += blip * rng.uniform(0.35, 0.9)
        pos += rng.uniform(0.045, 0.09)
    water = bp(noise(n, rng), 300, 1800, 2) * env(n, 0.07, 0.65, 0.16) * 0.55
    air = bp(noise(n, rng), 900, 3200, 2) * env(n, 0.08, 0.55, 0.18) * 0.4
    rumble = bp(noise(n, rng), 70, 190, 2) * env(n, 0.1, 0.6, 0.2) * 0.35
    mix = out * 0.75 + water + air + rumble
    return fade(normalize(lp(mix, 6500), 0.85), 0.01, 0.08)


def make_broom_slap(seed: int, tone: float) -> np.ndarray:
    """Хлёсткий шлепок распаренным веником: влажный удар + шорох листьев."""
    rng = np.random.default_rng(seed)
    n = int(0.36 * SR)
    t = np.arange(n) / SR
    thump = np.sin(2 * np.pi * tone * t) * np.exp(-t / 0.045) * 0.55
    wet = bp(noise(n, rng), 280, 2600, 2) * np.exp(-t / 0.028) * 0.9
    leaves = bp(noise(n, rng), 1800, 6500, 2) * env(n, 0.002, 0.03, 0.09) * 0.55
    flutter = 1.0 + 0.25 * np.sin(2 * np.pi * 58 * t + rng.uniform(0, 3))
    mix = thump + wet + leaves * flutter
    return fade(normalize(lp(mix, 8000), 0.88), 0.002, 0.04)


SOUNDS = {
    "puff": make_puff,
    "exhale": make_exhale,
    "ember": make_ember,
    "hookah_draw": make_hookah_draw,
    "broom_slap_1": lambda: make_broom_slap(505, 115.0),
    "broom_slap_2": lambda: make_broom_slap(506, 132.0),
    "broom_slap_3": lambda: make_broom_slap(507, 102.0),
}

SOUNDS_JSON = {
    "puff": {"subtitle": "Хмель: затяжка", "sounds": [{"name": "khmel:puff", "volume": 1.0, "pitch": 1.0}]},
    "exhale": {"subtitle": "Хмель: выдох дыма", "sounds": [{"name": "khmel:exhale", "volume": 1.0, "pitch": 1.0}]},
    "ember": {"subtitle": "Хмель: треск табака", "sounds": [{"name": "khmel:ember", "volume": 1.0, "pitch": 1.0}]},
    "hookah_draw": {"subtitle": "Хмель: кальян булькает", "sounds": [{"name": "khmel:hookah_draw", "volume": 1.0, "pitch": 1.0}]},
    "broom_slap": {"subtitle": "Хмель: шлепок веником", "sounds": [
        {"name": "khmel:broom_slap_1", "volume": 1.0, "pitch": 1.0},
        {"name": "khmel:broom_slap_2", "volume": 1.0, "pitch": 1.0},
        {"name": "khmel:broom_slap_3", "volume": 1.0, "pitch": 1.0},
    ]},
}


def write_wav(path: Path, x: np.ndarray) -> None:
    pcm = np.clip(x, -1.0, 1.0)
    pcm = (pcm * 32767.0).astype("<i2")
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())


def encode_ogg(wav: Path, ogg: Path) -> None:
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(wav),
                    "-c:a", "libvorbis", "-q:a", "5", str(ogg)], check=True)


def build_sounds(sounds_dir: Path, write_json: bool = True) -> None:
    sounds_dir.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        for name, fn in SOUNDS.items():
            wav = Path(tmp) / f"{name}.wav"
            write_wav(wav, fn())
            encode_ogg(wav, sounds_dir / f"{name}.ogg")
    if write_json:
        assets = sounds_dir.parent
        (assets / "sounds.json").write_text(json.dumps(SOUNDS_JSON, ensure_ascii=False, indent=2) + "\n",
                                            encoding="utf-8")
    print("sounds:", ", ".join(sorted(SOUNDS)))


if __name__ == "__main__":
    root = Path(__file__).resolve().parent.parent
    build_sounds(root / "resourcepack/khmel-pack/assets/khmel/sounds")
