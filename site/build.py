"""Builds docs/index.html (the GitHub Pages site) from site/template.html.
Inlines the plugin's tasks.json and bosses.json and the icon sprite, so the site always matches the plugin.
Run from the repo root: python3 site/build.py"""
import json, base64, os
here = os.path.dirname(os.path.abspath(__file__))
root = os.path.dirname(here)
res = os.path.join(root, 'src/main/resources/com/clanbingo/')
tasks = json.load(open(res + 'tasks.json'))
bosses = json.load(open(res + 'bosses.json'))
m = json.load(open(os.path.join(here, 'spritemap.json')))
data = {'tasks': [{k: v for k, v in t.items() if v not in (None, [])} for t in tasks], 'bosses': bosses,
        'sprite': {'map': m, 'cols': 20, 'w': 720, 'h': 512}}
dj = json.dumps(data, separators=(',', ':'), ensure_ascii=False).replace('<', '\\u003c')
spr = base64.b64encode(open(os.path.join(here, 'sprite8.png'), 'rb').read()).decode()
t = open(os.path.join(here, 'template.html')).read()
t = t.replace(':root{color-scheme:light dark;', ':root{--spr:url(data:image/png;base64,' + spr + ');color-scheme:light dark;', 1)
t = t.replace('__DATA__', dj)
open(os.path.join(root, 'docs/index.html'), 'w').write(t)
print('wrote docs/index.html', len(t))
