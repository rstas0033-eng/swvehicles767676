"""Переносит анимации из tools/anims_src (Bedrock) в анимации мода под именами ad_*. Запуск из корня проекта.

ad_fly - в полёте; ad_opened / ad_closed - люки открыты / закрыты; ad_on / ad_off - есть экипаж / нет;
ad_air - крен и пушки в воздухе; ad_drive - колёса и рули; ad_walk - шаг AT-RT; ad_armed - после выстрела."""
import json, re

SRC, DST = 'tools/anims_src/', 'src/main/resources/assets/swvehicles/animations/'
FILES = {'arc170': 'arc170', 'ywing': 'y-wing_clone-era', 'laat': 'laat', 'gunship': 'support_gunship',
         'tx130': 'tx130_sabertank', 'atrt': 'atrt', 'barc': 'barc', 'eta2': 'eta2_jedistarfighter',
         'juggernaut': 'havw_a6_turbo_tank'}

CANOPY = r'(?i)canopy|cockpitwindow|^hatch$'
FLAME = r'(?i)flame|engine_fire'
GEAR = r'(?i)flg|gear|foot|lg(?!ht)'
WING = r'(?i)wing$|_flap$'
HUD = r'(?i)heatbar|^speed2?$|shield|console|scanner'

def kind_of(bone):
    for name, rx in (('hud', HUD), ('canopy', CANOPY), ('flame', FLAME), ('gear', GEAR), ('wing', WING)):
        if re.search(rx, bone): return name
    return 'other'

def at(value, when):
    """Кадр из дорожки: 'start' или 'end'."""
    if isinstance(value, dict) and value and all(re.fullmatch(r'[\d.]+', k) for k in value):
        value = value[(min if when == 'start' else max)(value, key=float)]
    return value['post'] if isinstance(value, dict) and 'post' in value else value

def pick(src, anim, kinds=None, when=None, skip=()):
    bones = src[anim].get('bones', {})
    out = {}
    for b, channels in bones.items():
        if b in skip or b in ('rightArm', 'leftArm') or (kinds and kind_of(b) not in kinds): continue
        out[b] = {c: at(v, when) for c, v in channels.items()} if when else channels
    return out

def build(kind):
    data = json.load(open(SRC + FILES[kind] + '_animation.json'))['animations']
    src = {name.split('.')[-1]: a for name, a in data.items()}
    out = {}
    def add(name, bones, length=1.0):
        if bones:
            prev = out.get(name, {'bones': {}})['bones']
            out[name] = {'loop': True, 'animation_length': length, 'bones': {**prev, **bones}}
    flyer = kind in ('arc170', 'ywing', 'laat', 'gunship', 'eta2')
    if flyer:
        add('air', pick(src, 'flying_close', skip=('sw_pitch',)))  # наклон корпуса уже делает рендер
        add('on', pick(src, 'on', ('hud', 'flame'), when='end'))
    if kind == 'arc170':
        add('fly', pick(src, 'on', ('gear', 'wing'), when='end'))
        add('opened', pick(src, 'landed'))
        add('opened', pick(src, 'setup', ('canopy',), when='end'))
        add('off', pick(src, 'off', ('hud', 'flame'), when='end'))
    elif kind in ('ywing', 'laat'):
        add('fly', pick(src, 'on', ('gear',), when='end'))
        add('closed', pick(src, 'on', ('canopy',), when='end'))
        add('opened', pick(src, 'landed'))
        add('off', pick(src, 'off', ('hud', 'flame'), when='end'))
        if kind == 'laat':  # первый кадр запуска - все двери открыты
            add('opened', pick(src, 'setup', when='start'))
    elif kind == 'gunship':
        add('fly', pick(src, 'fly', ('gear',), when='end'))
        add('fly', pick(src, 's_wing_open', skip=('rear_gear', 'topleftwing', 'toprightwing', 'bottomleftwing', 'bottomrightwing', 'r2_head'), when='end'))
        add('opened', pick(src, 'landed'))
    elif kind == 'eta2':
        add('fly', pick(src, 's_wing_open', ('wing',), when='end'))
        add('opened', pick(src, 'off', ('canopy',), when='end'))
        add('off', pick(src, 'off', ('hud',), when='end'))
        add('off', pick(src, 'parked_off', ('flame',), when='end'))
    elif kind == 'tx130':
        add('closed', pick(src, 'drive'))  # в покое модель с открытыми люками
        add('off', pick(src, 'unmounted', skip=('rear_hatch',)))
    elif kind == 'atrt':
        add('walk', pick(src, 'drive'), src['drive']['animation_length'])
        add('opened', pick(src, 'unmounted'))
    elif kind == 'barc':
        add('drive', pick(src, 'drive'))
    elif kind == 'juggernaut':
        add('drive', pick(src, 'drive'))
        add('opened', pick(src, 'still'))
        add('off', pick(src, 'unmounted', skip=('sidedoors',)))
        add('armed', pick(src, 'rockets_armed', when='end'))
        add('armed', pick(src, 'arm_sidemounts', when='end'))

    path = DST + kind + '.animation.json'
    mine = json.load(open(path))
    anims = {n: a for n, a in mine['animations'].items() if '.ad_' not in n}
    # свои простые анимации не должны складываться с авторскими на тех же костях
    taken = {b for a in out.values() for b in a['bones']}
    for n, a in anims.items():
        if n.split('.')[-1] in ('idle', 'move', 'scan'):
            a['bones'] = {b: v for b, v in a['bones'].items() if b not in taken}
    anims.update({f'animation.{kind}.ad_{n}': a for n, a in out.items()})
    mine['animations'] = anims
    json.dump(mine, open(path, 'w'), indent=1)
    print(kind, {n: len(a['bones']) for n, a in out.items()})

for k in FILES: build(k)
