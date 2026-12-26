"""Озвучивает реплики клонов (Piper ru_RU-dmitri, датасет CC0) с радиофильтром.
python3 tools/make_voices.py <папка модели vits-piper-ru_RU-dmitri-medium>"""
import sys, json, subprocess, wave
import numpy as np
from piper import PiperVoice, SynthesisConfig

BARKS = {'contact': ['Вижу противника!', 'Контакт! Открываю огонь!'], 'reload': ['Перезаряжаюсь!', 'Меняю заряд, прикрой!'],
         'hurt': ['Я ранен!', 'По мне попали!'], 'armor': ['Броня пробита!'], 'kill': ['Цель уничтожена.', 'Один готов!'],
         'ack': ['Так точно!', 'Принято!', 'Есть, сэр!'], 'heal': ['Спасибо, брат.']}
TALKS = [['Слышал? Говорят, дроиды стягивают силы.', 'Пусть стягивают. Больше мишеней.'],
         ['Как думаешь, когда нас сменят?', 'Когда кончатся дроиды. То есть не скоро.'],
         ['Ты опять не почистил бластер?', 'Он чистый. Это ты грязно смотришь.'],
         ['Тихо тут. Слишком тихо.', 'Не сглазь.'],
         ['Паёк сегодня ел?', 'Это был паёк? Я думал, ремкомплект.'],
         ['Держись рядом.', 'Всегда, брат.']]

m = sys.argv[1]
tts = PiperVoice.load(m + '/ru_RU-dmitri-medium.onnx', config_path=m + '/ru_RU-dmitri-medium.onnx.json')
R = 'src/main/resources/assets/swvehicles/'
rng = np.random.default_rng(2)
ticks, subs = {}, {}

def say(name, text):
    parts = list(tts.synthesize(text, syn_config=SynthesisConfig(length_scale=0.92)))
    x, sr = np.concatenate([p.audio_float_array for p in parts]), parts[0].sample_rate
    with wave.open('/tmp/v.wav', 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr)
        click = rng.standard_normal(int(sr * .035)) * .12
        x = np.concatenate([click, x / np.abs(x).max() * .8, click * .7])
        x = x + rng.standard_normal(len(x)) * .006
        w.writeframes((np.clip(x, -1, 1) * 32767).astype('<i2').tobytes())
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', '/tmp/v.wav', '-af',
                    'highpass=f=320,lowpass=f=3400,acompressor=ratio=4,asoftclip=type=tanh:threshold=0.6,volume=1.3',
                    '-ar', '22050', '-c:a', 'libvorbis', '-q:a', '3', R + f'sounds/{name}.ogg'], check=True)
    ticks[name] = int(len(x) / sr * 20) + 1
    subs[name] = text

for key, lines in BARKS.items():
    for i, t in enumerate(lines): say(f'voice_{key}{i}', t)
for i, pair in enumerate(TALKS):
    for j, t in enumerate(pair): say(f'voice_talk{i}_{j}', t)

s = json.load(open(R + 'sounds.json'))
for n in ticks: s[n] = {'subtitle': 'subtitles.swvehicles.' + n, 'sounds': ['swvehicles:' + n]}
json.dump(s, open(R + 'sounds.json', 'w'), indent=1)
for lang in ('ru_ru', 'en_us'):
    p = R + f'lang/{lang}.json'
    d = json.load(open(p))
    for n, t in subs.items(): d['subtitles.swvehicles.' + n] = t
    json.dump(d, open(p, 'w'), ensure_ascii=False, indent=1)

names = ', '.join(f'"{n}"' for n in ticks)
open('src/main/java/dev/noen/swvehicles/Voice.java', 'w').write(f'''package dev.noen.swvehicles;

/** Реплики клонов. Создано tools/make_voices.py. */
public final class Voice {{
    public static final String[] LINES = {{{names}}};
    public static final int[] TICKS = {{{', '.join(map(str, ticks.values()))}}};
    public static final int TALKS = {len(TALKS)};
{chr(10).join(f"    public static final int {k.upper()}_COUNT = {len(v)};" for k, v in BARKS.items())}

    public static int index(String name) {{
        for (int i = 0; i < LINES.length; i++) if (LINES[i].equals(name)) return i;
        return -1;
    }}
}}
''')
print(len(ticks), 'реплик,', sum(ticks.values()) // 20, 'с')
