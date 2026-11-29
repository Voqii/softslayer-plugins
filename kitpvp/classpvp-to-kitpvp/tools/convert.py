# ClassPvP command-block classes -> KitPvP kit ymls (items copied verbatim as vanilla item strings)
import json, re, os, sys
cls = json.load(open('classes.json')); d = json.load(open('scan.json'))
cbs = {tuple(c['pos']): c for c in d['command_blocks']}
ARM = {'armor.head': ('Armor', 'Helmet'), 'armor.chest': ('Armor', 'Chestplate'), 'armor.legs': ('Armor', 'Leggings'),
       'armor.feet': ('Armor', 'Boots'), 'weapon.offhand': ('Items', 'Offhand')}
def strip(c):
    c = c.strip().lstrip('/')
    c = re.sub(r'^(minecraft:)?execute positioned \S+ \S+ \S+ run ', '', c)
    return re.sub(r'^minecraft:', '', c)
def q(s): return "'" + s.replace("'", "''") + "'"
report = []
for c in cls:
    name = {'GunSlinger': 'Gunslinger', 'JuggerNaut': 'Juggernaut'}.get(re.sub(r'[^A-Za-z]', '', c['name'].title().replace('Ss', 'SS')), re.sub(r'[^A-Za-z]', '', c['name'].title().replace('Ss', 'SS')))
    x0, y0, z0 = c['room_plate']
    blocks = [b for p, b in cbs.items() if abs(p[0]-x0) <= 4 and z0-8 <= p[2] <= z0+3 and -18 <= p[1] <= -12]
    slots, gives, effects, warn = {}, [], {}, []
    for b in blocks:
        cmd = strip(b['cmd'])
        m = re.match(r'item replace entity @p\S* (\S+) with (.+)$', cmd)
        g = re.match(r'give @p\S* (.+)$', cmd)
        e = re.match(r'effect give @p\S* (?:minecraft:)?(\w+) (infinite|\d+)(?: (\d+))?', cmd)
        if m or g:
            rest = (m or g).group(m and 2 or 1).strip(); amt = 1
            mm = re.match(r'^(.*\])\s+(\d+)$', rest) or re.match(r'^([a-z_:]+)\s+(\d+)$', rest)
            if mm: rest, amt = mm.group(1), int(mm.group(2))
            if m:
                slot = m.group(1)
                if slot in slots: warn.append(f'slot {slot} set twice')
                slots[slot] = (rest, amt)
            else: gives.append((rest, amt))
        elif e:
            eff, dur, amp = e.group(1), e.group(2), int(e.group(3) or 0)
            effects[eff] = (-1 if dur == 'infinite' else int(dur), amp + 1)
    inv = {}
    for s, v in slots.items():
        if s.startswith('hotbar.'): inv[int(s[7:])] = v
        elif s.startswith('inventory.'): inv[9 + int(s[10:])] = v
    free = [i for i in range(36) if i not in inv]
    for v in gives: inv[free.pop(0)] = v
    L = ['# ClassPvP class "%s", converted from its command blocks (room plate %s)' % (c['name'], c['room_plate']),
         'Kit:', '  Permission: kp.kit.' + name.lower(), '  Cooldown: 0', '  Level: 0', 'Inventory:', '  Armor:']
    for s in ('armor.head', 'armor.chest', 'armor.legs', 'armor.feet'):
        if s in slots: it, a = slots[s]; L += [f'    {ARM[s][1]}:', '      Item: ' + q(it)] + ([f'      Amount: {a}'] if a != 1 else [])
    L.append('  Items:')
    for i in sorted(inv):
        it, a = inv[i]; L += [f'    {i}:', '      Item: ' + q(it)] + ([f'      Amount: {a}'] if a != 1 else [])
    if 'weapon.offhand' in slots:
        it, a = slots['weapon.offhand']; L += ['    Offhand:', '      Item: ' + q(it)] + ([f'      Amount: {a}'] if a != 1 else [])
    if effects:
        L.append('Effects:')
        for k, (du, am) in effects.items(): L += [f'  {k.upper()}:', f'    Amplifier: {am}', f'    Duration: {du}']
    txt = '\n'.join(L) + '\n'
    # 26.3 removed this sound; the ClassPvP command block fails on it too
    txt = txt.replace('block.sand.wind', 'block.sand.idle')
    open(f'out/kits/{name}.yml', 'w').write(txt)
    unknown = [strip(b['cmd'])[:70] for b in blocks if not re.match(r'(item replace|give|effect give|spreadplayers)', strip(b['cmd']))]
    report.append((name, c['name'], c['room_plate'], len(inv) + sum(s in slots for s in ARM), effects, warn, unknown))
for r in report: print(f'{r[0]:13} items={r[3]:2} eff={ {k:v for k,v in r[4].items()} } warn={r[5]} other={r[6]}')
json.dump([[r[0], r[1], r[2]] for r in report], open('out/pads.json', 'w'))
